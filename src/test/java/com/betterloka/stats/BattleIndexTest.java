package com.betterloka.stats;

import com.betterloka.api.ApiException;
import com.betterloka.api.LokaApi;
import com.betterloka.api.model.BattleParticipant;
import com.betterloka.api.model.BattleZone;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rules the battle archive is folded by.
 *
 * <p>The sweep itself needs the network and is exercised in the client; what is decided here is the
 * arithmetic and the Rivi/Conquest divide, which is what the two totals on the profile rest on.
 */
class BattleIndexTest {
    /**
     * Loka names a battle for the hex it was fought over, and the prefix is the world. Rivina is
     * {@code lilboi}; Balak, whose battles look similar and are not Rivi, is {@code bigboi}.
     */
    @Test
    void rivinaBattlesAreTheRiviOnes() {
        assertTrue(BattleIndex.isRivi("lilboi-9"));
        assertTrue(BattleIndex.isRivi("lilboi-15"));

        assertFalse(BattleIndex.isRivi("bigboi-14"), "Balak is a Conquest continent, not Rivi");
        assertFalse(BattleIndex.isRivi("west-125"));
        assertFalse(BattleIndex.isRivi("north-3"));
        assertFalse(BattleIndex.isRivi("south-88"));
    }

    @Test
    void aBattleWithNoNameIsNotRivi() {
        assertFalse(BattleIndex.isRivi(null));
        assertFalse(BattleIndex.isRivi(""));
    }

    @Test
    void monthsAreKeyedSortablyAndZeroPadded() {
        assertEquals("2026-09", BattleIndex.monthKey(LocalDate.of(2026, 9, 8)));
        assertEquals("2026-01", BattleIndex.monthKey(LocalDate.of(2026, 1, 31)));
        assertTrue("2026-09".compareTo("2026-10") < 0, "keys have to sort as dates do");
    }

    @Test
    void bucketsAddUp() {
        BattleIndex.Bucket first = new BattleIndex.Bucket(3, 12, 4);
        BattleIndex.Bucket second = new BattleIndex.Bucket(2, 5, 6);

        BattleIndex.Bucket sum = first.plus(second);

        assertEquals(5, sum.fights());
        assertEquals(17, sum.kills());
        assertEquals(10, sum.deaths());
    }

    /** A player who never died has a ratio, not a division by zero. */
    @Test
    void aFlawlessRecordCountsItsKills() {
        assertEquals(7.0, new BattleIndex.Bucket(2, 7, 0).killDeathRatio());
        assertEquals("7.00", new BattleIndex.Bucket(2, 7, 0).killDeathText());
    }

    @Test
    void anEmptyBucketSaysSo() {
        assertTrue(BattleIndex.Bucket.EMPTY.isEmpty());
        assertFalse(new BattleIndex.Bucket(1, 0, 0).isEmpty());
    }

    @Test
    void aPlayerWithNoRecordIsEmptyRatherThanNull() {
        assertTrue(BattleIndex.PlayerRecord.EMPTY.isEmpty());
        assertTrue(BattleIndex.PlayerRecord.EMPTY.rivi("2026-09").isEmpty());
        assertTrue(BattleIndex.PlayerRecord.EMPTY.conquest("2026-09").isEmpty());
    }

    @Test
    void progressReportsHowFarTheSweepHasGot() {
        BattleIndex.Progress half = new BattleIndex.Progress(true, 4000, 8000, 211, 423);

        assertEquals(50, half.percent());
        assertFalse(half.complete());
        assertTrue(new BattleIndex.Progress(false, 8000, 8445, 423, 423).complete());
    }

    /** Before the first page lands there is no total, and a percentage of nothing is not 100. */
    @Test
    void progressBeforeAnythingIsKnownIsZero() {
        BattleIndex.Progress nothing = new BattleIndex.Progress(false, 0, 0, 0, 0);

        assertEquals(0, nothing.percent());
        assertFalse(nothing.complete());
    }

    /**
     * Progress is counted in pages, not in battles folded.
     *
     * <p>Battles nobody turned up to contribute nothing to anybody's totals, so a finished build
     * has read every page while having folded fewer battles than the archive holds. Counting the
     * folded ones left it looking unfinished for ever, and stalled the build at a quarter of the
     * archive while it re-read pages it already had.
     */
    @Test
    void aFinishedBuildIsCompleteEvenWithBattlesThatFoldedNothing() {
        BattleIndex.Progress done = new BattleIndex.Progress(false, 7100, 8445, 423, 423);

        assertTrue(done.complete(), "every page read is a finished build");
        assertEquals(100, done.percent());
    }

    // --- keeping up with the archive ---

    private static final UUID ANNA = new UUID(1, 1);
    private static final UUID BEN = new UUID(1, 2);

