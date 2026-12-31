package com.betterloka.assistantserver;

import com.betterloka.api.ApiException;
import com.betterloka.api.EldritchApi;
import com.betterloka.api.LokaApi;
import com.betterloka.api.model.BattleParticipant;
import com.betterloka.api.model.BattleZone;
import com.betterloka.api.model.LokaPlayer;
import com.betterloka.stats.BattleIndex;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Keeps the leaderboards in the database up to date, and hands them to the mod ready made.
 *
 * <p>The mod used to work them out itself: every player's game read the month's battles, and for RIVI
 * the whole archive, before the board was right. Here it is read once, for everybody. The first run
 * reads all of Loka's battle archive (some 520 pages) and this month's fights on EldritchBot (a few
 * hundred), a page a second; after that a round is one page of each, unless there was a new fight.
 *
 * <p>Everything counted is in {@link LeaderboardStore}, so a restart carries on where it was. Months
 * turn over by Loka's own clock, as in the mod.
 */
final class LeaderboardCollector {
    /** Players on a board; the mod shows twenty. */
    static final int SIZE = 20;
    private static final long ROUND_MILLIS = 3 * 60_000L;
    /** After a round that Loka, EldritchBot or the database cut short. */
    private static final long RETRY_MILLIS = 60_000L;
    /** Pages between two looks at what the boards say, while the archive is being read for the first time. */
    private static final int PAGES_BETWEEN_BOARDS = 5;
    /** A month is a few hundred fights at eight a page; this is only a guard. */
    private static final int MAX_LIST_PAGES = 250;
    /** How long a name is good for before Loka is asked again: players rename. */
    private static final long NAME_MILLIS = TimeUnit.DAYS.toMillis(7);

    /** Fight pages in a row that cannot be read after which the site is left alone until the next round. */
    private static final int GIVE_UP = 4;
    /** How long such a fight is tried again before it is taken to have been empty. */
    private static final long UNREAD_MILLIS = TimeUnit.HOURS.toMillis(3);

    private static final String BATTLES_PAGE = "battles_page";
    private static final String BATTLES_PAGES = "battles_pages";
    private static final String BATTLES_NEWEST = "battles_newest";
    private static final String BATTLES_HEAD = "battles_head";
    private static final String BATTLES_REACHED = "battles_reached";
    private static final String BATTLES_AT = "battles_at";
    private static final String CHARGES_WHOLE = "charges_whole";
    private static final String CHARGES_AT = "charges_at";

    /** Where the numbers come from; made up in the tests. */
    interface Source {
        LokaApi.BattlePage battles(int page) throws ApiException;

        List<EldritchApi.FightRow> fights(int page) throws ApiException;

        List<EldritchApi.Charges> charges(String fight) throws ApiException;

        /** A player's name, or {@code null}. */
        String name(UUID player) throws ApiException;
    }

    static Source live(LokaApi loka, EldritchApi eldritch) {
        return new Source() {
            @Override
            public LokaApi.BattlePage battles(int page) throws ApiException {
                return loka.fetchBattlePage(page);
            }

            @Override
            public List<EldritchApi.FightRow> fights(int page) throws ApiException {
                return eldritch.fetchFightList(page);
            }

            @Override
            public List<EldritchApi.Charges> charges(String fight) throws ApiException {
                return eldritch.fetchCharges(fight);
            }

            @Override
            public String name(UUID player) throws ApiException {
                LokaPlayer found = loka.findPlayerByUuid(player);
                return found == null ? null : found.name();
            }
        };
    }

    private final LeaderboardStore store;
    private final Source source;
    private final Clock clock;
    /** How long to wait between two requests of a long read. */
    private final long paceMillis;
    private final Map<String, Long> progress = new HashMap<>();
    /** A fight on the list: the month it counts for, and whether it is of today or yesterday. */
    private record Fight(String month, boolean recent) {
    }

    /** Fights listed but not read yet, once this run has listed them all; {@code null} before that. */
    private Map<String, Fight> left;
    /** Fights whose page could not be read or, just fought, had nobody on it; and when that was first seen. */
    private final Map<String, Long> unread = new HashMap<>();
    /** Players Loka has no name for, not asked about again until the server is restarted. */
    private final Set<String> nameless = new HashSet<>();
    private boolean ready;
    private Thread thread;
    private String lastProblem;

