package com.betterloka.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A small cup, drawn pixel by pixel so it takes whatever colour it is given. Sixteen pixels square. */
final class Trophy {
    private static final String[] CUP = {
            "                ",
            "   LLMMMMMMDD   ",
            "   LLMMMMMMDD   ",
            " MMLLMMMMMMDDDD ",
            " M LLMMMMMMDD D ",
            " M LLMMMMMMDD D ",
            " MMLLMMMMMMDDDD ",
            "   LLMMMMMMDD   ",
            "    LMMMMMD     ",
            "     LMMMD      ",
            "       MD       ",
            "       MD       ",
            "      LMMD      ",
            "    LLMMMMDD    ",
            "    LLMMMMDD    ",
            "                "};

    private Trophy() {
    }

    static void draw(GuiGraphicsExtractor context, int x, int y, int color) {
        int light = HelperUi.lighten(color, 0.45f);
        int dark = HelperUi.mix(color, 0xFF000000, 0.32f);
        for (int row = 0; row < CUP.length; row++) {
            String line = CUP[row];
            int from = 0;
            while (from < line.length()) {
                char c = line.charAt(from);
                int to = from + 1;
                while (to < line.length() && line.charAt(to) == c) {
                    to++;
                }
                if (c != ' ') {
                    context.fill(x + from, y + row, x + to, y + row + 1, c == 'L' ? light : c == 'D' ? dark : color);
                }
                from = to;
            }
        }
    }
}
