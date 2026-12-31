package com.betterloka.assistantserver;

import com.betterloka.api.ApiException;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The ladder the server puts together from players' own records. */
class RankedCollectorTest {
    private long now = Instant.parse("2026-12-20T12:00:00Z").toEpochMilli();
    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(now);
        }
    };
    private final Map<UUID, RankedCollector.Record> loka = new HashMap<>();
    private final List<UUID> asked = new ArrayList<>();
    private boolean down;

    private static UUID player(int n) {
        return new UUID(7, n);
    }

    private RankedCollector.Record ask(UUID player) throws ApiException {
        if (down) {
            throw new ApiException("HTTP 503", false);
        }
        asked.add(player);
        if (!loka.containsKey(player)) {
            throw new ApiException("HTTP 404", true);
        }
        return loka.get(player);
    }

    private static List<String> lines(JsonObject board) {
        List<String> out = new ArrayList<>();
        board.getAsJsonArray("rows").forEach(row -> out.add(row.getAsJsonObject().get("name").getAsString() + " "
                + row.getAsJsonObject().get("rank").getAsString() + " " + row.getAsJsonObject().get("fights")
                + "-" + row.getAsJsonObject().get("deaths")));
        return out;
    }

    @Test
    void theLadderIsSortedByRankAndKeptFresh() throws Exception {
        LeaderboardStore store = new LeaderboardStore(LeaderboardTest.database());
        store.createTables();
        store.addBattles(List.of(
                new LeaderboardStore.Battle("old", LeaderboardStore.CONQUEST, "2026-05", List.of(new LeaderboardStore.Part(player(9).toString(), 1, 0))),
                new LeaderboardStore.Battle("a", LeaderboardStore.CONQUEST, "2026-09", List.of(new LeaderboardStore.Part(player(1).toString(), 1, 0),
                        new LeaderboardStore.Part(player(5).toString(), 1, 0))),
                new LeaderboardStore.Battle("b", LeaderboardStore.RIVI, "2026-12", List.of(new LeaderboardStore.Part(player(2).toString(), 1, 0),
                        new LeaderboardStore.Part(player(3).toString(), 1, 0), new LeaderboardStore.Part(player(4).toString(), 1, 0)))));
        loka.put(player(1), new RankedCollector.Record("Anna", "Netherite II", 50, 10));
        loka.put(player(2), new RankedCollector.Record("Ben", "Netherite III", 40, 39));
        loka.put(player(3), new RankedCollector.Record("Cleo", "Netherite II", 90, 85));
        loka.put(player(4), new RankedCollector.Record("Dan", null, 0, 0));
        // Player 5 is not known to Loka at all, and player 9 has not fought for half a year.

        RankedCollector ranked = new RankedCollector(store, this::ask, clock, 0);
        assertNull(ranked.board());
        down = true;
        assertThrows(ApiException.class, ranked::round);
        assertEquals(0, ranked.board().get("percent").getAsInt());
        assertEquals(-1, ranked.board().get("age").getAsInt(), "nothing read yet, so the mod does not show it");

        down = false;
        assertEquals(5, ranked.round());
        assertEquals(List.of(player(2), player(3), player(4), player(1), player(5)), asked, "whoever fought last first");
        assertEquals(List.of("Ben Netherite III 40-39", "Anna Netherite II 50-10", "Cleo Netherite II 90-85"), lines(ranked.board()));
        assertEquals(100, ranked.board().get("percent").getAsInt());

        assertEquals(0, ranked.round(), "nobody is due straight after");
        now += RankedCollector.TOP_MILLIS;
        loka.put(player(1), new RankedCollector.Record("Anna", "Bedrock", 60, 10));
        assertEquals(3, ranked.round(), "only those on the ladder");
        assertEquals("Anna Bedrock 60-10", lines(ranked.board()).get(0));
        now += RankedCollector.OTHERS_MILLIS;
        assertEquals(5, ranked.round());

        // A server started again has it all from the database.
        RankedCollector again = new RankedCollector(store, this::ask, clock, 0);
        assertEquals(0, again.round());
        assertEquals("Anna Bedrock 60-10", lines(again.board()).get(0));
    }
}
