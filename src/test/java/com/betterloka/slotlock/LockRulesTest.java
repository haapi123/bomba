package com.betterloka.slotlock;

import com.betterloka.slotlock.LockRules.Action;
import com.betterloka.slotlock.LockRules.Click;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a locked slot and a locked item let through, and what they do not. */
class LockRulesTest {
    /** A click built up from "an ordinary slot of the player's own, with a chest open". */
    private static final class Of {
        boolean outside, held, slotItem, carrying, carried, same, bundle, swapHeld, swapItem, gathers, own;
        boolean mine = true;
        boolean room = true;

        boolean stops(Action action) {
            return LockRules.stops(action, new Click(outside, mine, held, slotItem, carrying, carried, same, bundle,
                    swapHeld, swapItem, gathers, own, room));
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

    @Test
    void aNumberKeyCannotEmptyALockedSlotFromElsewhere() {
        Of chest = new Of();
        chest.mine = false;
        chest.swapHeld = true;
        assertTrue(chest.stops(Action.SWAP));
        Of mine = new Of();
        mine.swapHeld = true;
        assertTrue(mine.stops(Action.SWAP));
    }

    @Test
    void aLockedItemStaysInTheInventory() {
        Of carried = new Of();
        carried.carrying = true;
        carried.carried = true;
        assertFalse(carried.stops(Action.PICKUP), "it can be put down in the player's own slots");
        assertFalse(carried.stops(Action.QUICK_CRAFT));
        carried.mine = false;
        assertTrue(carried.stops(Action.PICKUP), "not in a chest's");
        assertTrue(carried.stops(Action.QUICK_CRAFT), "nor by dragging over one");
        carried.outside = true;
        assertTrue(carried.stops(Action.PICKUP), "nor beside the window");

        Of there = new Of();
        there.slotItem = true;
        assertFalse(there.stops(Action.PICKUP), "it can be picked up to be moved");
        assertTrue(there.stops(Action.QUICK_MOVE), "a shift-click would send it to the chest");
        assertTrue(there.stops(Action.THROW));
        there.own = true;
        assertFalse(there.stops(Action.QUICK_MOVE), "in the player's own window it only changes rows");

        Of swap = new Of();
        swap.swapItem = true;
        assertFalse(swap.stops(Action.SWAP), "between the player's own slots");
        swap.mine = false;
        assertTrue(swap.stops(Action.SWAP), "into a chest");
    }

    /** With nowhere to go back to, an item still held when the window closes is thrown on the ground. */
    @Test
    void aLockedItemIsNotTakenOffWithAFullInventory() {
        Of armour = new Of();
        armour.slotItem = true;
        armour.room = false;
        assertTrue(armour.stops(Action.PICKUP));
    }

    @Test
    void takingFromAChestIsNeverStopped() {
        Of chest = new Of();
        chest.mine = false;
        chest.slotItem = true;
        for (Action action : new Action[] {Action.PICKUP, Action.QUICK_MOVE, Action.SWAP, Action.THROW}) {
            assertFalse(chest.stops(action), action.name());
        }
    }
}
