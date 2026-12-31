package com.betterloka.slotlock;

import com.betterloka.slotlock.LockRules.Action;
import com.betterloka.slotlock.LockRules.Click;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a locked slot lets through, and what it does not. */
class LockRulesTest {
    /** A click built up from "an unlocked slot, with nothing on the pointer". */
    private static final class Of {
        boolean held, carrying, same, bundle, swapHeld, gathers;

        boolean stops(Action action) {
            return LockRules.stops(action, new Click(held, carrying, same, bundle, swapHeld, gathers));
        }
    }

    @Test
    void anUnlockedSlotIsLeftAlone() {
        for (Action action : Action.values()) {
            assertFalse(new Of().stops(action), action.name());
        }
    }

    @Test
    void nothingComesOutOfALockedSlot() {
        for (Action action : new Action[] {Action.PICKUP, Action.QUICK_MOVE, Action.SWAP, Action.THROW}) {
            Of click = new Of();
            click.held = true;
            assertTrue(click.stops(action), action.name());
        }
        Of exchange = new Of();
        exchange.held = true;
        exchange.carrying = true;
        assertTrue(exchange.stops(Action.PICKUP), "putting something else in would take out what is there");
        Of doubleClick = new Of();
        doubleClick.gathers = true;
        assertTrue(doubleClick.stops(Action.PICKUP_ALL));
    }

    @Test
    void thingsCanBePutIntoALockedSlot() {
        // An empty locked slot is not "held", so a click or a number key puts something in.
        Of empty = new Of();
        empty.carrying = true;
        assertFalse(empty.stops(Action.PICKUP));
        assertFalse(empty.stops(Action.QUICK_CRAFT));
        assertFalse(empty.stops(Action.SWAP));
        Of more = new Of();
        more.held = true;
        more.carrying = true;
        more.same = true;
        assertFalse(more.stops(Action.PICKUP), "more of the same adds to it");
        more.bundle = true;
        assertTrue(more.stops(Action.PICKUP), "a bundle would swallow it");
    }

    /** Over a chest's slot or another of the player's own, a number key would empty the locked one. */
    @Test
    void aNumberKeyCannotEmptyALockedSlotFromElsewhere() {
        Of elsewhere = new Of();
        elsewhere.swapHeld = true;
        assertTrue(elsewhere.stops(Action.SWAP));
    }

    @Test
    void theOffhandKeyEmptiesNeitherHand() {
        assertFalse(LockRules.stopsHandSwap(false, false));
        assertTrue(LockRules.stopsHandSwap(true, false));
        assertTrue(LockRules.stopsHandSwap(false, true));
    }
}
