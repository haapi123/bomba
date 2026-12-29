package com.betterloka.duel;

import java.util.HashMap;
import java.util.Map;

/**
 * One duel, counted for the player themself and nobody else.
 *
 * <ul>
 *   <li><b>Swings</b>: their own left clicks with a weapon in hand.</li>
 *   <li><b>Hits</b>: the server's damage event naming them as the attacker; only melee.</li>
 *   <li><b>Crits</b>: the crit animation the server plays on whoever they just hit.</li>
 *   <li><b>Sweeps</b>: the sweep sound, which the server plays where they stand.</li>
 *   <li><b>Pots</b>: the splash Instant Health II they threw.</li>
 * </ul>
 *
 * <p>Nothing is counted for the opponent: Loka's staff allow a mod to read the player's own duel
 * statistics, not the other player's. A blow the player takes ends their combo and shows the fight
 * is still on, and that is all it is used for.
 *
 * <p>A crit or a sweep is only ever a kind of hit: each one is tied to a hit counted a moment before
 * it, and to only one. The server plays both even for a blow that lands while the target is still
 * flashing from the last one — which sends no damage event and is not counted as a hit — so counted
 * on their own they could come to more than the hits.
 *
 * <p>Plain Java: entity ids in, numbers out.
 */
public final class DuelStats {
    /** A duel nobody has struck in this long is over. */
    public static final long IDLE_END_MILLIS = 20_000;
    /** "Match Ready!" with no fight after it for this long was not a duel this player fought. */
    public static final long ARMED_TIMEOUT_MILLIS = 5 * 60_000;
    /** How soon after its hit a crit or a sweep arrives: the same server tick, give or take a little. */
    static final long LINK_MILLIS = 300;
    /** The splash Instant Health II a duel kit starts with. */
    public static final int KIT_POTS = 24;

    /** One counted hit, and whether it has been called a crit or a sweep yet. */
    private static final class Blow {
        final long at;
        boolean crit;
        boolean sweep;

        Blow(long at) {
            this.at = at;
        }
    }

    /** The player's numbers. */
    public static final class Side {
        private int swings;
        private int hits;
        private int crits;
        private int sweeps;
        private int combo;
        private int bestCombo;
        private int pots;

        /** Splash Instant Health II thrown. */
        public int pots() {
            return pots;
        }

        public int swings() {
            return swings;
        }

        public int hits() {
            return hits;
        }

        public int crits() {
            return crits;
        }

        public int sweeps() {
            return sweeps;
        }

        public int bestCombo() {
            return bestCombo;
        }

        /**
         * Hits landed of swings made, 0–100, or -1 when fewer swings were seen than hits landed: then
         * not all of them were seen, and a share of what was would be made up.
         */
        public int accuracy() {
            if (swings < hits) {
                return -1;
            }
            return swings == 0 ? 0 : Math.round(hits * 100f / swings);
        }

        /** Of the hits landed, the share that were crits, 0–100. */
        public int critShare() {
            return hits == 0 ? 0 : Math.round(crits * 100f / hits);
        }

        public int sweepShare() {
            return hits == 0 ? 0 : Math.round(sweeps * 100f / hits);
        }
    }

    /** How a duel ended, as far as the client can tell. */
    public enum Result {
        WON, LOST, UNKNOWN
    }

    /** What the duel came to: from its first hit to its last, both as wall-clock times. */
    public record Summary(Side you, int opponentId, long startedAt, long endedAt, Result result) {
        public long millis() {
            return Math.max(0, endedAt - startedAt);
        }

        Summary withResult(Result decided) {
            return new Summary(you, opponentId, startedAt, endedAt, decided);
        }
    }

    /** This player's entity id — a different number on every server, so it can change before the fight. */
    private int self;
    private final long armedAt;
    private final Side you = new Side();
    /** The player's hits on each other player: who the duel was against. */
    private final Map<Integer, Integer> hitsOn = new HashMap<>();
    /** The player's last hit on each victim, for its crit, and the last of all, for its sweep. */
    private final Map<Integer, Blow> lastBlowOn = new HashMap<>();
    private Blow lastBlow;
    /** Whoever last hit the player: the opponent, if the player never landed a hit. */
    private int lastAttacker = -1;
    private long firstHitAt;
    private long lastCombatAt;
    /** How it ended, once it has. */
    private Result decided;

