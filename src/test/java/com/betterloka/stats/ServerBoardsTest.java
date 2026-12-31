package com.betterloka.stats;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the server's boards are shown, and when the mod works a board out itself. */
class ServerBoardsTest {
    private long now = 1_000_000;
    private LocalDate today = LocalDate.of(2026, 12, 31);
    private int asked;
    private CompletableFuture<JsonObject> answer = new CompletableFuture<>();
    private final ServerBoards boards = new ServerBoards(() -> {
        asked++;
        return answer;
    }, () -> today, () -> now);

    private static JsonObject answer(int riviPercent, int chargesAge) {
        String rows = "[{\"uuid\":\"" + new UUID(1, 1) + "\",\"name\":\"Anna\",\"value\":12,\"fights\":3,\"deaths\":2},"
                + "{\"uuid\":\"" + new UUID(1, 2) + "\",\"name\":null,\"value\":9,\"fights\":1,\"deaths\":0},"
                + "{\"uuid\":\"nonsense\",\"name\":\"X\"},{\"uuid\":\"" + new UUID(1, 3) + "\",\"name\":\"§4Bad name\",\"value\":1}]";
        return JsonParser.parseString("{\"ok\":true,\"month\":\"2026-12\",\"boards\":{"
                + "\"kills\":{\"percent\":100,\"age\":30,\"rows\":" + rows + "},"
                + "\"charges\":{\"percent\":0,\"age\":" + chargesAge + ",\"rows\":[]},"
                + "\"rivi\":{\"percent\":" + riviPercent + ",\"age\":30,\"rows\":" + rows + "},"
                + "\"riviMonth\":{\"percent\":100,\"age\":30,\"rows\":[]}}}").getAsJsonObject();
    }

    @Test
    void theServersBoardsAreShownAndAskedForAgain() {
        assertTrue(boards.waiting(), "before it is asked, it is worth asking");
        boards.refreshIfDue();
        boards.refreshIfDue();
        assertEquals(1, asked);
        assertTrue(boards.waiting());
        answer.complete(answer(100, 30));
        assertFalse(boards.waiting());

        ServerBoards.Served kills = boards.usable(ServerBoards.KILLS);
        assertEquals(3, kills.lines().size(), "a row with no player is left out");
        assertEquals(new ServerBoards.Line(new UUID(1, 1), "Anna", 12, 3, 2, null), kills.lines().get(0));
        assertNull(kills.lines().get(1).name());
        assertNull(kills.lines().get(2).name(), "not a Minecraft name");

        now += 15_000;
        boards.refreshIfDue();
        assertEquals(2, asked, "one board is not whole yet, so it asks again soon");
    }

    @Test
    void aWholeAnswerIsKeptForAMinute() {
        JsonObject whole = answer(100, 30);
        whole.getAsJsonObject("boards").getAsJsonObject("charges").addProperty("percent", 100);
        answer.complete(whole);
        boards.refreshIfDue();
        now += 59_000;
        boards.refreshIfDue();
        assertEquals(1, asked);
        now += 2_000;
        boards.refreshIfDue();
        assertEquals(2, asked);
    }

    @Test
    void aBoardTheServerCannotVouchForIsReadFromItsSource() {
        answer.complete(answer(40, -1));
        boards.refreshIfDue();
        assertNull(boards.usable(ServerBoards.CHARGES), "it has never read them");
        assertEquals(40, boards.usable(ServerBoards.RIVI).percent());

        today = LocalDate.of(2027, 1, 1);
        assertNull(boards.usable(ServerBoards.KILLS), "last month's");
        assertNull(boards.usable(ServerBoards.RIVI_MONTH));
        assertNotNull(boards.usable(ServerBoards.RIVI), "every fight there is does not turn over");

        now += 4 * 3_600_000L;
        assertNull(boards.usable(ServerBoards.RIVI), "hours old");
    }

    @Test
    void theLadderComesWithRanksAndDoesNotTurnOverWithTheMonth() {
        JsonObject body = answer(100, 30);
        body.getAsJsonObject("boards").add("ranked", JsonParser.parseString("{\"percent\":60,\"age\":5,\"rows\":[{\"uuid\":\""
                + new UUID(1, 1) + "\",\"name\":\"Anna\",\"value\":20,\"fights\":20,\"deaths\":4,\"rank\":\"Netherite II\"}]}"));
        answer.complete(body);
        boards.refreshIfDue();
        today = LocalDate.of(2027, 1, 1);
        ServerBoards.Line anna = boards.usable(ServerBoards.RANKED).lines().get(0);
        assertEquals("Netherite II", anna.rank().label());
        assertEquals(20, anna.fights());
        assertEquals(4, anna.deaths());
    }

    @Test
    void aServerThatDoesNotAnswerIsNotWaitedFor() {
        boards.refreshIfDue();
        now += ServerBoards.PATIENCE_MILLIS;
        assertFalse(boards.waiting(), "still asking, but the board is read meanwhile");
        answer.completeExceptionally(new IllegalStateException("offline"));
        assertFalse(boards.waiting());
        assertNull(boards.usable(ServerBoards.KILLS));
        boards.refreshIfDue();
        assertEquals(1, asked, "and it is let be for a moment");
        answer = new CompletableFuture<>();
        now += 15_000;
        boards.refreshIfDue();
        assertEquals(2, asked);
        assertFalse(boards.waiting(), "asking again does not take away the board read meanwhile");
        answer.complete(answer(100, 30));
        assertNotNull(boards.usable(ServerBoards.KILLS), "back again");
    }
}
