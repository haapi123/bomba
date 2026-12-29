package com.betterloka.duel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DuelTest {
    private static final int ME = 1;
    private static final int THEM = 2;
    private static final int BYSTANDER = 3;

    @Test
    void onlyLokasOwnLineFindsADuel() {
        assertTrue(DuelMessages.isMatchReady("Match Ready! [Click to join]"));
        assertTrue(DuelMessages.isMatchReady("  match ready! [click to join] "));
        assertTrue(DuelMessages.isMatchReady("Match Ready!"));
        assertFalse(DuelMessages.isMatchReady("Steve: Match Ready! [Click to join]"), "somebody typing it in chat");
        assertFalse(DuelMessages.isMatchReady("[Town] Steve » Match Ready! [Click to join]"));
        assertFalse(DuelMessages.isMatchReady("Match Ready! [Click to join] lol"));
        assertFalse(DuelMessages.isMatchReady(null));
    }

    /** Ten swings, six hits of which two crits and one sweep; hit back three times, one of them a crit. */
    private static DuelStats fight() {
        DuelStats duel = new DuelStats(ME, 0);
        long t = 1000;
        for (int i = 0; i < 10; i++) {
            duel.swing();
        }
        duel.hit(ME, THEM, t += 500);
        duel.crit(THEM, t);
        duel.hit(ME, THEM, t += 500);
        duel.hit(ME, THEM, t += 500);
        duel.sweep(t);
        duel.hit(THEM, ME, t += 500);
        duel.crit(ME, t);
        duel.hit(THEM, ME, t += 500);
        duel.hit(ME, THEM, t += 500);
        duel.crit(THEM, t);
        duel.hit(ME, THEM, t += 500);
        duel.hit(THEM, ME, t += 500);
        duel.hit(ME, THEM, t += 500);
        return duel;
    }

    @Test
    void thePlayersOwnHitsCritsAndSweeps() {
        DuelStats.Summary summary = fight().summary();
        assertEquals(THEM, summary.opponentId());
        DuelStats.Side you = summary.you();
        assertEquals(10, you.swings());
        assertEquals(6, you.hits());
        assertEquals(60, you.accuracy());
        assertEquals(2, you.crits(), "the opponent's crit is not the player's");
        assertEquals(33, you.critShare(), "of the hits landed");
        assertEquals(1, you.sweeps());
        assertEquals(17, you.sweepShare());
        assertEquals(3, you.bestCombo(), "three in a row before being hit back");
        assertEquals(4000, summary.millis(), "first hit to last");
        assertEquals(DuelStats.Result.UNKNOWN, summary.result());
    }

    @Test
    void nothingIsKeptAboutTheOpponentButWhoTheyWere() {
        assertEquals(java.util.List.of("you", "opponentId", "startedAt", "endedAt", "result"),
                java.util.Arrays.stream(DuelStats.Summary.class.getRecordComponents())
                        .map(java.lang.reflect.RecordComponent::getName).toList());
        assertEquals(java.util.List.of("id", "at", "selfName", "self", "opponentName", "opponent", "result", "millis",
                        "you", "yourPing", "ladder", "resultBy"),
                java.util.Arrays.stream(DuelLog.Entry.class.getRecordComponents())
                        .map(java.lang.reflect.RecordComponent::getName).toList());
    }

    @Test
    void theOpponentIsWhoeverThePlayerHitMost() {
        DuelStats duel = new DuelStats(ME, 0);
        duel.hit(BYSTANDER, ME, 100);
        assertEquals(BYSTANDER, duel.opponent(), "nobody hit yet: whoever hit the player");
        duel.hit(ME, THEM, 200);
        duel.hit(BYSTANDER, ME, 300);
        assertEquals(THEM, duel.opponent());
        duel.hit(BYSTANDER, THEM, 400);
        assertEquals(THEM, duel.opponent(), "a fight between two others is not this player's");
    }

    @Test
    void thePlayersDeathLosesIt() {
        DuelStats lost = fight();
        lost.died(9000);
        assertTrue(lost.over(9000));
        assertEquals(DuelStats.Result.LOST, lost.summary().result());
        lost.hit(ME, THEM, 9500);
        assertEquals(6, lost.summary().you().hits(), "nothing counts after the end");
    }

    @Test
    void quietForTwentySecondsIsTheEnd() {
        DuelStats duel = fight();
        assertFalse(duel.over(5500 + DuelStats.IDLE_END_MILLIS), "the last hit was at 5.5 s");
        assertTrue(duel.over(5500 + DuelStats.IDLE_END_MILLIS + 1));
    }

    @Test
    void aMatchNobodyFoughtIsForgottenAndNeverReported() {
        DuelStats duel = new DuelStats(ME, 0);
        duel.swing();
        assertFalse(duel.fought());
        assertFalse(duel.over(DuelStats.ARMED_TIMEOUT_MILLIS * 2), "not over: it never started");
        assertFalse(duel.stale(DuelStats.ARMED_TIMEOUT_MILLIS));
        assertTrue(duel.stale(DuelStats.ARMED_TIMEOUT_MILLIS + 1));
        duel.died(10);
        assertFalse(duel.decided(), "a death before any fight is not a duel lost");
    }

    @Test
    void aCritWithNoHitBeforeItIsNobodys() {
        DuelStats duel = new DuelStats(ME, 0);
        duel.crit(THEM, 100);
        duel.sweep(100);
        assertEquals(0, duel.summary().you().crits());
        assertEquals(0, duel.summary().you().sweeps());
    }

    @Test
    void aCritOrSweepIsOnlyEverAKindOfHit() {
        DuelStats duel = new DuelStats(ME, 0);
        duel.hit(ME, THEM, 1000);
        duel.sweep(1050);
        duel.sweep(1100);
        assertEquals(1, duel.summary().you().sweeps(), "one hit, one sweep at most");
        // A blow into the target's flashing frames: the sound, no hit — not a sweep of anything.
        duel.sweep(1000 + DuelStats.LINK_MILLIS + 200);
        assertEquals(1, duel.summary().you().sweeps());
        duel.hit(ME, THEM, 2000);
        duel.crit(THEM, 2010);
        duel.crit(THEM, 2020);
        duel.crit(THEM, 2000 + DuelStats.LINK_MILLIS + 100);
        assertEquals(1, duel.summary().you().crits());
        assertEquals(50, duel.summary().you().critShare());
        assertEquals(50, duel.summary().you().sweepShare());
    }

    @Test
    void theServersWordDecidesItWhenNobodyDies() {
        DuelStats notYet = new DuelStats(ME, 0);
        notYet.decide(DuelStats.Result.WON, 50);
        assertFalse(notYet.decided(), "before the fight it means nothing");

        DuelStats duel = new DuelStats(ME, 0);
        duel.hit(ME, THEM, 100);
        duel.decide(DuelStats.Result.LOST, 200);
        assertTrue(duel.over(200));
        assertEquals(DuelStats.Result.LOST, duel.summary().result());
        duel.hit(ME, THEM, 300);
        assertEquals(1, duel.summary().you().hits(), "nothing counts after the end");
        duel.decide(DuelStats.Result.WON, 400);
        assertEquals(DuelStats.Result.LOST, duel.summary().result(), "decided once");

        DuelSession session = new DuelSession();
        session.arm(ME, 0);
        session.duel().hit(ME, THEM, 100);
        session.moved(null, 1000);
        assertTrue(session.waiting());
        assertTrue(session.decide(DuelStats.Result.WON, 1100), "the word after the move, before the summary");
        assertEquals(DuelStats.Result.WON, session.pending().result());
        assertFalse(session.decide(DuelStats.Result.LOST, 1200), "already known");
    }

    @Test
    void thePlayersHealPotsAreCountedUntilTheEnd() {
        DuelStats duel = new DuelStats(ME, 0);
        duel.pot();
        duel.hit(ME, THEM, 100);
        duel.pot();
        assertEquals(2, duel.summary().you().pots());
        duel.died(200);
        duel.pot();
        assertEquals(2, duel.summary().you().pots(), "nothing counts after the end");

        DuelLog.Side side = DuelLog.Side.of(duel.summary().you());
        assertEquals(DuelStats.KIT_POTS - 2, side.potsLeft());
        assertEquals(-1, new DuelLog.Side(1, 1, 0, 0, 1, null).potsLeft(), "a duel from before pots were counted");
        assertEquals(0, new DuelLog.Side(1, 1, 0, 0, 1, 30).potsLeft(), "never below none");
    }

    @Test
    void potsBeforeTheFightOnAnotherServerAreForgotten() {
        DuelStats duel = new DuelStats(ME, 0);
        duel.pot();
        duel.rebind(7);
        duel.pot();
        duel.hit(7, THEM, 100);
        assertEquals(1, duel.summary().you().pots());
    }

    @Test
    void fewerSwingsSeenThanHitsIsNoShareAtAll() {
        DuelStats duel = new DuelStats(ME, 0);
        duel.hit(ME, THEM, 100);
        duel.hit(ME, THEM, 700);
        duel.swing();
        assertEquals(2, duel.summary().you().hits());
        assertEquals(-1, duel.summary().you().accuracy(), "two hits, one swing seen: not 100%");
        duel.swing();
        duel.swing();
        assertEquals(67, duel.summary().you().accuracy());
        assertEquals(0, new DuelStats(ME, 0).summary().you().accuracy(), "nothing at all is 0, not unknown");
    }

    @Test
    void theSummaryKnowsWhenTheFightWas() {
        DuelStats duel = new DuelStats(ME, 1000);
        duel.hit(ME, THEM, 5000);
        duel.hit(THEM, ME, 9000);
        DuelStats.Summary summary = duel.summary();
        assertEquals(5000, summary.startedAt());
        assertEquals(9000, summary.endedAt());
        assertEquals(4000, summary.millis());
    }
}
