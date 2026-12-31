package com.betterloka.assistantserver;

import com.betterloka.api.ApiException;
import com.betterloka.api.ArenaApi;
import com.betterloka.api.LokaApi;
import com.betterloka.api.model.ArenaRank;
import com.betterloka.api.model.LokaPlayer;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * The ranked potion ladder, put together from Loka's public player records.
 *
 * <p>Loka's own leaderboard page answers people only: it checks for a human before it gives its
 * numbers, and nothing here tries to get round that. But every player's public record on
 * {@code api.lokamc.com} carries their rank, wins and losses. So the players the battle archive knows
 * are asked about one at a time, slowly, and the ladder is sorted from what came back. Somebody who
 * plays ranked but has not been in a battle for half a year is not on it.
 */
final class RankedCollector {
    /** How far back somebody has to have fought to be asked about. */
    static final int MONTHS = 6;
    /** The players near the top, whose places change, are looked at much more often. */
    static final int TOP = 40;
    static final long TOP_MILLIS = TimeUnit.MINUTES.toMillis(10);
    static final long PLAYING_MILLIS = TimeUnit.HOURS.toMillis(6);
    static final long OTHERS_MILLIS = TimeUnit.DAYS.toMillis(3);
    /** Requests between two looks at who is due next. */
    private static final int BATCH = 60;
    private static final long NOTHING_DUE_MILLIS = 60_000L;
    private static final long RETRY_MILLIS = 60_000L;

    /** A player's ladder record. {@code rank} is {@code null} for somebody not ranked. */
    record Record(String name, String rank, int wins, int losses) {
    }

    /** Asks Loka about one player; made up in the tests. */
    interface Source {
        /** {@code null} for a player Loka does not know. */
        Record of(UUID player) throws ApiException;
    }

    static Source live(LokaApi loka) {
        return uuid -> {
            LokaPlayer player = loka.findPlayerByUuid(uuid, true);
            if (player == null) {
                return null;
            }
            LokaPlayer.Ranked potion = player.ranked().get(ArenaApi.Ladder.POTION);
            return potion == null ? new Record(player.name(), null, 0, 0)
                    : new Record(player.name(), potion.rank() == null ? null : potion.rank().label(), potion.wins(), potion.losses());
        };
    }

    /** A player as the database has them; {@code checkedAt} is 0 for one never asked about. */
    record Known(String player, String name, String lastMonth, String rank, int wins, int losses, long checkedAt) {
        boolean plays() {
            return rank != null && !rank.isBlank() && wins + losses > 0;
        }
    }

    private final LeaderboardStore store;
    private final Source source;
    private final Clock clock;
    private final long paceMillis;
    private Thread thread;
    private boolean ready;
    private String lastProblem;

    private volatile JsonObject board;
    private volatile long at;
    private volatile int asked;
    private volatile int known;

    RankedCollector(LeaderboardStore store, Source source, Clock clock, long paceMillis) {
        this.store = store;
        this.source = source;
        this.clock = clock;
        this.paceMillis = paceMillis;
    }

    void start() {
        thread = new Thread(this::run, "ranked");
        thread.setDaemon(true);
        thread.start();
    }

    void stop() {
        if (thread != null) {
            thread.interrupt();
        }
    }

