package com.betterloka.stats;

import com.betterloka.BetterLoka;
import com.betterloka.api.ApiException;
import com.betterloka.api.ArenaApi;
import com.betterloka.api.LokaApi;
import com.betterloka.api.model.ArenaEntry;
import com.betterloka.api.model.ArenaRank;
import com.betterloka.api.model.LokaPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;

/**
 * The top twenty of everything the Leaderboard shows, each from where it is published: the potion
 * ladder from Loka's own standings, kills from Loka's battle archive, charges from EldritchBot.
 *
 * <p>Kills and charges come ready made from the BetterLoka server's database when it answers
 * ({@link ServerBoards}); only when it does not are they worked out here, which takes a while.
 *
 * <p>Nothing is read until somebody opens a board, and every board says how far it has got rather
 * than waiting to be whole.
 */
public final class Leaderboards {
    public static final int SIZE = 20;

    /**
     * Whether the Elo board may be filled from loka-elo.pages.dev. The site's {@code robots.txt} says
     * its data files are not for game mods, and to ask its owner first; until they have said yes the
     * board only points at the page. With their word, this is all there is to change.
     */
    static final boolean ELO_PERMITTED = false;
    public static final String ELO_PAGE = EloService.SITE + "/#leaderboard";

    public enum Kind {
        RANKED, KILLS, CHARGES, ELO, RIVI
    }

    public enum State {
        /** Nothing to show yet. */
        LOADING,
        /** Something to show, and more being read that may change it. */
        PARTIAL,
        READY,
        FAILED,
        /** The site it would come from does not let mods read it. */
        NOT_PERMITTED
    }

    /**
     * One player's line.
     *
     * @param name  {@code null} while it is still being looked up
     * @param value what they are ranked by; on the potion ladder their wins
     * @param first wins on the ladder, otherwise fights
     * @param second losses on the ladder, deaths on the kill boards
     * @param rank  their ladder rank, elsewhere {@code null}
     */
    public record Row(int place, UUID uuid, String name, long value, int first, int second, ArenaRank rank) {
    }

    /** A board as it stands: its rows, and how much of what it rests on has been read. */
    public record Board(State state, List<Row> rows, int done, int total) {
        static Board of(State state) {
            return new Board(state, List.of(), 0, 0);
        }

        public int percent() {
            return total <= 0 ? 0 : (int) Math.min(100, Math.round(done * 100.0 / total));
        }
    }

    private static final long RANKED_REFRESH_MILLIS = 5 * 60 * 1000L;
    /** How long a name that could not be looked up is left before it is tried again. */
    private static final long NAME_RETRY_MILLIS = 60 * 1000L;

    private final ServerBoards server;
    private final ArenaService arena;
    private final BattleIndex battles;
    private final MonthCharges charges;
    private final EloService elo;
    private final LokaApi loka;
    private final ExecutorService background;
    private final ExecutorService lookups;

    private volatile Board ranked = Board.of(State.LOADING);
    private volatile long rankedAt;
    private volatile CompletableFuture<?> rankedLoad;

    private final Map<UUID, String> names = new ConcurrentHashMap<>();
    private final Set<UUID> asking = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> nameFailedAt = new ConcurrentHashMap<>();

    public Leaderboards(ServerBoards server, ArenaService arena, BattleIndex battles, MonthCharges charges, EloService elo, LokaApi loka,
                        ExecutorService background, ExecutorService lookups) {
        this.server = server;
        this.arena = arena;
        this.battles = battles;
        this.charges = charges;
        this.elo = elo;
        this.loka = loka;
        this.background = background;
        this.lookups = lookups;
    }

    /** Asks for whatever a board is missing or has let go stale; returns at once, and may be called often. */
    public void want(Kind kind) {
        if (kind == Kind.KILLS || kind == Kind.CHARGES || kind == Kind.RIVI) {
            server.refreshIfDue();
            if (server.waiting() || kind == Kind.KILLS && server.usable(ServerBoards.KILLS) != null
                    || kind == Kind.CHARGES && server.usable(ServerBoards.CHARGES) != null
                    || kind == Kind.RIVI && server.usable(ServerBoards.RIVI) != null
                    && server.usable(ServerBoards.RIVI_MONTH) != null) {
                return;
            }
        }
        switch (kind) {
            case RANKED -> wantRanked();
            case KILLS, RIVI -> {
                battles.watched();
                battles.startIndexing(background);
            }
            case CHARGES -> charges.refreshIfDue();
            case ELO -> {
                if (ELO_PERMITTED) {
                    elo.refreshIfDue();
                }
            }
        }
    }

    /** Tries a board that failed again now. */
    public void retry(Kind kind) {
        server.retry();
        if (kind == Kind.RANKED) {
            rankedAt = 0;
            ranked = Board.of(State.LOADING);
        } else if (kind == Kind.CHARGES) {
            charges.retry();
        }
        want(kind);
    }

    /**
     * A board as it stands now. Never blocks; it does sort, so a screen asks a few times a second
     * rather than every frame.
     *
     * @param wholeCareer for {@link Kind#RIVI}, every fight there is rather than this month's
     */
    public Board board(Kind kind, boolean wholeCareer) {
        return switch (kind) {
            case RANKED -> ranked;
            case KILLS -> served(ServerBoards.KILLS, () -> kills(false, false));
            case RIVI -> served(wholeCareer ? ServerBoards.RIVI : ServerBoards.RIVI_MONTH, () -> kills(true, wholeCareer));
            case CHARGES -> served(ServerBoards.CHARGES, this::charges);
            case ELO -> elo();
        };
    }

