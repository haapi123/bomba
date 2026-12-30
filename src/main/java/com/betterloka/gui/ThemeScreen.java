package com.betterloka.gui;

import com.betterloka.BetterLokaClient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * The mod's colours: ready-made palettes on the left, and on the right a picker for the background,
 * the accent and the text. Everything is put on as it is picked, this screen included, so the screen
 * is its own preview.
 */
public class ThemeScreen extends Screen implements LokaStyled {
    private static final int GAP = 6;
    private static final int CONTROL = 16;
    private static final int HUE_H = 10;

    /** The three colours a palette is made of. */
    private enum Part {
        BACKGROUND, ACCENT, TEXT;

        int of(Theme.Palette palette) {
            return switch (this) {
                case BACKGROUND -> palette.background();
                case ACCENT -> palette.accent();
                case TEXT -> palette.text();
            };
        }

        Theme.Palette with(Theme.Palette palette, int rgb) {
            return switch (this) {
                case BACKGROUND -> new Theme.Palette(rgb, palette.accent(), palette.text(), palette.opacity());
                case ACCENT -> new Theme.Palette(palette.background(), rgb, palette.text(), palette.opacity());
                case TEXT -> new Theme.Palette(palette.background(), palette.accent(), rgb, palette.opacity());
            };
        }

        /** The darkest and lightest it may be and still be read. */
        float min() {
            return this == ACCENT ? Theme.MIN_ACCENT_VALUE : this == TEXT ? Theme.MIN_TEXT_VALUE : 0f;
        }

        float max() {
            return this == BACKGROUND ? Theme.MAX_BACKGROUND_VALUE : 1f;
        }

