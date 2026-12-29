package com.betterloka.duel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The player's own duels, kept on this computer: last matches, the record against somebody, usual ping. */
class DuelLogTest {
    private static final UUID ME = new UUID(1, 1);
    private static final UUID ALT = new UUID(1, 2);
    private static final UUID RIVAL = new UUID(2, 1);
    private static final UUID OTHER = new UUID(2, 2);

    private static DuelStats.Summary duel(boolean won) {
        DuelStats stats = new DuelStats(10, 0);
        stats.swing();
        stats.swing();
        stats.hit(10, 20, 1000);
        stats.hit(20, 10, 1500);
        stats.decide(won ? DuelStats.Result.WON : DuelStats.Result.LOST, 2000);
        return stats.summary();
    }

    private static PingTrace.Summary ping(int ms) {
        PingTrace trace = new PingTrace();
        trace.sample(0, ms);
        return trace.summary(0, 1000);
    }

    @Test
    void keepsDuelsAcrossSessions(@TempDir Path dir) {
        Path file = dir.resolve("duels.json");
        DuelLog log = new DuelLog(file);
        DuelLog.Entry first = log.add(1, "Me", ME, "Rival", RIVAL, duel(true), ping(90));
        DuelLog.Entry second = log.add(2, "Me", ME, "Other", OTHER, duel(false), null);
        assertEquals(1, first.id());
        assertEquals(2, second.id());

        DuelLog again = new DuelLog(file);
        assertEquals("Rival", again.byId(1).opponentName());
        assertEquals(DuelStats.Result.LOST, again.byId(2).outcome());
        assertEquals(50, again.byId(1).you().accuracy());
        assertEquals(90, again.byId(1).yourPing().average());
        assertEquals(-1, again.byId(2).yourPing().average(), "no ping read is no ping, not 0");
        assertEquals(3, again.add(3, "Me", ME, "Rival", RIVAL, duel(true), null).id(), "numbers go on");
    }

    @Test
    void aResultThatComesLaterIsKept(@TempDir Path dir) {
        Path file = dir.resolve("duels.json");
        DuelLog log = new DuelLog(file);
        DuelStats unknown = new DuelStats(10, 0);
        unknown.hit(10, 20, 1000);
        DuelLog.Entry entry = log.add(1, "Me", ME, "Rival", RIVAL, unknown.summary(), null);
        assertEquals(DuelStats.Result.UNKNOWN, entry.outcome());
        assertNull(entry.resultBy());

        DuelLog.Entry told = log.resolve(entry.id(), DuelStats.Result.WON, null, "text");
        assertEquals(DuelStats.Result.WON, told.outcome());
        assertEquals("text", told.resultBy());
        assertEquals(DuelStats.Result.WON, log.resolve(entry.id(), DuelStats.Result.LOST, null, "text").outcome(),
                "a second word from the server does not undo the first");
        DuelLog.Entry recorded = log.resolve(entry.id(), DuelStats.Result.LOST, "pot", "profile");
        assertEquals(DuelStats.Result.LOST, recorded.outcome(), "Loka's own record wins");
        assertEquals("pot", recorded.ladder());

        DuelLog again = new DuelLog(file);
        assertEquals(DuelStats.Result.LOST, again.byId(entry.id()).outcome());
        assertEquals("profile", again.byId(entry.id()).resultBy());
        assertNull(again.resolve(99, DuelStats.Result.WON, null, "text"));
        assertEquals("fight", log.add(2, "Me", ME, "Rival", RIVAL, duel(true), null).resultBy());
    }

    @Test
    void theRecordBetweenTwoPlayersAndTheLatestMatches() {
        DuelLog log = new DuelLog(null);
        log.add(1, "Me", ME, "Rival", RIVAL, duel(true), ping(80));
        log.add(2, "Me", ME, "Other", OTHER, duel(false), null);
        log.add(3, "Me", ME, "Rival", RIVAL, duel(false), ping(100));
        log.add(4, "Alt", ALT, "Rival", RIVAL, duel(true), null);
        log.add(5, "Me", ME, "Rival", RIVAL, duel(true), null);

        DuelLog.Record record = log.between(ME, RIVAL, "Rival");
        assertEquals(2, record.wins());
        assertEquals(1, record.losses(), "the alt's win over them is the alt's");
        assertEquals(List.of(5, 3, 1), record.matches().stream().map(DuelLog.Entry::id).toList(), "newest first");

        assertEquals(List.of(5, 3, 2), log.recent(ME, 3).stream().map(DuelLog.Entry::id).toList());
        assertArrayEquals(new int[]{90, 2}, log.averagePing(ME), "over the two duels it was read in");
        assertNull(log.averagePing(ALT));
    }

    @Test
    void anOpponentWithNoUuidIsFoundByName() {
        DuelLog log = new DuelLog(null);
        log.add(1, "Me", ME, "Rival", null, duel(true), null);
        assertEquals(1, log.between(ME, null, "rival").wins());
    }

    @Test
    void onlyTheNewestAreKept() {
        DuelLog log = new DuelLog(null);
        for (int i = 0; i < DuelLog.KEEP + 5; i++) {
            log.add(i, "Me", ME, "Rival", RIVAL, duel(true), null);
        }
        assertNull(log.byId(1));
        assertNotNull(log.byId(DuelLog.KEEP + 5));
        assertEquals(DuelLog.KEEP, log.between(ME, RIVAL, "Rival").games());
    }

    @Test
    void whatOlderVersionsKeptAboutOpponentsIsDropped(@TempDir Path dir) throws java.io.IOException {
        Path file = dir.resolve("duels.json");
        new DuelLog(file).add(1, "Me", ME, "Rival", RIVAL, duel(true), ping(40));
        // As 0.65 wrote it: the opponent's side and ping beside the player's own.
        String old = java.nio.file.Files.readString(file).replaceFirst("\"yourPing\"",
                "\"them\":{\"swings\":9,\"hits\":5},\"theirPing\":{\"average\":85},\"yourPing\"");
        assertTrue(old.contains("theirPing"));
        java.nio.file.Files.writeString(file, old);
        DuelLog again = new DuelLog(file);
        assertEquals(40, again.byId(1).yourPing().average());
        again.add(2, "Me", ME, "Rival", RIVAL, duel(false), null);
        String written = java.nio.file.Files.readString(file);
        assertFalse(written.contains("theirPing") || written.contains("\"them\""));
    }
}