    /** For the dev harness: a ladder to show where Loka's own cannot be reached. */
    public void devRanked(List<ArenaEntry> ladder) {
        ranked = new Board(State.READY, ranked(ladder), 1, 1);
        rankedAt = System.currentTimeMillis();
    }

    private synchronized void wantRanked() {
        CompletableFuture<?> running = rankedLoad;
        if (running != null && !running.isDone()
                || rankedAt != 0 && System.currentTimeMillis() - rankedAt < RANKED_REFRESH_MILLIS) {
            return;
        }
        rankedLoad = arena.top(ArenaApi.Ladder.POTION, SIZE).handle((rows, error) -> {
            rankedAt = System.currentTimeMillis();
            if (error == null && rows != null && !rows.isEmpty()) {
                ranked = new Board(State.READY, ranked(rows), 1, 1);
            } else if (ranked.rows().isEmpty()) {
                ranked = Board.of(State.FAILED);
            }
            return null;
        });
    }

    static List<Row> ranked(List<ArenaEntry> ladder) {
        List<Row> rows = new ArrayList<>();
        for (ArenaEntry entry : ladder) {
            rows.add(new Row(rows.size() + 1, entry.uuid(), entry.name(), entry.wins(), entry.wins(), entry.losses(),
                    entry.rank()));
        }
        return List.copyOf(rows);
    }

    /** The server's board, or the one read here where the server has none to give. */
    private Board served(String name, Supplier<Board> own) {
        ServerBoards.Served served = server.usable(name);
        if (served == null) {
            return server.waiting() ? Board.of(State.LOADING) : own.get();
        }
        List<Row> rows = new ArrayList<>();
        for (ServerBoards.Line line : served.lines()) {
            rows.add(new Row(rows.size() + 1, line.uuid(), line.name() == null ? name(line.uuid()) : line.name(),
                    line.value(), line.fights(), line.deaths(), null));
        }
        State state = served.percent() >= 100 ? State.READY : rows.isEmpty() ? State.LOADING : State.PARTIAL;
        return new Board(state, List.copyOf(rows), served.percent(), 100);
    }

    private Board kills(boolean onRivi, boolean wholeCareer) {
        String month = wholeCareer ? null : BattleIndex.monthKey(BattleIndex.today());
        List<Row> rows = new ArrayList<>();
        for (BattleIndex.Top top : battles.top(onRivi, month, SIZE)) {
            rows.add(new Row(rows.size() + 1, top.uuid(), name(top.uuid()), top.bucket().kills(), top.bucket().fights(),
                    top.bucket().deaths(), null));
        }
        BattleIndex.Progress progress = battles.progress();
        boolean whole = wholeCareer ? progress.complete() : battles.coversMonth();
        State state = whole ? State.READY
                : !progress.sweeping() && rows.isEmpty() && progress.pagesRead() == 0 && battles.failed() ? State.FAILED
                : rows.isEmpty() ? State.LOADING : State.PARTIAL;
        return wholeCareer ? new Board(state, List.copyOf(rows), progress.pagesRead(), progress.pagesTotal())
                : new Board(state, List.copyOf(rows), battles.monthPercent(), 100);
    }

    private Board charges() {
        MonthCharges.Progress progress = charges.progress();
        List<Row> rows = new ArrayList<>();
        for (MonthCharges.Taken taken : charges.top(SIZE)) {
            rows.add(new Row(rows.size() + 1, taken.uuid(), taken.name(), taken.charges(), taken.fights(), 0, null));
        }
        State state = progress.complete() ? State.READY
                : progress.failed() && rows.isEmpty() ? State.FAILED
                : rows.isEmpty() ? State.LOADING : State.PARTIAL;
        return new Board(state, List.copyOf(rows), progress.read(), progress.total());
    }

    private Board elo() {
        if (!ELO_PERMITTED) {
            return Board.of(State.NOT_PERMITTED);
        }
        List<Row> rows = new ArrayList<>();
        for (EloService.Entry entry : elo.top(SIZE)) {
            rows.add(new Row(rows.size() + 1, entry.uuid(), entry.name(), entry.shown(), entry.games(), 0, null));
        }
        return new Board(rows.isEmpty() ? State.LOADING : State.READY, List.copyOf(rows), 1, 1);
    }

    /** A player's name: Loka's battles carry only their id, so it is asked for once and kept. */
    private String name(UUID uuid) {
        String known = names.get(uuid);
        if (known != null) {
            return known;
        }
        Long failed = nameFailedAt.get(uuid);
        if (failed != null && System.currentTimeMillis() - failed < NAME_RETRY_MILLIS || !asking.add(uuid)) {
            return null;
        }
        lookups.execute(() -> {
            try {
                LokaPlayer player = loka.findPlayerByUuid(uuid);
                if (player.name() != null) {
                    names.put(uuid, player.name());
                } else {
                    nameFailedAt.put(uuid, System.currentTimeMillis());
                }
            } catch (ApiException | RuntimeException e) {
                nameFailedAt.put(uuid, System.currentTimeMillis());
                BetterLoka.LOGGER.debug("Could not look up {}", uuid, e);
            } finally {
                asking.remove(uuid);
            }
        });
        return null;
    }
}