        String key() {
            return "betterloka.theme." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private enum Drag {
        SQUARE, HUE, OPACITY
    }

    private record Hit(int x, int y, int w, int h, Runnable action) {
    }

    private final Screen parent;
    private final LokaWindow window;
    private final List<Hit> hits = new ArrayList<>();
    private Part part = Part.ACCENT;
    /** What the picker is on. Kept apart from the colour, which forgets its hue when it is grey. */
    private float hue;
    private float saturation;
    private float value;
    private Drag drag;
    private EditBox hex;
    private boolean typing;
    private boolean dirty;
    private int mouseX;
    private int mouseY;

    // Where the picker's parts are.
    private int leftW;
    private int rightX;
    private int rightW;
    private int[] square = new int[4];
    private int[] hueBar = new int[4];
    private int[] opacityBar = new int[4];

    public ThemeScreen(Screen parent) {
        super(Component.translatable("betterloka.theme.title"));
        this.parent = parent;
        this.window = new LokaWindow(this.title, Component.translatable("betterloka.theme.subtitle"), this::onClose)
                .content(440, 226);
    }

    @Override
    protected void init() {
        window.layout(this.width, this.height);
        leftW = (window.innerWidth() - 10) / 2;
        rightX = window.left() + leftW + 10;
        rightW = window.right() - rightX;
        int bottom = window.bottom();
        int top = window.top() + 12;

        int hexY = bottom - CONTROL;
        hueBar = new int[] {rightX, hexY - GAP - HUE_H, rightW, HUE_H};
        int squareY = top + CONTROL + GAP;
        square = new int[] {rightX, squareY, rightW, hueBar[1] - GAP - squareY};
        opacityBar = new int[] {window.left(), bottom - CONTROL - GAP - 10, leftW, 8};

        hex = new EditBox(this.font, rightX + 24, hexY, 62, CONTROL, Component.translatable("betterloka.theme.hex"));
        hex.setMaxLength(7);
        hex.setResponder(text -> {
            int rgb = typing ? -1 : Theme.parse(text);
            if (rgb >= 0) {
                typed(rgb);
            }
        });
        addRenderableWidget(hex);
        pickUp();
    }

    /** Sets the picker to the colour of the chosen part. */
    private void pickUp() {
        float[] c = Theme.hsv(part.of(Theme.palette()));
        hue = c[0];
        saturation = c[1];
        value = c[2];
        showHex();
    }

    private void showHex() {
        typing = true;
        hex.setValue(Theme.hex(part.of(Theme.palette())));
        typing = false;
    }

    private void typed(int rgb) {
        put(part.with(Theme.palette(), rgb));
        float[] c = Theme.hsv(part.of(Theme.palette()));
        hue = c[0];
        saturation = c[1];
        value = c[2];
    }

    private void put(Theme.Palette palette) {
        BetterLokaClient.config().previewTheme(palette);
        dirty = true;
    }

    private void save() {
        if (dirty) {
            dirty = false;
            BetterLokaClient.config().setTheme(Theme.palette());
        }
    }

    // --- frame ---

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractBackground(context, mouseX, mouseY, delta);
        window.draw(context, this.font, mouseX, mouseY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        hits.clear();
        drawPresets(context);
        drawPicker(context);
        for (Hit hit : hits) {
            if (over(hit.x(), hit.y(), hit.w(), hit.h())) {
                context.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
    }

    private void drawPresets(GuiGraphicsExtractor context) {
        int x = window.left();
        int y = window.top();
        context.text(this.font, Component.translatable("betterloka.theme.presets").withStyle(ChatFormatting.BOLD), x, y, HelperUi.TEXT);
        y += 12;
        Theme.Preset[] presets = Theme.Preset.values();
        int rows = (presets.length + 2) / 3;
        int room = opacityBar[1] - 14 - y;
        int cellW = (leftW - 2 * 4) / 3;
        int cellH = Math.min(46, (room - (rows - 1) * 4) / rows);
        for (int i = 0; i < presets.length; i++) {
            Theme.Preset preset = presets[i];
            int cx = x + i % 3 * (cellW + 4);
            int cy = y + i / 3 * (cellH + 4);
            Theme.Palette p = preset.palette();
            Theme.Palette on = Theme.palette();
            boolean chosen = p.background() == on.background() && p.accent() == on.accent() && p.text() == on.text();
            boolean hover = over(cx, cy, cellW, cellH);
            int fill = 0xFF000000 | p.background();
            HelperUi.framed(context, cx, cy, cellW, cellH, 4, fill,
                    chosen ? 0xFF000000 | p.accent() : hover ? HelperUi.mix(fill, 0xFF000000 | p.accent(), 0.6f)
                            : HelperUi.mix(fill, 0xFFFFFFFF, 0.16f));
            // A window of its own in miniature: a header, a chosen button, a line of text.
            int nameY = cy + cellH - 11;
            if (cellH >= 26) {
                context.fill(cx + 1, cy + 3, cx + cellW - 1, cy + 9, HelperUi.mix(fill, 0xFFFFFFFF, 0.07f));
                context.fill(cx + 5, cy + 5, cx + 5 + cellW / 3, cy + 7, 0xFF000000 | p.text());
                if (nameY - cy > 18) {
                    HelperUi.round(context, cx + 5, cy + 12, cellW / 3, Math.min(6, nameY - cy - 14), 2, 0xFF000000 | p.accent());
                    HelperUi.round(context, cx + 9 + cellW / 3, cy + 12, cellW / 3, Math.min(6, nameY - cy - 14), 2,
                            HelperUi.mix(fill, 0xFFFFFFFF, 0.14f));
                }
            }
            context.centeredText(this.font, this.font.plainSubstrByWidth(
                    Component.translatable(preset.nameKey()).getString(), cellW - 4), cx + cellW / 2, nameY, 0xFF000000 | p.text());
            hits.add(new Hit(cx, cy, cellW, cellH, () -> {
                put(new Theme.Palette(p.background(), p.accent(), p.text(), Theme.palette().opacity()));
                save();
                pickUp();
            }));
        }

        // How see-through the windows are.
        int[] bar = opacityBar;
        context.text(this.font, Component.translatable("betterloka.theme.opacity"), bar[0], bar[1] - 10, HelperUi.MUTED);
        String percent = Theme.palette().opacity() + "%";
        context.text(this.font, percent, bar[0] + bar[2] - this.font.width(percent), bar[1] - 10, HelperUi.TEXT);
        float at = (Theme.palette().opacity() - Theme.MIN_OPACITY) / (float) (Theme.MAX_OPACITY - Theme.MIN_OPACITY);
        HelperUi.round(context, bar[0], bar[1] + 2, bar[2], 4, 2, HelperUi.CARD_EDGE);
        HelperUi.round(context, bar[0], bar[1] + 2, Math.max(4, Math.round(bar[2] * at)), 4, 2, HelperUi.GOLD);
        knob(context, bar[0] + Math.round((bar[2] - 1) * at), bar[1] + 4, HelperUi.GOLD);

        Component reset = Component.translatable("betterloka.theme.reset");
        int by = window.bottom() - CONTROL;
        button(context, x, by, Math.min(leftW, this.font.width(reset) + 16), reset, () -> {
            put(Theme.Preset.NAVY.palette());
            save();
            pickUp();
        });
    }

    private void drawPicker(GuiGraphicsExtractor context) {
        int y = window.top();
        context.text(this.font, Component.translatable("betterloka.theme.own").withStyle(ChatFormatting.BOLD), rightX, y, HelperUi.TEXT);
        y += 12;
        // Each as wide as its word asks for, sharing what is left over.
        int words = 0;
        for (Part p : Part.values()) {
            words += this.font.width(Component.translatable(p.key()));
        }
        int spare = Math.max(0, rightW - 2 * 4 - words) / 3;
        int next = rightX;
        for (Part p : Part.values()) {
            int tx = next;
            int tabW = p == Part.TEXT ? window.right() - tx : this.font.width(Component.translatable(p.key())) + spare;
            next += tabW + 4;
            boolean chosen = p == part;
            boolean hover = over(tx, y, tabW, CONTROL);
            HelperUi.framed(context, tx, y, tabW, CONTROL, 3, chosen || hover ? HelperUi.CARD_HOVER : HelperUi.CARD,
                    chosen ? HelperUi.GOLD : HelperUi.CARD_EDGE);
            HelperUi.framed(context, tx + 4, y + 4, 8, 8, 2, 0xFF000000 | p.of(Theme.palette()), 0x80FFFFFF);
            context.text(this.font, this.font.plainSubstrByWidth(Component.translatable(p.key()).getString(), tabW - 18),
                    tx + 15, y + 4, chosen ? HelperUi.TEXT : HelperUi.MUTED);
            hits.add(new Hit(tx, y, tabW, CONTROL, () -> {
                part = p;
                pickUp();
            }));
        }

        // Saturation across, brightness up: only as dark or light as the part may be.
        int[] s = square;
        context.fill(s[0] - 1, s[1] - 1, s[0] + s[2] + 1, s[1] + s[3] + 1, HelperUi.CARD_EDGE);
        for (int i = 0; i < s[2]; i += 2) {
            float sat = i / (float) (s[2] - 1);
            context.fillGradient(s[0] + i, s[1], Math.min(s[0] + s[2], s[0] + i + 2), s[1] + s[3],
                    0xFF000000 | Theme.rgb(hue, sat, part.max()), 0xFF000000 | Theme.rgb(hue, sat, part.min()));
        }
        int px = s[0] + Math.round(saturation * (s[2] - 1));
        int py = s[1] + Math.round((part.max() - value) / (part.max() - part.min()) * (s[3] - 1));
        knob(context, px, Math.max(s[1], Math.min(s[1] + s[3] - 1, py)), 0xFF000000 | part.of(Theme.palette()));

        int[] h = hueBar;
        context.fill(h[0] - 1, h[1] - 1, h[0] + h[2] + 1, h[1] + h[3] + 1, HelperUi.CARD_EDGE);
        for (int i = 0; i < h[2]; i++) {
            context.fill(h[0] + i, h[1], h[0] + i + 1, h[1] + h[3], 0xFF000000 | Theme.rgb(i * 360f / h[2], 0.85f, 1f));
        }
        knob(context, h[0] + Math.round(hue / 360f * (h[2] - 1)), h[1] + h[3] / 2, 0xFF000000 | Theme.rgb(hue, 0.85f, 1f));

        // The colour itself, beside its code.
        int hexY = window.bottom() - CONTROL;
        HelperUi.framed(context, rightX, hexY, 20, CONTROL, 3, 0xFF000000 | part.of(Theme.palette()), 0x80FFFFFF);
        Component done = Component.translatable("gui.done");
        int doneW = Math.max(50, this.font.width(done) + 16);
        button(context, window.right() - doneW, hexY, doneW, done, this::onClose);
    }

    private void button(GuiGraphicsExtractor context, int x, int y, int w, Component label, Runnable action) {
        boolean hover = over(x, y, w, CONTROL);
        HelperUi.framed(context, x, y, w, CONTROL, 3, hover ? HelperUi.CARD_HOVER : HelperUi.CARD,
                hover ? HelperUi.GOLD : HelperUi.CARD_EDGE_HOVER);
        context.centeredText(this.font, this.font.plainSubstrByWidth(label.getString(), w - 6), x + w / 2, y + 4, HelperUi.TEXT);
        hits.add(new Hit(x, y, w, CONTROL, action));
    }

    private static void knob(GuiGraphicsExtractor context, int x, int y, int color) {
        HelperUi.round(context, x - 5, y - 5, 10, 10, 5, 0xFF000000);
        HelperUi.round(context, x - 4, y - 4, 8, 8, 4, 0xFFFFFFFF);
        HelperUi.round(context, x - 3, y - 3, 6, 6, 3, color);
    }

    // --- input ---

    private boolean over(int x, int y, int w, int h) {
        return inside(new int[] {x, y, w, h}, mouseX, mouseY, 0);
    }

    private static boolean inside(int[] box, double mx, double my, int slack) {
        return mx >= box[0] - slack && mx < box[0] + box[2] + slack && my >= box[1] - slack && my < box[1] + box[3] + slack;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (window.mouseClicked(click.x(), click.y())) {
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            for (Hit hit : hits) {
                if (inside(new int[] {hit.x(), hit.y(), hit.w(), hit.h()}, click.x(), click.y(), 0)) {
                    this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    hit.action().run();
                    return true;
                }
            }
            drag = inside(square, click.x(), click.y(), 2) ? Drag.SQUARE
                    : inside(hueBar, click.x(), click.y(), 2) ? Drag.HUE
                    : inside(opacityBar, click.x(), click.y(), 4) ? Drag.OPACITY : null;
            if (drag != null) {
                setFocused(null);
                drag(click.x(), click.y());
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    private void drag(double x, double y) {
        switch (drag) {
            case SQUARE -> {
                saturation = fraction(x - square[0], square[2]);
                value = part.max() - fraction(y - square[1], square[3]) * (part.max() - part.min());
            }
            case HUE -> {
                hue = Math.min(359.9f, 360f * fraction(x - hueBar[0], hueBar[2]));
                // On a grey the hue shows nothing; give it some colour to show.
                if (saturation < 0.05f) {
                    saturation = 0.5f;
                }
            }
            case OPACITY -> {
                Theme.Palette p = Theme.palette();
                int opacity = Theme.MIN_OPACITY + Math.round(fraction(x - opacityBar[0], opacityBar[2])
                        * (Theme.MAX_OPACITY - Theme.MIN_OPACITY));
                put(new Theme.Palette(p.background(), p.accent(), p.text(), opacity));
                return;
            }
        }
        put(part.with(Theme.palette(), Theme.rgb(hue, saturation, value)));
        showHex();
    }

    private static float fraction(double at, int length) {
        return (float) Math.max(0, Math.min(1, at / Math.max(1, length - 1)));
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dragX, double dragY) {
        if (drag != null) {
            drag(click.x(), click.y());
            return true;
        }
        return super.mouseDragged(click, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (drag != null) {
            drag = null;
            save();
        }
        return super.mouseReleased(click);
    }

    @Override
    public void onClose() {
        save();
        this.minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        save();
        super.removed();
    }
}