    /** What the mod is given, without its age; {@code null} until the database has been read. */
    private volatile JsonObject boards;
    private volatile long battlesAt;
    private volatile long chargesAt;
    private volatile int chargesRead;
    private volatile int chargesTotal;
    private volatile int battlesCounted;
    /** The ladder has its own reader; its board goes out with the others. */
    private volatile RankedCollector ranked;

    LeaderboardCollector(LeaderboardStore store, Source source, Clock clock, long paceMillis) {
        this.store = store;
        this.source = source;
        this.clock = clock;
        this.paceMillis = paceMillis;
    }

    void withRanked(RankedCollector ranked) {
        this.ranked = ranked;
    }

    void start() {
        if (ranked != null) {
            ranked.start();
        }
        thread = new Thread(this::run, "leaderboards");
        thread.setDaemon(true);
        thread.start();
    }

    void stop() {
        if (ranked != null) {
            ranked.stop();
        }
        if (thread != null) {
            thread.interrupt();
        }
    }

    private void run() {
        try {
            while (true) {
                Thread.sleep(round() ? ROUND_MILLIS : RETRY_MILLIS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * One look at what is new, added up, and the boards made from it.
     *
     * @return whether everything could be read
     */
    boolean round() throws InterruptedException {
        try {
            if (!ready) {
                store.createTables();
                progress.putAll(store.progress());
                battlesAt = progress.getOrDefault(BATTLES_AT, 0L);
                chargesAt = progress.getOrDefault(CHARGES_AT, 0L);
                ready = true;
            }
            // What the database already holds is served at once, before anything new is read.
            makeBoards();
            boolean first = progress.getOrDefault(BATTLES_HEAD, 0L) == 0;
            // The first time this month comes first, everything about it, and the years before it after.
            boolean whole = part("Loka's battles", () -> readBattles(first));
            if (first) {
                whole &= part("players' names", this::readNames);
                makeBoards();
            }
            whole &= part("EldritchBot's fights", this::readCharges);
            makeBoards();
            whole &= part("players' names", this::readNames);
            makeBoards();
            if (first && progress.getOrDefault(BATTLES_HEAD, 0L) == 0) {
                whole &= part("Loka's battle archive", () -> readBattles(false));
                whole &= part("players' names", this::readNames);
                makeBoards();
            }
            if (whole) {
                problem(null);
            }
            return whole;
        } catch (SQLException e) {
            problem("the database did not answer (" + e.getMessage() + ")");
            return false;
        } catch (RuntimeException e) {
            problem(e.toString());
            return false;
        }
    }

    private interface Part {
        void run() throws ApiException, SQLException, InterruptedException;
    }

    /** One of the sources failing leaves the others to be read. */
    private boolean part(String what, Part part) throws SQLException, InterruptedException {
        try {
            part.run();
            return true;
        } catch (ApiException e) {
            problem("could not read " + what + " (" + e.getMessage() + ")");
            return false;
        }
    }

    /** Said once, not every minute; and once more when it is over. */
    private void problem(String problem) {
        if (problem == null) {
            if (lastProblem != null) {
                Log.info("Leaderboards: reading again.");
            }
        } else if (!problem.equals(lastProblem)) {
            Log.warn("Leaderboards: " + problem + "; trying again every minute.");
        }
        lastProblem = problem;
    }

    // ---- kills: Loka's battle archive ----

    /**
     * Reads the archive from the front, newest battle first, back to where the last whole reading
     * began: normally one page, the first time all of it. A reading that is cut short goes on from
     * the page it had got to; battles fought meanwhile only push the older ones further back, so that
     * page may hold some already counted, never skip one.
     *
     * @param monthOnly to stop, for now, once this month is in
     */
    private void readBattles(boolean monthOnly) throws ApiException, SQLException, InterruptedException {
        long head = progress.getOrDefault(BATTLES_HEAD, 0L);
        int page = progress.getOrDefault(BATTLES_PAGE, 0L).intValue();
        long newest = page == 0 ? 0 : progress.getOrDefault(BATTLES_NEWEST, 0L);
        boolean first = head == 0;
        if (first && page == 0) {
            Log.info("Leaderboards: reading Loka's battle archive for the first time; about a quarter of an hour in all.");
        }
        while (true) {
            LokaApi.BattlePage read = source.battles(page);
            long oldest = Long.MAX_VALUE;
            List<LeaderboardStore.Battle> battles = new ArrayList<>();
            for (BattleZone battle : read.battles()) {
                if (battle.id() == null || battle.active() || battle.timeEnded() <= 0) {
                    continue;
                }
                newest = Math.max(newest, battle.timeEnded());
                oldest = Math.min(oldest, battle.timeEnded());
                battles.add(battle(battle));
            }
            battlesCounted += store.addBattles(battles);
            page++;
            boolean end = read.battles().isEmpty() || page >= read.totalPages();
            boolean done = end || oldest <= head;
            Map<String, Long> now = new LinkedHashMap<>();
            now.put(BATTLES_PAGE, done ? 0L : page);
            now.put(BATTLES_PAGES, (long) read.totalPages());
            now.put(BATTLES_NEWEST, newest);
            if (oldest != Long.MAX_VALUE) {
                now.put(BATTLES_REACHED, oldest);
            }
            if (done) {
                now.put(BATTLES_HEAD, Math.max(head, newest));
                now.put(BATTLES_AT, clock.millis());
            }
            keep(now);
            if (done) {
                battlesAt = clock.millis();
                if (first) {
                    Log.info("Leaderboards: the whole archive is in the database (" + page + " pages).");
                }
                return;
            }
            if (first && page % PAGES_BETWEEN_BOARDS == 0) {
                battlesAt = clock.millis();
                makeBoards();
            }
            if (monthOnly && monthPercent() == 100) {
                battlesAt = clock.millis();
                Log.info("Leaderboards: this month's battles are in the database; the older ones follow.");
                return;
            }
            Thread.sleep(paceMillis);
        }
    }

    private static LeaderboardStore.Battle battle(BattleZone battle) {
        List<LeaderboardStore.Part> players = new ArrayList<>();
        for (BattleParticipant player : battle.participants()) {
            // Signed up is not turned up: only those who were in the fight count, as in the mod.
            if (player.participated() && player.uuid() != null) {
                players.add(new LeaderboardStore.Part(player.uuid().toString(), player.kills(), player.deaths()));
            }
        }
        return new LeaderboardStore.Battle(battle.id(),
                BattleIndex.isRivi(battle.territory()) ? LeaderboardStore.RIVI : LeaderboardStore.CONQUEST,
                BattleIndex.monthKey(LocalDate.ofInstant(Instant.ofEpochMilli(battle.timeEnded()), BattleIndex.ZONE)), players);
    }

    // ---- charges: EldritchBot's fight pages ----

    /**
     * Reads the fights that are not in yet: the list of them until it comes to a page all counted,
     * then each one's own page. {@code charges_whole} is 0 from the moment something is found missing
     * until all of it is in; a server started while it is 0 lists the whole month again, since it
     * cannot know what was left.
     */
    private void readCharges() throws ApiException, SQLException, InterruptedException {
        LocalDate today = today();
        String month = BattleIndex.monthKey(today);
        LocalDate before = today.withDayOfMonth(1).minusDays(1);
        String last = BattleIndex.monthKey(before);
        // The last fights of a month end up in the list after it turned over; a month never begun is let be.
        boolean wantLast = store.begun(LeaderboardStore.CHARGES, last);
        boolean whole = left != null || progress.getOrDefault(CHARGES_WHOLE, 0L) == 1;

        Map<String, Fight> missing = new LinkedHashMap<>();
        int listed = 0;
        for (int page = 1; page <= MAX_LIST_PAGES; page++) {
            List<EldritchApi.FightRow> rows = source.fights(page);
            Map<String, Fight> wanted = new LinkedHashMap<>();
            boolean older = rows.isEmpty();
            for (EldritchApi.FightRow row : rows) {
                boolean recent = row.month() == today.getMonthValue() && row.day() >= today.getDayOfMonth() - 1
                        || row.month() == before.getMonthValue() && row.day() == before.getDayOfMonth() && today.getDayOfMonth() == 1;
                if (row.month() == today.getMonthValue()) {
                    wanted.put(row.id(), new Fight(month, recent));
                    listed++;
                } else if (row.month() == before.getMonthValue() && wantLast) {
                    wanted.put(row.id(), new Fight(last, recent));
                } else if (row.month() != today.getMonthValue() % 12 + 1) {
                    // Not next month's either, which another clock may be in already: older than what is wanted.
                    older = true;
                }
            }
            Set<String> counted = store.counted(LeaderboardStore.CHARGES, wanted.keySet());
            if (left != null) {
                counted.addAll(left.keySet());
            }
            boolean known = !wanted.isEmpty() && counted.containsAll(wanted.keySet());
            wanted.keySet().removeAll(counted);
            missing.putAll(wanted);
            if (older || known && whole) {
                break;
            }
            Thread.sleep(paceMillis);
        }
        if (left != null) {
            left.forEach(missing::putIfAbsent);
        }
        left = missing;
        if (!missing.isEmpty()) {
            keep(Map.of(CHARGES_WHOLE, 0L));
        }
        if (missing.size() > 20) {
            Log.info("Leaderboards: reading " + missing.size() + " fights on EldritchBot for the charges; about "
                    + Math.max(1, missing.size() * paceMillis / 45_000) + " minutes.");
        }
        chargesTotal = Math.max(listed, missing.size());
        chargesRead = chargesTotal - missing.size();
        int read = 0;
        int failures = 0;
        String failed = null;
        for (Map.Entry<String, Fight> fight : List.copyOf(missing.entrySet())) {
            Thread.sleep(paceMillis);
            List<LeaderboardStore.Taken> players;
            boolean unsure;
            try {
                players = players(source.charges(fight.getKey()));
                failures = 0;
                // Some fights never had anybody on their page; one just fought may still get them.
                unsure = players.isEmpty() && fight.getValue().recent();
            } catch (ApiException e) {
                failed = e.getMessage();
                if (++failures >= GIVE_UP) {
                    throw e;
                }
                players = List.of();
                unsure = true;
            }
            if (unsure && clock.millis() - unread.computeIfAbsent(fight.getKey(), key -> clock.millis()) < UNREAD_MILLIS) {
                // Tried again in the next rounds, but not for ever.
                continue;
            }
            store.addCharges(fight.getKey(), fight.getValue().month(), players);
            missing.remove(fight.getKey());
            unread.remove(fight.getKey());
            chargesRead++;
            chargesAt = clock.millis();
            if (++read % (4 * PAGES_BETWEEN_BOARDS) == 0) {
                makeBoards();
            }
        }
        chargesAt = clock.millis();
        if (failed == null) {
            keep(Map.of(CHARGES_WHOLE, missing.isEmpty() ? 1L : 0L, CHARGES_AT, chargesAt));
        } else {
            Log.info("Leaderboards: " + missing.size() + " fight(s) could not be read on EldritchBot (" + failed
                    + "); they are tried again in the next round.");
        }
    }

    private static List<LeaderboardStore.Taken> players(List<EldritchApi.Charges> page) {
        List<LeaderboardStore.Taken> players = new ArrayList<>();
        for (EldritchApi.Charges player : page) {
            UUID uuid = uuid(player.uuid());
            if (uuid != null) {
                players.add(new LeaderboardStore.Taken(uuid.toString(), player.name(), player.taken()));
            }
        }
        return players;
    }

    private static UUID uuid(String text) {
        try {
            return text != null && text.length() == 32 ? LokaApi.toUuid(text) : UUID.fromString(String.valueOf(text));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---- names ----

    /** Battles name nobody: whoever is on a board is looked up, and again every week. */
    private void readNames() throws ApiException, SQLException, InterruptedException {
        Set<String> players = new LinkedHashSet<>();
        String month = BattleIndex.monthKey(today());
        for (List<LeaderboardStore.Line> board : List.of(
                store.topKills(LeaderboardStore.CONQUEST, month, SIZE), store.topCharges(month, SIZE),
                store.topKills(LeaderboardStore.RIVI, month, SIZE), store.topKills(LeaderboardStore.RIVI, null, SIZE))) {
            board.forEach(line -> players.add(line.player()));
        }
        players.removeAll(nameless);
        players.removeAll(store.namedSince(players, clock.millis() - NAME_MILLIS));
        for (String player : players) {
            try {
                String name = source.name(UUID.fromString(player));
                if (name == null || name.isBlank()) {
                    nameless.add(player);
                } else {
                    store.name(player, name, clock.millis());
                }
            } catch (ApiException e) {
                if (!e.notFound()) {
                    throw e;
                }
                nameless.add(player);
            }
            Thread.sleep(paceMillis);
        }
    }

    // ---- what the mod is given ----

    private void keep(Map<String, Long> values) throws SQLException {
        store.progress(values);
        progress.putAll(values);
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), BattleIndex.ZONE);
    }

    private void makeBoards() throws SQLException {
        String month = BattleIndex.monthKey(today());
        JsonObject made = new JsonObject();
        made.addProperty("month", month);
        JsonObject all = new JsonObject();
        all.add("kills", board(store.topKills(LeaderboardStore.CONQUEST, month, SIZE), monthPercent()));
        all.add("charges", board(store.topCharges(month, SIZE), chargesPercent()));
        all.add("riviMonth", board(store.topKills(LeaderboardStore.RIVI, month, SIZE), monthPercent()));
        all.add("rivi", board(store.topKills(LeaderboardStore.RIVI, null, SIZE), archivePercent()));
        made.add("boards", all);
        boards = made;
    }

    private static JsonObject board(List<LeaderboardStore.Line> lines, int percent) {
        JsonObject board = new JsonObject();
        board.addProperty("percent", percent);
        JsonArray rows = new JsonArray();
        for (LeaderboardStore.Line line : lines) {
            JsonObject row = new JsonObject();
            row.addProperty("uuid", line.player());
            row.add("name", line.name() == null ? JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(line.name()));
            row.addProperty("value", line.value());
            row.addProperty("fights", line.fights());
            row.addProperty("deaths", line.deaths());
            rows.add(row);
        }
        board.add("rows", rows);
        return board;
    }

    private int archivePercent() {
        if (progress.getOrDefault(BATTLES_HEAD, 0L) > 0) {
            return 100;
        }
        long pages = progress.getOrDefault(BATTLES_PAGES, 0L);
        return pages <= 0 ? 0 : (int) Math.min(99, progress.getOrDefault(BATTLES_PAGE, 0L) * 100 / pages);
    }

    /** The archive is read newest first, so this month is whole long before all of it is. */
    private int monthPercent() {
        long reached = progress.getOrDefault(BATTLES_REACHED, 0L);
        if (progress.getOrDefault(BATTLES_HEAD, 0L) > 0) {
            return 100;
        }
        if (reached == 0) {
            return 0;
        }
        long start = today().withDayOfMonth(1).atStartOfDay(BattleIndex.ZONE).toInstant().toEpochMilli();
        long now = clock.millis();
        return reached < start ? 100 : (int) Math.max(0, Math.min(99, 100 * (now - reached) / Math.max(1, now - start)));
    }

    private int chargesPercent() {
        if (progress.getOrDefault(CHARGES_WHOLE, 0L) == 1 || progress.getOrDefault(CHARGES_AT, 0L) > 0) {
            // Once whole, a new fight or two on the way does not make it a board still being counted.
            return 100;
        }
        return chargesTotal <= 0 ? 0 : Math.min(99, chargesRead * 100 / chargesTotal);
    }

    /** The boards for the mod, each with how many seconds ago its source was last read. */
    AssistantService.Response response() {
        JsonObject made = boards;
        if (made == null) {
            return AssistantService.error(503, "not_ready", "The leaderboards are not ready yet.");
        }
        JsonObject body = made.deepCopy();
        body.addProperty("ok", true);
        JsonObject all = body.getAsJsonObject("boards");
        for (String name : all.keySet()) {
            long at = "charges".equals(name) ? chargesAt : battlesAt;
            all.getAsJsonObject(name).addProperty("age", at == 0 ? -1 : Math.max(0, (clock.millis() - at) / 1000));
        }
        RankedCollector ladder = ranked;
        JsonObject potion = ladder == null ? null : ladder.board();
        if (potion != null) {
            all.add("ranked", potion);
        }
        return new AssistantService.Response(200, body);
    }

    /** One line for the console's {@code status}. */
    String describe() {
        return String.format(Locale.ROOT, "Leaderboards: battles %d%% read, charges %d%% read, %d battles counted since the start%s",
                archivePercent(), chargesPercent(), battlesCounted, lastProblem == null ? "" : "; " + lastProblem)
                + (ranked == null ? "" : ". " + ranked.describe());
    }
}
