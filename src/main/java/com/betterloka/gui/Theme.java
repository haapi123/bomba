package com.betterloka.gui;

import java.util.Locale;

/**
 * The mod's colours, as the player has set them: a background, an accent and a text colour, and how
 * see-through the windows are.
 *
 * <p>BetterLoka is drawn in one family of navies — window, cards, edges, buttons, each a step lighter
 * than the last — with gold for what is chosen. Rather than ask for thirty colours, a theme asks for
 * the three those families grow out of and moves every shade along with them: {@link #navy},
 * {@link #gold} and {@link #ink} take the shade as it is in the original palette and give it back
 * where the player's palette puts it. With the original palette all three change nothing, so the
 * default look is exactly what it always was.
 *
 * <p>Colours that say something — green for a win, a K/D's band, a rank — are not part of a theme.
 */
public final class Theme {
    /** The original palette's three colours, which every shade in the code is written against. */
    public static final int NAVY = 0x0D131F;
    public static final int GOLD = 0xF2BE4E;
    public static final int INK = 0xF0F3F8;

    /** The lightest a background may be: past this, light text stops being readable on it. */
    public static final float MAX_BACKGROUND_VALUE = 0.32f;
    /** The darkest the accent and the text may be, for the same reason from the other side. */
    public static final float MIN_ACCENT_VALUE = 0.45f;
    public static final float MIN_TEXT_VALUE = 0.62f;
    public static final int MIN_OPACITY = 55;
    public static final int MAX_OPACITY = 100;
    /** What the original window's own alpha comes to. */
    public static final int DEFAULT_OPACITY = 95;

