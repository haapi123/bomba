package com.betterloka.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The player's own arrow on Loka's map, pointing the way they look. Only ever the player: nobody
 * else's place is known to the mod, and Loka does not allow showing it.
 */
public final class PlayerMarker {
    private static final int EDGE = 0xFF10151F;
    private static final int FILL = 0xFFFFFFFF;
    /** How far each row of the arrow reaches from its middle, tip first; the last rows cut the notch. */
    private static final int[] REACH = {0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4, 5};
    private static final int[] NOTCH = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4};

    private PlayerMarker() {
    }

    /** The turn, clockwise in degrees, from an arrow pointing up to one pointing where a yaw looks: 180 is north. */
    static float turn(float yaw) {
        return ((yaw + 180) % 360 + 360) % 360;
    }

    /**
     * @param x    its middle; a fraction of a pixel is kept, so it glides with the map
     * @param yaw  the player's, as the game has it
     * @param size 1 for an arrow fourteen pixels long
     */
    public static void draw(GuiGraphicsExtractor context, float x, float y, float yaw, float size, int accent) {
        var pose = context.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.rotate((float) Math.toRadians(turn(yaw)));
        pose.scale(size, size);
        // The dark edge first: the same arrow a pixel out on every side.
        for (int[] by : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
            arrow(context, by[0], by[1], EDGE, EDGE);
        }
        arrow(context, 0, 0, FILL, accent);
        pose.popMatrix();
    }

    private static void arrow(GuiGraphicsExtractor context, int dx, int dy, int left, int right) {
        for (int row = 0; row < REACH.length; row++) {
            int y = row - 8 + dy;
            context.fill(dx - REACH[row], y, dx - NOTCH[row], y + 1, left);
            context.fill(dx + NOTCH[row], y, dx + Math.max(1, REACH[row]), y + 1, right);
        }
    }

    /** A ring that spreads and fades once a second and a half, so the eye finds the arrow. */
    public static void ping(GuiGraphicsExtractor context, float x, float y, int color) {
        double t = System.currentTimeMillis() % 1500 / 1500.0;
        int r = 6 + (int) Math.round(t * 12);
        int shade = HelperUi.alpha(color, (int) Math.round(170 * (1 - t)));
        int steps = 40;
        for (int i = 0; i < steps; i++) {
            double angle = i * 2 * Math.PI / steps;
            int px = Math.round(x + (float) (Math.cos(angle) * r));
            int py = Math.round(y + (float) (Math.sin(angle) * r));
            context.fill(px, py, px + 1, py + 1, shade);
        }
    }
}
