package com.betterloka.assistantserver;

import com.betterloka.api.ApiException;
import com.betterloka.api.EldritchApi;
import com.betterloka.api.LokaApi;
import com.betterloka.api.model.BattleParticipant;
import com.betterloka.api.model.BattleZone;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The leaderboards in the database: every battle added up once, whatever is cut short on the way. */
class LeaderboardTest {
    private static final ZoneId ZONE = com.betterloka.stats.BattleIndex.ZONE;
    private static final long HOUR = 3_600_000L;
    private static final UUID ANNA = new UUID(1, 1);
    private static final UUID BEN = new UUID(1, 2);

    /** A clock moved by hand. */
    private static final class Now extends Clock {
        private long millis;

        Now(int year, int month, int day) {
            millis = LocalDate.of(year, month, day).atTime(12, 0).atZone(ZONE).toInstant().toEpochMilli();
        }

        @Override
        public ZoneId getZone() {
            return ZONE;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis);
        }
    }

    /** Loka and EldritchBot, made up: newest first, twenty battles and eight fights to a page. */
    private static final class World implements LeaderboardCollector.Source {
        final List<BattleZone> battles = new ArrayList<>();
        final List<EldritchApi.FightRow> fights = new ArrayList<>();
        final Map<String, List<EldritchApi.Charges>> pages = new HashMap<>();
        /** Requests until the next one fails, or -1. */
        int failIn = -1;
        int asked;
        int names;
        Runnable onRequest = () -> {
        };

        private void ask() throws ApiException {
            asked++;
            onRequest.run();
            if (failIn >= 0 && failIn-- == 0) {
                throw new ApiException("HTTP 503", false);
            }
        }

        void battle(String territory, long at, Object... players) {
            List<BattleParticipant> in = new ArrayList<>();
            for (int i = 0; i < players.length; i += 3) {
                in.add(new BattleParticipant((UUID) players[i], (int) players[i + 1], (int) players[i + 2], true, true, null));
            }
            in.add(new BattleParticipant(new UUID(9, 9), 50, 0, false, false, null));
            battles.addFirst(new BattleZone("b" + battles.size() + "-" + at, territory, at - 1000, at, false, null, null, null,
                    null, in, 1, 1));
        }

        void fight(LocalDate day, Object... players) {
            String id = "f" + fights.size();
            fights.addFirst(new EldritchApi.FightRow(id, day.getMonthValue(), day.getDayOfMonth()));
            List<EldritchApi.Charges> in = new ArrayList<>();
            for (int i = 0; i < players.length; i += 2) {
                in.add(new EldritchApi.Charges(players[i].toString().replace("-", ""), "Old" + players[i].hashCode(), (int) players[i + 1]));
            }
            pages.put(id, in);
        }

        @Override
        public LokaApi.BattlePage battles(int page) throws ApiException {
            ask();
            int from = Math.min(battles.size(), page * 20);
            return new LokaApi.BattlePage(List.copyOf(battles.subList(from, Math.min(battles.size(), from + 20))),
                    (battles.size() + 19) / 20, battles.size());
        }

        @Override
        public List<EldritchApi.FightRow> fights(int page) throws ApiException {
            ask();
            int from = Math.min(fights.size(), (page - 1) * 8);
            return List.copyOf(fights.subList(from, Math.min(fights.size(), from + 8)));
        }

        @Override
        public List<EldritchApi.Charges> charges(String fight) throws ApiException {
            ask();
            if (!pages.containsKey(fight)) {
                throw new ApiException("No fight data on the EldritchBot page", false);
            }
            return pages.get(fight);
        }

        @Override
        public String name(UUID player) throws ApiException {
            ask();
            names++;
            return "P" + player.getLeastSignificantBits();
        }
    }

    /**
     * A fresh database: in memory, or with {@code BETTERLOKA_TEST_JDBC} set (e.g.
     * {@code jdbc:mariadb://localhost/test?user=root}) a real one, whose loka_ tables are emptied.
     */
    static DuelStore.Connections database() throws SQLException {
        String real = System.getenv("BETTERLOKA_TEST_JDBC");
        if (real != null && !real.isBlank()) {
            try (Connection connection = DriverManager.getConnection(real); Statement statement = connection.createStatement()) {
                statement.execute("DROP TABLE IF EXISTS loka_kills, loka_charges, loka_players, loka_counted, loka_progress, loka_ranked");
            }
            return () -> DriverManager.getConnection(real);
        }
        String url = "jdbc:h2:mem:boards" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";
        return () -> DriverManager.getConnection(url);
    }

    private static LeaderboardCollector collector(DuelStore.Connections database, World world, Clock clock) {
        return new LeaderboardCollector(new LeaderboardStore(database), world, clock, 0);
    }

    private static JsonObject board(LeaderboardCollector collector, String name) {
        return collector.response().body().getAsJsonObject("boards").getAsJsonObject(name);
    }

    /** {@code name value fights deaths} per line. */
    private static List<String> lines(LeaderboardCollector collector, String name) {
        List<String> out = new ArrayList<>();
        for (var element : board(collector, name).getAsJsonArray("rows")) {
            JsonObject row = element.getAsJsonObject();
            out.add(row.get("name").getAsString() + " " + row.get("value") + " " + row.get("fights") + " " + row.get("deaths"));
        }
        return out;
    }

    @Test
    void addsUpTheMonthAndTheWholeOfRivi() throws Exception {
        Now now = new Now(2026, 12, 10);
        World world = new World();
        world.battle("lilboi-3", now.millis - 40L * 24 * HOUR, ANNA, 7, 1);
        world.battle("west-1", now.millis - 40L * 24 * HOUR, ANNA, 100, 1);
        world.battle("west-1", now.millis - 30 * HOUR, ANNA, 3, 1, BEN, 5, 2);
        world.battle("lilboi-9", now.millis - 20 * HOUR, BEN, 4, 0);
        world.battle("north-7", now.millis - 10 * HOUR, ANNA, 2, 0, BEN, 0, 9);
        world.fight(LocalDate.of(2026, 11, 30), ANNA, 90);
        world.fight(LocalDate.of(2026, 12, 1), ANNA, 2, BEN, 5);
        world.fight(LocalDate.of(2026, 12, 9), ANNA, 3, BEN, 0);

        DuelStore.Connections database = database();
        LeaderboardCollector collector = collector(database, world, now);
        assertEquals("not_ready", collector.response().body().get("error").getAsString());
        assertTrue(collector.round());

        // Level on kills: fewer deaths first, as in the mod. Nobody is there who only signed up.
        assertEquals(List.of("P1 5 2 1", "P2 5 2 11"), lines(collector, "kills"));
        assertEquals(List.of("P1 5 2 0", "P2 5 2 0"), lines(collector, "charges").stream().sorted().toList());
        assertEquals(List.of("P2 4 1 0"), lines(collector, "riviMonth"));
        assertEquals(List.of("P1 7 1 1", "P2 4 1 0"), lines(collector, "rivi"));
        assertEquals("2026-12", collector.response().body().get("month").getAsString());
        for (String name : List.of("kills", "charges", "riviMonth", "rivi")) {
            assertEquals(100, board(collector, name).get("percent").getAsInt(), name);
            assertEquals(0, board(collector, name).get("age").getAsInt(), name);
        }

        // With nothing new, a look is one request of each kind, and names are not asked for again.
        world.asked = 0;
        now.millis += HOUR;
        assertEquals(3600, board(collector, "kills").get("age").getAsInt());
        assertTrue(collector.round());
        assertEquals(2, world.asked);
        assertEquals(0, board(collector, "kills").get("age").getAsInt());

        // A restart serves what is in the database even when nothing can be read.
        world.failIn = 0;
        LeaderboardCollector restarted = collector(database, world, now);
        restarted.round();
        assertEquals(List.of("P1 5 2 1", "P2 5 2 11"), lines(restarted, "kills"));
        assertEquals(100, board(restarted, "rivi").get("percent").getAsInt());
    }

    @Test
    void aNewMonthStartsEmptyAndTheOldOneIsFinished() throws Exception {
        Now now = new Now(2026, 12, 31);
        World world = new World();
        world.battle("west-1", now.millis - HOUR, ANNA, 3, 1);
        world.fight(LocalDate.of(2026, 12, 31), ANNA, 2);
        DuelStore.Connections database = database();
        LeaderboardCollector collector = collector(database, world, now);
        assertTrue(collector.round());

        // The last fight of December shows up when it is January already.
        world.battle("west-1", now.millis + 2 * HOUR, ANNA, 4, 0);
        world.fight(LocalDate.of(2026, 12, 31), ANNA, 5);
        now.millis += 24 * HOUR;
        world.battle("west-1", now.millis - HOUR, BEN, 1, 0);
        world.fight(LocalDate.of(2027, 1, 1), BEN, 6);
        assertTrue(collector.round());
        assertEquals("2027-01", collector.response().body().get("month").getAsString());
        assertEquals(List.of("P2 1 1 0"), lines(collector, "kills"));
        assertEquals(List.of("P2 6 1 0"), lines(collector, "charges"));
        LeaderboardStore store = new LeaderboardStore(database);
        assertEquals(7, store.topKills(LeaderboardStore.CONQUEST, "2026-12", 5).get(0).value());
        assertEquals(7, store.topCharges("2026-12", 5).get(0).value());
    }

    @Test
    void aFightPageThatCannotBeReadOrHasNobodyYetIsTriedAgain() throws Exception {
        Now now = new Now(2026, 12, 10);
        World world = new World();
        world.battle("west-1", now.millis - HOUR, ANNA, 1, 1);
        world.fight(LocalDate.of(2026, 12, 2));
        world.fight(LocalDate.of(2026, 12, 9), ANNA, 2);
        world.fight(LocalDate.of(2026, 12, 9), ANNA, 3);
        world.fight(LocalDate.of(2026, 12, 10), ANNA, 4);
        List<EldritchApi.Charges> broken = world.pages.remove("f1");
        List<EldritchApi.Charges> later = world.pages.put("f3", List.of());
        DuelStore.Connections database = database();
        LeaderboardCollector collector = collector(database, world, now);
        assertTrue(collector.round(), "one bad page does not hold up the rest");
        assertEquals(List.of("P1 3 1 0"), lines(collector, "charges"));
        assertEquals(50, board(collector, "charges").get("percent").getAsInt(), "the old empty one is done with, the other two are not");

        world.pages.put("f1", broken);
        now.millis += HOUR;
        assertTrue(collector.round());
        assertEquals(List.of("P1 5 2 0"), lines(collector, "charges"));
        assertEquals(100, board(collector, "charges").get("percent").getAsInt());

        // Forgotten by a restart, found again by listing the month once more.
        world.pages.put("f3", later);
        collector = collector(database, world, now);
        assertTrue(collector.round());
        assertEquals(List.of("P1 9 3 0"), lines(collector, "charges"));

        world.fight(LocalDate.of(2026, 12, 10));
        collector.round();
        now.millis += 4 * HOUR;
        collector.round();
        world.asked = 0;
        collector.round();
        assertEquals(2, world.asked, "a page that stays empty is given up on");
    }

    /** The database going away in the middle: nothing half added up, and it carries on by itself. */
    @Test
    void aDatabaseThatStopsAnsweringIsTriedAgain() throws Exception {
        Now now = new Now(2026, 12, 10);
        World world = new World();
        world.battle("west-1", now.millis - HOUR, ANNA, 3, 1);
        DuelStore.Connections database = database();
        boolean[] down = {true};
        LeaderboardCollector collector = collector(() -> {
            if (down[0]) {
                throw new SQLException("connection refused");
            }
            return database.open();
        }, world, now);
        assertFalse(collector.round());
        assertEquals(503, collector.response().status());
        down[0] = false;
        assertTrue(collector.round());
        assertEquals(List.of("P1 3 1 1"), lines(collector, "kills"));
    }

    /**
     * Battles and fights going on while the archive is read, requests failing anywhere, the server
     * restarted at any moment: in the end the database has exactly what was fought.
     */
    @Test
    void addsEverythingUpOnceWhateverIsCutShort() throws Exception {
        for (int seed = 0; seed < 12; seed++) {
            Random random = new Random(seed);
            Now now = new Now(2026, 12, 20);
            World world = new World();
            long[] at = {now.millis - 60L * 24 * HOUR};
            for (int i = 0; i < 150; i++) {
                fought(world, random, at[0] += random.nextInt(9) * HOUR);
            }
            now.millis = Math.max(now.millis, at[0] + HOUR);
            world.onRequest = () -> {
                if (random.nextInt(6) == 0) {
                    now.millis += HOUR;
                    fought(world, random, at[0] = now.millis - 60_000);
                }
            };
            DuelStore.Connections database = database();
            LeaderboardCollector collector = collector(database, world, now);
            for (int i = 0; i < 25; i++) {
                world.failIn = random.nextInt(25);
                collector.round();
                if (random.nextInt(3) == 0) {
                    collector = collector(database, world, now);
                }
            }
            world.failIn = -1;
            world.onRequest = () -> {
            };
            // What did not fit into the cut-short rounds is found in one whole one.
            assertTrue(collector.round(), "seed " + seed);
            check(world, now, new LeaderboardStore(database), "seed " + seed);
        }
    }

    private static void fought(World world, Random random, long at) {
        Object[] players = new Object[9];
        Object[] takers = new Object[6];
        int first = random.nextInt(20);
        for (int i = 0; i < 3; i++) {
            UUID who = new UUID(1, 1 + (first + i * 3) % 30);
            players[i * 3] = who;
            players[i * 3 + 1] = random.nextInt(8);
            players[i * 3 + 2] = random.nextInt(5);
            takers[i * 2] = who;
            takers[i * 2 + 1] = random.nextInt(4);
        }
        world.battle(random.nextInt(4) == 0 ? "lilboi-1" : "west-4", at, players);
        world.fight(LocalDate.ofInstant(Instant.ofEpochMilli(at), ZONE), takers);
    }

    private static void check(World world, Now now, LeaderboardStore store, String what) throws SQLException {
        Map<String, Map<String, int[]>> truth = new HashMap<>();
        for (BattleZone battle : world.battles) {
            String month = LocalDate.ofInstant(Instant.ofEpochMilli(battle.timeEnded()), ZONE).toString().substring(0, 7);
            String format = battle.territory().startsWith("lilboi") ? "rivi" : "conquest";
            for (BattleParticipant player : battle.participants()) {
                if (player.participated()) {
                    int[] sum = truth.computeIfAbsent(format + month, key -> new HashMap<>())
                            .computeIfAbsent(player.uuid().toString(), key -> new int[3]);
                    sum[0] += player.kills();
                    sum[1]++;
                    sum[2] += player.deaths();
                }
            }
        }
        for (var entry : truth.entrySet()) {
            String month = entry.getKey().substring(entry.getKey().length() - 7);
            List<LeaderboardStore.Line> lines = store.topKills(entry.getKey().substring(0, entry.getKey().length() - 7), month, 1000);
            Set<String> killers = new HashSet<>();
            for (LeaderboardStore.Line line : lines) {
                int[] sum = entry.getValue().get(line.player());
                assertEquals(List.of(sum[0], sum[1], sum[2]), List.of(line.value(), line.fights(), line.deaths()), what + " " + entry.getKey());
                killers.add(line.player());
            }
            entry.getValue().forEach((player, sum) -> assertEquals(sum[0] > 0, killers.contains(player), what));
        }
        String month = LocalDate.ofInstant(now.instant(), ZONE).toString().substring(0, 7);
        Map<String, Integer> taken = new HashMap<>();
        for (EldritchApi.FightRow row : world.fights) {
            if (row.month() == Integer.parseInt(month.substring(5))) {
                world.pages.get(row.id()).forEach(player -> taken.merge(LokaApi.toUuid(player.uuid()).toString(), player.taken(), Integer::sum));
            }
        }
        taken.values().removeIf(value -> value == 0);
        Map<String, Integer> kept = new HashMap<>();
        store.topCharges(month, 1000).forEach(line -> kept.put(line.player(), line.value()));
        assertEquals(taken, kept, what);
    }

    /** The mod's side of it: one request, no login. */
    @Test
    void theBoardsAreServedWithoutALogin() throws Exception {
        Now now = new Now(2026, 12, 10);
        World world = new World();
        world.battle("west-1", now.millis - HOUR, ANNA, 3, 1);
        LeaderboardCollector collector = collector(database(), world, now);
        collector.round();
        HttpApi api = new HttpApi(null, new DuelService(null, now), null, collector, false);
        HttpApi without = new HttpApi(null, new DuelService(null, now), false);
        api.start("127.0.0.1", 0);
        without.start("127.0.0.1", 0);
        try (HttpClient http = HttpClient.newHttpClient()) {
            HttpResponse<String> answer = http.send(HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + api.port() + "/v1/leaderboards")).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, answer.statusCode());
            JsonObject body = JsonParser.parseString(answer.body()).getAsJsonObject();
            assertTrue(body.get("ok").getAsBoolean());
            JsonArray rows = body.getAsJsonObject("boards").getAsJsonObject("kills").getAsJsonArray("rows");
            assertEquals(ANNA.toString(), rows.get(0).getAsJsonObject().get("uuid").getAsString());

            HttpResponse<String> none = http.send(HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + without.port() + "/v1/leaderboards")).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(503, none.statusCode());
            assertTrue(none.body().contains("no_database"));
        } finally {
            api.stop();
            without.stop();
        }
    }
}