    /** What a player picks: three RGB colours, and the windows' opacity in percent. */
    public record Palette(int background, int accent, int text, int opacity) {
        /** The same palette with anything unreadable brought back to what can be read. */
        public Palette readable() {
            return new Palette(limit(background, 0f, MAX_BACKGROUND_VALUE), limit(accent, MIN_ACCENT_VALUE, 1f),
                    limit(text, MIN_TEXT_VALUE, 1f), Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, opacity)));
        }
    }

    /** The palettes offered ready-made. */
    public enum Preset {
        NAVY(Theme.NAVY, Theme.GOLD, Theme.INK),
        OBSIDIAN(0x101014, 0xB48CFF, 0xF2F0F8),
        CRIMSON(0x1C0C10, 0xFF6B6B, 0xF8F0F0),
        EMERALD(0x0A1A14, 0x5FE39A, 0xEFF8F3),
        OCEAN(0x07202B, 0x4FD8F7, 0xEDF7FA),
        AMETHYST(0x1A1030, 0xF08CFF, 0xF5F0FA),
        EMBER(0x1E130A, 0xFF9A3D, 0xFAF4EC),
        SAKURA(0x24121C, 0xFF9CC7, 0xFCF1F6),
        GRAPHITE(0x17181A, 0xE4E6EA, 0xF4F4F5);

        private final Palette palette;

        Preset(int background, int accent, int text) {
            this.palette = new Palette(background, accent, text, DEFAULT_OPACITY);
        }

        public Palette palette() {
            return palette;
        }

        public String nameKey() {
            return "betterloka.theme.preset." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** One family's shift from its original colour to the player's. */
    private record Shift(float hue, float saturation, float value, float fromHue, float fromSaturation,
                         float fromValue, boolean none) {
        static Shift of(int from, int to) {
            float[] a = hsv(from);
            float[] b = hsv(to);
            return new Shift(b[0], b[1], b[2], a[0], a[1], a[2], from == to);
        }
    }

    private static final Shift UNCHANGED = new Shift(0, 0, 0, 0, 0, 0, true);

    private static Palette palette = Preset.NAVY.palette();
    private static Shift navy = UNCHANGED;
    private static Shift gold = UNCHANGED;

    private Theme() {
    }

    public static Palette palette() {
        return palette;
    }

    /** Puts a palette on, everywhere at once. */
    public static void set(Palette chosen) {
        palette = chosen.readable();
        navy = Shift.of(NAVY, palette.background());
        gold = Shift.of(GOLD, palette.accent());
        HelperUi.retheme();
        GuiTheme.retheme();
        MapStyle.retheme();
    }

    /**
     * A shade of the original navy, in the player's background colour: turned to its hue, as saturated
     * as it is, and as many steps lighter than the window as it was.
     */
    public static int navy(int argb) {
        if (navy.none()) {
            return argb;
        }
        float[] c = hsv(argb);
        // Hues near navy keep their small lean; the near-greys carry no hue worth keeping.
        float lean = c[1] < 0.3f ? 0 : wrap(c[0] - navy.fromHue());
        float saturation = clamp(c[1] * navy.saturation() / navy.fromSaturation());
        // Steps are widened a little on a lighter ground, where the same step is harder to see.
        float step = c[2] - navy.fromValue();
        float value = clamp(navy.value() + step * (1 + navy.value() * 0.5f));
        return (argb & 0xFF000000) | rgb(navy.hue() + lean, saturation, value);
    }

    /** A shade of the original gold, in the player's accent. */
    public static int gold(int argb) {
        if (gold.none()) {
            return argb;
        }
        float[] c = hsv(argb);
        return (argb & 0xFF000000) | rgb(gold.hue() + wrap(c[0] - gold.fromHue()),
                clamp(c[1] * gold.saturation() / gold.fromSaturation()), clamp(c[2] * gold.value() / gold.fromValue()));
    }

    /** One of the text greys, in the player's text colour: as much dimmer than it as it was. */
    public static int ink(int argb) {
        if (palette.text() == INK) {
            return argb;
        }
        int out = argb & 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int was = (argb >>> shift) & 0xFF;
            int white = (INK >>> shift) & 0xFF;
            int now = (palette.text() >>> shift) & 0xFF;
            out |= Math.min(255, Math.round(was * now / (float) white)) << shift;
        }
        return out;
    }

    /** The window's own fill: the background, as see-through as the player wants it. */
    static int window() {
        int alpha = palette.opacity() == DEFAULT_OPACITY ? 0xF2 : Math.round(palette.opacity() * 2.55f);
        return alpha << 24 | (navy(0xFF000000 | NAVY) & 0xFFFFFF);
    }

    // --- colour arithmetic ---

    private static int limit(int rgb, float min, float max) {
        float[] c = hsv(rgb);
        return c[2] < min || c[2] > max ? rgb(c[0], c[1], Math.max(min, Math.min(max, c[2]))) : rgb & 0xFFFFFF;
    }

    /** Hue in degrees 0–360, saturation and value 0–1. */
    public static float[] hsv(int rgb) {
        float r = (rgb >> 16 & 0xFF) / 255f;
        float g = (rgb >> 8 & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float d = max - Math.min(r, Math.min(g, b));
        float h = d == 0 ? 0 : max == r ? 60 * ((g - b) / d) : max == g ? 60 * ((b - r) / d + 2) : 60 * ((r - g) / d + 4);
        return new float[] {h < 0 ? h + 360 : h, max == 0 ? 0 : d / max, max};
    }

    /** An RGB colour, without alpha, from hue in degrees and saturation and value 0–1. */
    public static int rgb(float hue, float saturation, float value) {
        float h = ((hue % 360) + 360) % 360 / 60f;
        float c = value * saturation;
        float x = c * (1 - Math.abs(h % 2 - 1));
        float m = value - c;
        float r = h < 1 || h >= 5 ? c : h < 2 || h >= 4 ? x : 0;
        float g = h < 1 ? x : h < 3 ? c : h < 4 ? x : 0;
        float b = h < 2 ? 0 : h < 3 ? x : h < 5 ? c : x;
        return Math.round((r + m) * 255) << 16 | Math.round((g + m) * 255) << 8 | Math.round((b + m) * 255);
    }

    private static float wrap(float degrees) {
        return degrees > 180 ? degrees - 360 : degrees < -180 ? degrees + 360 : degrees;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** {@code #RRGGBB} for a colour. */
    public static String hex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    /** The colour a player typed, with or without the {@code #}; -1 if it is not one. */
    public static int parse(String text) {
        String digits = text == null ? "" : text.strip().replaceFirst("^#", "");
        return digits.matches("[0-9A-Fa-f]{6}") ? Integer.parseInt(digits, 16) : -1;
    }
}
