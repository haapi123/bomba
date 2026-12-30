package com.betterloka.slotlock;

/**
 * Which inventory clicks a lock stops, in plain Java so it is tested outside the game.
 *
 * <p>Two kinds of lock. A <b>locked slot</b> holds what is in it: things can be put in, and more of the
 * same added, but nothing comes out. A <b>locked item</b> may move about the player's own inventory
 * but not leave it — not thrown, not into a chest, a shulker box, a crafting grid or a bundle.
 */
public final class LockRules {
    /** What a click does, as the game names them. */
    public enum Action {
        PICKUP, QUICK_MOVE, SWAP, CLONE, THROW, QUICK_CRAFT, PICKUP_ALL
    }

    /**
     * One click, as the rules see it.
     *
     * @param outside          beside the window, where what is held is thrown
     * @param mine             on a slot of the player's own inventory, not a chest's or a crafting grid's
     * @param held             the slot is locked and has something in it
     * @param slotItemLocked   what is in the slot is a locked item
     * @param carrying         the pointer is holding something
     * @param carriedLocked    ... that is a locked item
     * @param sameItem         ... of the same kind as what is in the slot
     * @param bundle           either of the two is a bundle, which would swallow the other
     * @param swapHeld         a number key was pressed and that slot is locked, with something in it
     * @param swapItemLocked   ... or has a locked item in it
     * @param gathersHeld      a double click would gather from a locked slot
     * @param ownWindow        the player's own inventory is open, not a chest or anything else
     * @param room             there is an empty slot for what is picked up, should the window close
     */
    public record Click(boolean outside, boolean mine, boolean held, boolean slotItemLocked, boolean carrying,
                        boolean carriedLocked, boolean sameItem, boolean bundle, boolean swapHeld,
                        boolean swapItemLocked, boolean gathersHeld, boolean ownWindow, boolean room) {
    }

    private LockRules() {
    }

    /** Whether a lock stops this click. */
    public static boolean stops(Action action, Click c) {
        return switch (action) {
            case PICKUP -> {
                if (c.outside()) {
                    yield c.carriedLocked();
                }
                if (!c.mine()) {
                    yield c.carriedLocked();
                }
                if (c.held()) {
                    // More of the same can be added; anything else would take it out.
                    yield !c.carrying() || !c.sameItem() || c.bundle();
                }
                if (c.bundle() && c.carrying() && (c.carriedLocked() || c.slotItemLocked())) {
                    yield true;
                }
                yield c.slotItemLocked() && !c.carrying() && !c.room();
            }
            // Shift-click: within the player's own inventory a locked item only changes rows.
            case QUICK_MOVE -> c.mine() && (c.held() || c.slotItemLocked() && !c.ownWindow());
            case SWAP -> c.mine() ? c.held() || c.swapHeld() : c.swapHeld() || c.swapItemLocked();
            case THROW -> c.outside() ? c.carriedLocked() : c.mine() && (c.held() || c.slotItemLocked());
            case QUICK_CRAFT -> !c.outside() && !c.mine() && c.carriedLocked();
            case PICKUP_ALL -> c.gathersHeld();
            case CLONE -> false;
        };
    }
}
