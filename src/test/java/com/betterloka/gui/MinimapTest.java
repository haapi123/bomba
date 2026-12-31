package com.betterloka.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Where things go on the minimap, and which way the player's arrow points. */
class MinimapTest {
    private static int[] pinned(double dx, double dy) {
        return MinimapHud.pinned(dx, dy, 5, 5, 100, 4, new int[3]);
    }

    @Test
    void whatIsInViewStaysWhereItIs() {
        assertArrayEquals(new int[]{55, 55, 0}, pinned(0, 0));
        assertArrayEquals(new int[]{75, 15, 0}, pinned(20, -40));
    }

    @Test
    void whatIsPastTheEdgeWaitsOnItInItsOwnDirection() {
        assertArrayEquals(new int[]{101, 55, 1}, pinned(5000, 0));
        assertArrayEquals(new int[]{32, 101, 1}, pinned(-2300, 4600));
    }

    /** Yaw is 0 looking south and grows clockwise; the arrow is drawn pointing up, which is north. */
    @Test
    void theArrowPointsTheWayThePlayerLooks() {
        assertEquals(180, PlayerMarker.turn(0));
        assertEquals(270, PlayerMarker.turn(90));
        assertEquals(0, PlayerMarker.turn(180));
        assertEquals(0, PlayerMarker.turn(-180));
        assertEquals(90, PlayerMarker.turn(-90 + 720));
    }
}