    public DuelStats(int self, long now) {
        this.self = self;
        this.armedAt = now;
    }

    /**
     * The player is now {@code newSelf}: on Loka a duel is found on one server and fought on another,
     * and every server numbers its entities its own way. Only before the fight: after it, being moved
     * somewhere is the end of the duel, not a new start.
     */
    public void rebind(int newSelf) {
        if (fought() || newSelf == self) {
            return;
        }
        self = newSelf;
        you.swings = 0;
        you.pots = 0;
    }

    public boolean fought() {
        return firstHitAt != 0;
    }

    /** The player swung a weapon. */
    public void swing() {
        if (decided == null) {
            you.swings++;
        }
    }

    /** The player threw a splash Instant Health II. */
    public void pot() {
        if (decided == null) {
            you.pots++;
        }
    }

    /**
     * A melee hit that did damage. The player's own is counted; one they took ends their combo and
     * keeps the duel going; one between two others is nothing to do with it.
     */
    public void hit(int attacker, int victim, long now) {
        if (decided != null || attacker == victim || (attacker != self && victim != self)) {
            return;
        }
        if (attacker == self) {
            you.hits++;
            you.combo++;
            you.bestCombo = Math.max(you.bestCombo, you.combo);
            hitsOn.merge(victim, 1, Integer::sum);
            lastBlow = new Blow(now);
            lastBlowOn.put(victim, lastBlow);
        } else {
            you.combo = 0;
            lastAttacker = attacker;
        }
        if (firstHitAt == 0) {
            firstHitAt = now;
        }
        lastCombatAt = now;
    }

    /** The crit animation on {@code victim}: the hit the player just landed on them was a crit. */
    public void crit(int victim, long now) {
        Blow blow = lastBlowOn.get(victim);
        if (decided == null && blow != null && !blow.crit && now - blow.at <= LINK_MILLIS) {
            blow.crit = true;
            you.crits++;
        }
    }

    /** The sweep sound where the player stands: the hit they just made was a sweep. */
    public void sweep(long now) {
        Blow blow = lastBlow;
        if (decided == null && blow != null && !blow.sweep && now - blow.at <= LINK_MILLIS) {
            blow.sweep = true;
            you.sweeps++;
        }
    }

    /** The player died: the duel is lost. */
    public void died(long now) {
        if (decided == null && fought()) {
            decided = Result.LOST;
            lastCombatAt = now;
        }
    }

    /**
     * The server said how it went — Loka ends a duel on the lethal blow without letting anybody die,
     * so this is usually how a duel is decided (see {@link DuelOutcome}).
     */
    public void decide(Result result, long now) {
        if (decided == null && fought() && result != null && result != Result.UNKNOWN) {
            decided = result;
            lastCombatAt = now;
        }
    }

    /** Whoever the player hit most, else whoever last hit them; -1 before either. */
    public int opponent() {
        int best = -1;
        int most = 0;
        for (Map.Entry<Integer, Integer> entry : hitsOn.entrySet()) {
            if (entry.getValue() > most) {
                most = entry.getValue();
                best = entry.getKey();
            }
        }
        return best == -1 ? lastAttacker : best;
    }

    public boolean decided() {
        return decided != null;
    }

    /** Over by itself: decided, or nobody has struck for a while. */
    public boolean over(long now) {
        return decided() || (fought() && now - lastCombatAt > IDLE_END_MILLIS);
    }

    /** "Match Ready!" long ago and nothing since. */
    public boolean stale(long now) {
        return !fought() && now - armedAt > ARMED_TIMEOUT_MILLIS;
    }

    public Summary summary() {
        int opponent = opponent();
        Result result = decided == null ? Result.UNKNOWN : decided;
        return fought()
                ? new Summary(you, opponent, firstHitAt, Math.max(firstHitAt, lastCombatAt), result)
                : new Summary(you, opponent, armedAt, armedAt, result);
    }
}
