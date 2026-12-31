package com.betterloka.slotlock;

/**
 * Which inventory clicks a lock stops, in plain Java so it is tested outside the game.
 *
 * <p>There is one kind of lock, on a slot, however it was put there: things can be put in, and more of
 * the same added, but nothing comes out — not thrown, not into a chest, not even into another slot.
 */
public final class LockRules {
    /** What a click does, as the game names them. */
    public enum Action {
        PICKUP, QUICK_MOVE, SWAP, CLONE, THROW, QUICK_CRAFT, PICKUP_ALL
    }

    /**
     * One click, as the rules see it. A slot is <i>held</i> when it is locked and has something in it.
     *
     * @param held        the slot clicked is held
     * @param carrying    the pointer is holding something
     * @param sameItem    ... of the same kind as what is in the slot
     * @param bundle      either of the two is a bundle, which would swallow the other
     * @param swapHeld    a number key (or the offhand key) was pressed and that slot is held
     * @param gathersHeld a double click would gather from a held slot
     */
    public record Click(boolean held, boolean carrying, boolean sameItem, boolean bundle, boolean swapHeld,
                        boolean gathersHeld) {
    }

    private LockRules() {
    }

    /** Whether a lock stops this click. */
    public static boolean stops(Action action, Click c) {
        return switch (action) {
            // More of the same can be added; anything else would take out what is there.
            case PICKUP -> c.held() && (!c.carrying() || !c.sameItem() || c.bundle());
            case QUICK_MOVE, THROW -> c.held();
            case SWAP -> c.held() || c.swapHeld();
            case PICKUP_ALL -> c.gathersHeld();
            case CLONE, QUICK_CRAFT -> false;
        };
    }

    /** Whether the offhand key, pressed in the world, would empty a held slot: the hand's or its own. */
    public static boolean stopsHandSwap(boolean handHeld, boolean offhandHeld) {
        return handHeld || offhandHeld;
    }
}