    /** An archive of battles, newest first and twenty to a page, as Loka serves it. */
    private static final class Archive implements BattleIndex.Archive {
        private final List<BattleZone> battles = new ArrayList<>();
        private int failFrom = Integer.MAX_VALUE;
        private int asked;

        /** @param at when it ended; a battle has Anna on 3 kills and Ben on 1 */
        void fought(String name, long at) {
            battles.addFirst(new BattleZone("b" + at, name, at - 1000, at, false, null, null, null, null,
                    List.of(new BattleParticipant(ANNA, 3, 1, true, true, null), new BattleParticipant(BEN, 1, 3, false, true, null)), 1, 1));
        }

        @Override
        public LokaApi.BattlePage page(int page, boolean background) throws ApiException {
            asked++;
            if (page >= failFrom) {
                throw new ApiException("down", false);
            }
            int from = Math.min(battles.size(), page * LokaApi.PAGE_SIZE);
            return new LokaApi.BattlePage(List.copyOf(battles.subList(from, Math.min(battles.size(), from + LokaApi.PAGE_SIZE))),
                    (battles.size() + LokaApi.PAGE_SIZE - 1) / LokaApi.PAGE_SIZE, battles.size());
        }
    }

    private static void build(BattleIndex index) {
        for (int i = 0; i < 100 && index.sweep() && !index.progress().complete(); i++) {
            // Until it is whole or gives up.
        }
    }

    /** Every battle since the last sweep is added, however many pages of them there are. */
    @Test
    void nothingFoughtSinceTheLastSweepIsLost(@TempDir Path dir) {
        Archive archive = new Archive();
        long now = System.currentTimeMillis();
        for (int i = 0; i < 130; i++) {
            archive.fought(i % 10 == 0 ? "lilboi-3" : "north-3", now - 1_000_000 + i * 1000L);
        }
        BattleIndex index = new BattleIndex(archive, dir.resolve("index.json"));
        build(index);
        assertTrue(index.progress().complete());
        assertEquals(117 * 3, index.top(false, null, 5).getFirst().bucket().kills());
        assertEquals(13 * 3, index.top(true, null, 5).getFirst().bucket().kills());

        for (int i = 0; i < 75; i++) {
            archive.fought("north-3", now + i * 1000L);
        }
        index.sweep();
        assertEquals((117 + 75) * 3, index.top(false, null, 5).getFirst().bucket().kills());
        index.sweep();
        assertEquals((117 + 75) * 3, index.top(false, null, 5).getFirst().bucket().kills(), "and none is counted twice");
        assertEquals(117 + 75, index.top(false, null, 5).get(1).bucket().fights());
    }

    /** A sweep cut off before it met what it had leaves the index as it was, to be caught up later. */
    @Test
    void aSweepCutShortLeavesNoGap(@TempDir Path dir) {
        Archive archive = new Archive();
        long now = System.currentTimeMillis();
        for (int i = 0; i < 60; i++) {
            archive.fought("north-3", now - 1_000_000 + i * 1000L);
        }
        BattleIndex index = new BattleIndex(archive, dir.resolve("index.json"));
        build(index);
        for (int i = 0; i < 50; i++) {
            archive.fought("north-3", now + i * 1000L);
        }
        archive.failFrom = 1;
        index.sweep();
        assertTrue(index.failed());
        assertEquals(60 * 3, index.top(false, null, 1).getFirst().bucket().kills());
        archive.failFrom = Integer.MAX_VALUE;
        index.sweep();
        assertEquals(110 * 3, index.top(false, null, 1).getFirst().bucket().kills());
    }

    @Test
    void theTopIsByKillsAndForAMonthOrForAll(@TempDir Path dir) {
        Archive archive = new Archive();
        long now = System.currentTimeMillis();
        archive.fought("lilboi-3", now - 70L * 24 * 60 * 60 * 1000);
        archive.fought("lilboi-3", now - 1000);
        BattleIndex index = new BattleIndex(archive, dir.resolve("index.json"));
        assertFalse(index.coversMonth(), "nothing read yet");
        build(index);
        assertTrue(index.coversMonth());
        List<BattleIndex.Top> all = index.top(true, null, 20);
        assertEquals(List.of(ANNA, BEN), all.stream().map(BattleIndex.Top::uuid).toList());
        assertEquals(6, all.getFirst().bucket().kills());
        assertEquals(3, index.top(true, BattleIndex.monthKey(java.time.LocalDate.ofInstant(
                java.time.Instant.ofEpochMilli(now - 1000), BattleIndex.ZONE)), 20).getFirst().bucket().kills());
        assertEquals(1, index.top(true, null, 1).size());
        assertTrue(index.top(false, null, 20).isEmpty(), "RIVI is not Conquest");
    }
}
