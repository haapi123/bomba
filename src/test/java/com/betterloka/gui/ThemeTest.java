package com.betterloka.gui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThemeTest {
    @AfterEach
    void reset() {
        Theme.set(Theme.Preset.NAVY.palette());
    }

    /** The default look is the one it always was, to the last shade. */
    @Test
    void theOriginalPaletteChangesNothing() {
        Theme.set(Theme.Preset.NAVY.palette());
        for (int shade : new int[] {0xF20D131F, 0xFF1C2638, 0xFF2C3A56, 0x40243049, 0xFFF2BE4E, 0xFFF0F3F8, 0xFF8C97AD}) {
            assertEquals(shade, Theme.navy(shade));
            assertEquals(shade, Theme.gold(shade));
            assertEquals(shade, Theme.ink(shade));
        }
    }

    @Test
    void theThreeColoursLandWhereThePlayerPutThem() {
        for (Theme.Preset preset : Theme.Preset.values()) {
            Theme.set(preset.palette());
            assertClose(preset.palette().background(), Theme.navy(0xFF000000 | Theme.NAVY));
            assertClose(preset.palette().accent(), Theme.gold(0xFF000000 | Theme.GOLD));
            assertClose(preset.palette().text(), Theme.ink(0xFF000000 | Theme.INK));
        }
    }

    /** A card stays lighter than the window and its edge lighter than the card, on any background. */
    @Test
    void theStepsBetweenShadesSurvive() {
        for (Theme.Preset preset : Theme.Preset.values()) {
            Theme.set(preset.palette());
            float window = Theme.hsv(Theme.navy(0xFF0D131F))[2];
            float card = Theme.hsv(Theme.navy(0xFF182234))[2];
            float edge = Theme.hsv(Theme.navy(0xFF2C3A56))[2];
            assertTrue(window < card && card < edge, preset.name());
        }
    }

    @Test
    void alphaIsKept() {
        Theme.set(Theme.Preset.CRIMSON.palette());
        assertEquals(0x55, Theme.navy(0x55243049) >>> 24);
        assertEquals(0x80, Theme.gold(0x80F2BE4E) >>> 24);
    }

    @Test
    void whatCouldNotBeReadIsBroughtBack() {
        Theme.Palette palette = new Theme.Palette(0xFFFFFF, 0x000000, 0x202020, 5).readable();
        assertTrue(Theme.hsv(palette.background())[2] <= Theme.MAX_BACKGROUND_VALUE + 0.01f);
        assertTrue(Theme.hsv(palette.accent())[2] >= Theme.MIN_ACCENT_VALUE - 0.01f);
        assertTrue(Theme.hsv(palette.text())[2] >= Theme.MIN_TEXT_VALUE - 0.01f);
        assertEquals(Theme.MIN_OPACITY, palette.opacity());
    }

    @Test
    void coloursGoToHsvAndBack() {
        for (int rgb : new int[] {0x000000, 0xFFFFFF, 0xF2BE4E, 0x0D131F, 0x12AB9F, 0xFF0000, 0x00FF00, 0x0000FF}) {
            float[] c = Theme.hsv(rgb);
            assertClose(rgb, Theme.rgb(c[0], c[1], c[2]));
        }
    }

    @Test
    void aTypedColourIsReadOrRefused() {
        assertEquals(0xF2BE4E, Theme.parse("#f2be4e"));
        assertEquals(0xF2BE4E, Theme.parse(" F2BE4E "));
        assertEquals(-1, Theme.parse("#F2BE4"));
        assertEquals(-1, Theme.parse("złoty"));
        assertEquals(-1, Theme.parse(null));
        assertEquals("#00000A", Theme.hex(0xFF00000A));
    }

    private static void assertClose(int expected, int actual) {
        for (int shift = 0; shift <= 16; shift += 8) {
            assertEquals((expected >> shift) & 0xFF, (actual >> shift) & 0xFF, 2, Theme.hex(expected) + " / " + Theme.hex(actual));
        }
    }
}