    private void run() {
        try {
            while (true) {
                try {
                    int done = round();
                    if (lastProblem != null) {
                        lastProblem = null;
                        Log.info("Ranked board: reading again.");
                    }
                    if (done == 0) {
                        Thread.sleep(NOTHING_DUE_MILLIS);
                    }
                } catch (ApiException | SQLException | RuntimeException e) {
                    String problem = String.valueOf(e.getMessage());
                    if (!problem.equals(lastProblem)) {
                        Log.warn("Ranked board: " + problem + "; trying again every minute.");
                    }
                    lastProblem = problem;
                    Thread.sleep(RETRY_MILLIS);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Asks about the players most in need of it, and makes the board.
     *
     * @return how many were asked about
     */
    int round() throws ApiException, SQLException, InterruptedException {
        if (!ready) {
            store.createTables();
            ready = true;
        }
        List<Known> players = store.rankedPlayers(since());
        makeBoard(players);
        List<Known> due = due(players, clock.millis());
        if (due.size() > BATCH) {
            due = due.subList(0, BATCH);
        }
        for (Known player : due) {
            Record record;
            try {
                record = source.of(UUID.fromString(player.player()));
            } catch (ApiException e) {
                if (!e.notFound()) {
                    throw e;
                }
                record = null;
            }
            store.ranked(player.player(), record, clock.millis());
            Thread.sleep(paceMillis);
        }
        if (!due.isEmpty()) {
            makeBoard(store.rankedPlayers(since()));
        }
        return due.size();
    }

    /** The first month whose fighters are asked about. */
    private String since() {
        return com.betterloka.stats.BattleIndex.monthKey(LocalDate.ofInstant(clock.instant(),
                com.betterloka.stats.BattleIndex.ZONE).minusMonths(MONTHS - 1));
    }

    /**
     * Who to ask about, most pressing first: the top of the ladder if it has been a while, then those
     * never asked about, whoever fought last first, then the rest as their turn comes round.
     */
    static List<Known> due(List<Known> players, long now) {
        Set<String> top = new HashSet<>();
        for (Known player : ladder(players)) {
            if (top.size() < TOP) {
                top.add(player.player());
            }
        }
        List<Known> first = new ArrayList<>();
        List<Known> fresh = new ArrayList<>();
        List<Known> again = new ArrayList<>();
        for (Known player : players) {
            long age = now - player.checkedAt();
            if (player.checkedAt() == 0) {
                fresh.add(player);
            } else if (top.contains(player.player())) {
                if (age >= TOP_MILLIS) {
                    first.add(player);
                }
            } else if (age >= (player.plays() ? PLAYING_MILLIS : OTHERS_MILLIS)) {
                again.add(player);
            }
        }
        fresh.sort(Comparator.comparing(Known::lastMonth).reversed().thenComparing(Known::player));
        again.sort(Comparator.comparingLong(Known::checkedAt));
        first.addAll(fresh);
        first.addAll(again);
        return first;
    }

    /** Everybody ranked, best first: by rank, then by how far ahead of their losses their wins are. */
    static List<Known> ladder(List<Known> players) {
        return players.stream().filter(player -> player.plays() && ArenaRank.parse(player.rank()) != null)
                .sorted(Comparator.comparing((Known player) -> ArenaRank.parse(player.rank())).reversed()
                        .thenComparing(Comparator.comparingInt((Known player) -> player.wins() - player.losses()).reversed())
                        .thenComparing(Comparator.comparingInt(Known::wins).reversed())
                        .thenComparing(Known::player))
                .toList();
    }

    private void makeBoard(List<Known> players) {
        int seen = 0;
        long latest = 0;
        for (Known player : players) {
            if (player.checkedAt() > 0) {
                seen++;
                latest = Math.max(latest, player.checkedAt());
            }
        }
        JsonObject made = new JsonObject();
        made.addProperty("percent", players.isEmpty() ? 0 : seen == players.size() ? 100
                : Math.min(99, seen * 100 / players.size()));
        JsonArray rows = new JsonArray();
        for (Known player : ladder(players)) {
            if (rows.size() >= LeaderboardCollector.SIZE) {
                break;
            }
            JsonObject row = new JsonObject();
            row.addProperty("uuid", player.player());
            row.add("name", player.name() == null ? JsonNull.INSTANCE : new JsonPrimitive(player.name()));
            row.addProperty("value", player.wins());
            row.addProperty("fights", player.wins());
            row.addProperty("deaths", player.losses());
            row.addProperty("rank", player.rank());
            rows.add(row);
        }
        made.add("rows", rows);
        asked = seen;
        known = players.size();
        at = latest;
        board = made;
    }

    /** The board for the mod, or {@code null} before the database has been read. */
    JsonObject board() {
        JsonObject made = board;
        if (made == null) {
            return null;
        }
        JsonObject copy = made.deepCopy();
        long latest = at;
        copy.addProperty("age", latest == 0 ? -1 : Math.max(0, (clock.millis() - latest) / 1000));
        return copy;
    }

    String describe() {
        return "Ranked board: " + asked + " of " + known + " players read" + (lastProblem == null ? "" : "; " + lastProblem);
    }
}
