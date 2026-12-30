package com.betterloka.gui;

import com.betterloka.BetterLokaClient;
import com.betterloka.stats.BattleIndex;
import com.betterloka.stats.Leaderboards;
import com.betterloka.stats.Leaderboards.Board;
import com.betterloka.stats.Leaderboards.Kind;
import com.betterloka.stats.Leaderboards.Row;
import com.betterloka.stats.Leaderboards.State;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.net.URI;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The Leaderboard: Loka's top twenty at one thing at a time, the first three standing on a podium in
 * their skins and the rest listed beside it. {@link Leaderboards} has the numbers; a board still being
 * read is shown as far as it has got.
 */
public class LeaderboardScreen extends Screen implements LokaStyled {
    private static final int TAB_H = 20;
    private static final int GAP = 6;
    private static final int ROW_H = 17;
    private static final int CONTROL = 16;
    /** How often the boards are looked at again; they sort thousands of players. */
    private static final long LOOK_MILLIS = 400;
    private static final float SPIN_DEGREES_PER_SECOND = 24f;

    private static final int[] METAL = {0xFFFFCF4A, 0xFFC7D2E2, 0xFFD98B4E};
    private static final String ARENA_PAGE = "https://lokamc.com/leaderboards/arena";

    private static final Map<Kind, ItemStack> ICONS = Map.of(
            Kind.RANKED, new ItemStack(Items.SPLASH_POTION),
            Kind.KILLS, new ItemStack(Items.NETHERITE_SWORD),
            Kind.CHARGES, new ItemStack(Items.WIND_CHARGE),
            Kind.ELO, new ItemStack(Items.NETHER_STAR),
            Kind.RIVI, new ItemStack(Items.TRIDENT));

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static Kind lastKind = Kind.RANKED;
    private static boolean lastWholeCareer = true;

    private final Screen parent;
    private final LokaWindow window;
    private final ScrollPanel list = new ScrollPanel();
    private final List<Hit> hits = new ArrayList<>();
    private final Map<UUID, Supplier<PlayerSkin>> skins = new HashMap<>();
    private final Map<Kind, Float> tabGlow = new HashMap<>();
    private Kind kind = lastKind;
    private boolean wholeCareer = lastWholeCareer;
    private Board board;
    private long lookedAt;
    private Model.Simple wideModel;
    private Model.Simple slimModel;
    private float spin = 20f;
    /** 0 as a board opens, 1 once its podium has risen. */
    private float rise;
    private long lastFrame;
    private int mouseX;
    private int mouseY;

    public LeaderboardScreen(Screen parent) {
        super(Component.translatable("betterloka.leaderboard.title"));
        this.parent = parent;
        this.window = new LokaWindow(this.title, Component.translatable("betterloka.leaderboard.subtitle"), this::onClose)
                .content(600, 380);
    }

    private static Leaderboards boards() {
        return BetterLokaClient.leaderboards();
    }

    @Override
    protected void init() {
        window.layout(this.width, this.height);
        if (wideModel == null) {
            EntityModelSet models = this.minecraft.getEntityModels();
            wideModel = new Model.Simple(models.bakeLayer(ModelLayers.PLAYER), RenderTypes::entityTranslucent);
            slimModel = new Model.Simple(models.bakeLayer(ModelLayers.PLAYER_SLIM), RenderTypes::entityTranslucent);
        }
        lookedAt = 0;
    }

    private void look() {
        long now = System.currentTimeMillis();
        if (board == null || now - lookedAt >= LOOK_MILLIS) {
            lookedAt = now;
            boards().want(kind);
            board = boards().board(kind, wholeCareer);
        }
    }

    private void choose(Kind target) {
        if (kind != target) {
            kind = target;
            lastKind = target;
            board = null;
            rise = 0;
            list.reset();
        }
    }

    private void whole(boolean on) {
        if (wholeCareer != on) {
            wholeCareer = on;
            lastWholeCareer = on;
            board = null;
            rise = 0;
            list.reset();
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
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1_000_000_000f);
        lastFrame = now;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        spin = (spin + dt * SPIN_DEGREES_PER_SECOND) % 360f;
        hits.clear();
        look();

        drawTabs(context, dt);
        int top = window.top() + TAB_H + GAP;
        top = drawCaption(context, top);
        int bottom = window.bottom();
        List<Row> rows = board.rows();
        if (rows.isEmpty()) {
            drawEmpty(context, window.left(), top, window.innerWidth(), bottom - top);
        } else {
            rise += (1 - rise) * (1 - (float) Math.exp(-5 * dt));
            int podiumW = Math.max(150, Math.min(270, (int) (window.innerWidth() * 0.44f)));
            drawPodium(context, window.left(), top, podiumW, bottom - top, rows);
            drawRows(context, window.left() + podiumW + GAP, top, window.innerWidth() - podiumW - GAP, bottom - top, rows);
        }
        for (Hit hit : hits) {
            if (hit.contains(mouseX, mouseY)) {
                context.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
    }

    private void drawTabs(GuiGraphicsExtractor context, float dt) {
        Kind[] kinds = Kind.values();
        int w = (window.innerWidth() - (kinds.length - 1) * 4) / kinds.length;
        for (int i = 0; i < kinds.length; i++) {
            Kind k = kinds[i];
            int x = window.left() + i * (w + 4);
            int width = i == kinds.length - 1 ? window.right() - x : w;
            int y = window.top();
            boolean chosen = k == kind;
            boolean hover = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + TAB_H;
            float glow = tabGlow.getOrDefault(k, chosen ? 1f : 0f);
            glow += ((chosen ? 1f : hover ? 0.4f : 0f) - glow) * (1 - (float) Math.exp(-16 * dt));
            tabGlow.put(k, glow);
            HelperUi.framed(context, x, y, width, TAB_H, 4,
                    HelperUi.mix(HelperUi.CARD, HelperUi.mix(HelperUi.CARD, HelperUi.GOLD, 0.2f), glow),
                    HelperUi.mix(HelperUi.CARD_EDGE, HelperUi.GOLD, glow));
            Component label = Component.translatable(key(k, "tab"));
            int textW = this.font.width(label);
            boolean icon = textW + 24 <= width;
            if (textW <= width - 6) {
                int start = x + (width - textW - (icon ? 18 : 0)) / 2;
                if (icon) {
                    context.item(ICONS.get(k), start - 1, y + 2);
                }
                context.text(this.font, label, start + (icon ? 18 : 0), y + 6, HelperUi.mix(HelperUi.MUTED, HelperUi.TEXT, glow));
            } else {
                context.item(ICONS.get(k), x + (width - 16) / 2, y + 2);
                if (hover) {
                    context.setTooltipForNextFrame(this.font, label, mouseX, mouseY);
                }
            }
            hits.add(new Hit(x, y, width, TAB_H, () -> choose(k)));
        }
    }

    /** What the board counts and since when, with how far it has been read. @return where it ends */
    private int drawCaption(GuiGraphicsExtractor context, int y) {
        int x = window.left();
        int right = window.right();
        if (kind == Kind.RIVI) {
            // This month or every fight there is.
            for (boolean whole : new boolean[] {true, false}) {
                Component label = Component.translatable(whole ? "betterloka.leaderboard.all_time" : "betterloka.leaderboard.month");
                int w = this.font.width(label) + 12;
                right -= w;
                boolean chosen = whole == wholeCareer;
                boolean hover = mouseX >= right && mouseX < right + w && mouseY >= y - 2 && mouseY < y + 12;
                HelperUi.framed(context, right, y - 2, w, 14, 3, chosen || hover ? HelperUi.CARD_HOVER : HelperUi.CARD,
                        chosen ? HelperUi.GOLD : HelperUi.CARD_EDGE);
                context.text(this.font, label, right + 6, y + 1, chosen ? HelperUi.TEXT : HelperUi.MUTED);
                hits.add(new Hit(right, y - 2, w, 14, () -> whole(whole)));
                right -= 4;
            }
        }
        if ((board.state() == State.PARTIAL || board.state() == State.LOADING) && board.total() > 0) {
            Component reading = Component.translatable(board.rows().isEmpty() ? "betterloka.leaderboard.reading"
                    : "betterloka.leaderboard.reading_more", board.percent());
            right -= this.font.width(reading) + 4;
            context.text(this.font, reading, right, y + 1, GuiTheme.LIVE);
        }
        Component what = Component.translatable(key(kind, "about"), monthName());
        String text = this.font.plainSubstrByWidth(what.getString(), Math.max(20, right - x - 6));
        context.text(this.font, text, x + 1, y + 1, HelperUi.MUTED);
        return y + 16;
    }

    private String monthName() {
        Locale locale = this.minecraft.getLanguageManager().getSelected().startsWith("pl") ? Locale.forLanguageTag("pl")
                : Locale.ENGLISH;
        return BattleIndex.today().getMonth().getDisplayName(TextStyle.FULL_STANDALONE, locale) + " " + BattleIndex.today().getYear();
    }

    private static String key(Kind kind, String what) {
        return "betterloka.leaderboard." + kind.name().toLowerCase(Locale.ROOT) + "." + what;
    }

    // --- the podium ---

    private void drawPodium(GuiGraphicsExtractor context, int x, int y, int w, int h, List<Row> rows) {
        HelperUi.framed(context, x, y, w, h, 5, HelperUi.CARD, HelperUi.CARD_EDGE);
        context.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        // A beam of light down onto first place.
        int mid = x + w / 2;
        for (int i = 0; i < 6; i++) {
            int half = 10 + i * 6;
            context.fillGradient(mid - half, y + 1, mid + half, y + h, HelperUi.alpha(HelperUi.GOLD, 0x0C), HelperUi.alpha(HelperUi.GOLD, 0));
        }
        int blockW = (w - 16) / 3;
        int base = y + h - 1;
        // Second, first, third, as a podium stands; first drawn last, in front.
        int[] order = {1, 2, 0};
        int[] column = {1, 0, 2};
        int rises = Math.max(7, Math.min(22, h / 18));
        int[] heights = {43 + 2 * rises, 43 + rises, 43};
        for (int place : order) {
            if (place >= rows.size()) {
                continue;
            }
            Row row = rows.get(place);
            float up = HelperUi.easeOut(Math.max(0, Math.min(1, rise * 1.5f - 0.15f * (2 - place))));
            int bx = x + 8 + column[place] * blockW;
            int blockH = Math.round(heights[place] * up);
            int by = base - blockH;
            int metal = METAL[place];
            // The name goes over the head; the skin has what is left, no wider than its block.
            int room = by - (y + 4) - 14;
            int skinH = Math.min(room, Math.min(150, (int) (blockW * 1.75f)));
            if (place != 0) {
                skinH = Math.round(skinH * 0.9f);
            }
            context.fillGradient(bx + 1, by, bx + blockW - 1, base, HelperUi.mix(HelperUi.CARD, metal, 0.42f),
                    HelperUi.mix(HelperUi.CARD, metal, 0.12f));
            context.fill(bx + 1, by, bx + blockW - 1, by + 2, metal);
            if (skinH > 24) {
                drawSkin(context, row, bx + blockW / 2, by, skinH, blockW, metal);
            }
            int nameY = by - skinH - 12;
            boolean me = mine(row);
            fitted(context, Component.literal(name(row)).withStyle(ChatFormatting.BOLD), bx + blockW / 2, Math.max(y + 4, nameY), blockW - 2, me ? HelperUi.GOLD_LIGHT : HelperUi.TEXT);

            int cx = bx + blockW / 2;
            int ty = by + 5;
            medal(context, cx, ty, place + 1, metal);
            ty += 15;
            if (blockH > 30) {
                context.centeredText(this.font, Component.literal(headline(row)).withStyle(ChatFormatting.BOLD), cx, ty, 0xFFFFFFFF);
                ty += 11;
            }
            if (ty + 9 < base) {
                fitted(context, Component.literal(detail(row)), cx, ty, blockW - 4, kind == Kind.RANKED && row.rank() != null ? row.rank().color() : HelperUi.mix(HelperUi.MUTED, HelperUi.TEXT, 0.4f));
            }
            profile(row, bx, Math.max(y, nameY), blockW, base - Math.max(y, nameY));
        }
        context.disableScissor();
    }

    /** A line in the middle of its room, made smaller rather than cut when it is too long for it. */
    private void fitted(GuiGraphicsExtractor context, Component name, int cx, int y, int room, int color) {
        float scale = Math.min(1f, room / (float) Math.max(1, this.font.width(name)));
        context.pose().pushMatrix();
        context.pose().translate(cx, y + 4);
        context.pose().scale(scale, scale);
        context.centeredText(this.font, name, 0, -4, color);
        context.pose().popMatrix();
    }

    private void drawSkin(GuiGraphicsExtractor context, Row row, int cx, int foot, int height, int width, int metal) {
        PlayerSkin look = skin(row.uuid());
        HelperUi.glow(context, cx, foot - height / 2, Math.min(width, height * 3 / 4) / 2, height / 2, metal & 0xFFFFFF, 0x1C);
        if (look == null) {
            return;
        }
        Model.Simple model = look.model() == PlayerModelType.SLIM ? slimModel : wideModel;
        int half = Math.min(width / 2 + 6, height * 3 / 8);
        // Each a little further round than the one before, so three do not turn as one.
        context.skin(model, look.body().texturePath(), 0.97f * height / 2.125f, -5f, spin + row.place() * 40f, -1.0625f,
                cx - half, foot - height, cx + half, foot);
    }

    private void medal(GuiGraphicsExtractor context, int cx, int y, int place, int metal) {
        HelperUi.round(context, cx - 6, y, 13, 13, 6, HelperUi.mix(metal, 0xFF000000, 0.45f));
        HelperUi.round(context, cx - 5, y + 1, 11, 11, 5, metal);
        String number = String.valueOf(place);
        context.text(this.font, number, cx - this.font.width(number) / 2 + 1, y + 3, 0xFF2A1E08, false);
    }

    // --- the list ---

    private void drawRows(GuiGraphicsExtractor context, int x, int y, int w, int h, List<Row> rows) {
        HelperUi.framed(context, x, y, w, h, 5, HelperUi.CARD, HelperUi.CARD_EDGE);
        list.setViewport(x + 4, y + 4, w - 8, h - 8);
        if (rows.size() <= 3) {
            list.setContentHeight(0);
            context.centeredText(this.font, Component.translatable("betterloka.leaderboard.no_more"), x + w / 2, y + h / 2 - 4, HelperUi.FAINT);
            return;
        }
        list.setContentHeight((rows.size() - 3) * ROW_H);
        int rowW = list.contentWidth();
        int left = x + 4;
        context.enableScissor(left, y + 4, x + w - 4, y + h - 4);
        int ry = list.contentTop();
        for (Row row : rows.subList(3, rows.size())) {
            if (ry + ROW_H > y && ry < y + h) {
                drawRow(context, row, left, ry, rowW, y + 4, y + h - 4);
            }
            ry += ROW_H;
        }
        context.disableScissor();
        list.render(context, mouseX, mouseY);
    }

    private void drawRow(GuiGraphicsExtractor context, Row row, int x, int y, int w, int viewTop, int viewBottom) {
        boolean me = mine(row);
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, viewTop) && mouseY < Math.min(y + ROW_H, viewBottom);
        if (me) {
            HelperUi.round(context, x, y + 1, w, ROW_H - 1, 3, HelperUi.mix(HelperUi.CARD, HelperUi.GOLD, 0.28f));
        } else if (hover) {
            HelperUi.round(context, x, y + 1, w, ROW_H - 1, 3, HelperUi.CARD_HOVER);
        } else if (row.place() % 2 == 0) {
            HelperUi.round(context, x, y + 1, w, ROW_H - 1, 3, HelperUi.mix(HelperUi.CARD, HelperUi.CARD_HOVER, 0.4f));
        }
        String place = String.valueOf(row.place());
        context.text(this.font, place, x + 18 - this.font.width(place), y + 5, me ? HelperUi.GOLD : HelperUi.MUTED);
        PlayerSkin look = skin(row.uuid());
        if (look != null) {
            PlayerFaceExtractor.extractRenderState(context, look, x + 23, y + 3, 12);
        }
        int right = x + w - 6;
        String value = headline(row);
        right -= this.font.width(value);
        context.text(this.font, value, right, y + 5, HelperUi.GOLD_LIGHT);
        int nameX = x + 40;
        String name = name(row);
        int nameEnd = nameX + Math.min(this.font.width(name), 104);
        String detail = detail(row);
        int detailW = this.font.width(detail);
        if (kind == Kind.RANKED && detail.length() > 7 && right - 8 - detailW <= nameEnd + 6) {
            // "Neth. III" where "Netherite III" has no room.
            int space = detail.indexOf(' ');
            detail = detail.substring(0, 4) + "." + (space < 0 ? "" : detail.substring(space));
            detailW = this.font.width(detail);
        }
        if (right - 8 - detailW > nameEnd + 6) {
            right -= 8 + detailW;
            context.text(this.font, detail, right, y + 5,
                    kind == Kind.RANKED && row.rank() != null ? row.rank().color() : HelperUi.MUTED);
        }
        context.text(this.font, this.font.plainSubstrByWidth(name, right - 6 - nameX), nameX, y + 5, me ? HelperUi.GOLD_LIGHT : HelperUi.TEXT);
        int top = Math.max(y, viewTop);
        profile(row, x, top, w, Math.min(y + ROW_H, viewBottom) - top);
    }

    /** What a player is ranked by. */
    private String headline(Row row) {
        return switch (kind) {
            case RANKED -> row.first() + "–" + row.second();
            case KILLS, RIVI, CHARGES, ELO -> number(row.value());
        };
    }

    /** What stands behind it: a rank, a K/D, how many fights. */
    private String detail(Row row) {
        return switch (kind) {
            case RANKED -> row.rank() == null ? "" : row.rank().label();
            case KILLS, RIVI -> "K/D " + new BattleIndex.Bucket(row.first(), (int) row.value(), row.second()).killDeathText();
            case CHARGES -> Component.translatable(row.first() == 1 ? "betterloka.leaderboard.fight" : "betterloka.leaderboard.fights", row.first()).getString();
            case ELO -> "";
        };
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value).replace(',', ' ');
    }

    private static String name(Row row) {
        return row.name() == null ? "…" : row.name();
    }

    private boolean mine(Row row) {
        return row.uuid() != null && row.uuid().equals(this.minecraft.getUser().getProfileId());
    }

    private PlayerSkin skin(UUID uuid) {
        return uuid == null ? null : skins.computeIfAbsent(uuid, PlayerSkins::of).get();
    }

    /** A click on a player opens them in the Player Finder. */
    private void profile(Row row, int x, int y, int w, int h) {
        if (row.name() != null && h > 0) {
            hits.add(new Hit(x, y, w, h, () -> this.minecraft.gui.setScreen(new PlayerFinderScreen(this, row.name()))));
        }
    }

    // --- nothing to list ---

    private void drawEmpty(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        HelperUi.framed(context, x, y, w, h, 5, HelperUi.CARD, HelperUi.CARD_EDGE);
        int cx = x + w / 2;
        Component text = switch (board.state()) {
            case LOADING, PARTIAL -> Component.translatable("betterloka.leaderboard.loading");
            case READY -> Component.translatable("betterloka.leaderboard.nobody");
            case FAILED -> Component.translatable("betterloka.leaderboard.failed");
            case NOT_PERMITTED -> Component.translatable("betterloka.leaderboard.elo.not_permitted");
        };
        List<FormattedCharSequence> lines = this.font.split(text, Math.min(w - 30, 330));
        int blockH = 22 + lines.size() * 11 + 26;
        int ty = y + Math.max(6, (h - blockH) / 2);
        Trophy.draw(context, cx - 8, ty, board.state() == State.FAILED ? HelperUi.FAINT : HelperUi.GOLD);
        ty += 22;
        for (FormattedCharSequence line : lines) {
            context.centeredText(this.font, line, cx, ty, HelperUi.TEXT);
            ty += 11;
        }
        ty += 6;
        switch (board.state()) {
            case LOADING, PARTIAL -> {
                int bw = Math.min(180, w - 40);
                HelperUi.round(context, cx - bw / 2, ty, bw, 4, 2, HelperUi.CARD_EDGE);
                if (board.total() > 0) {
                    HelperUi.round(context, cx - bw / 2, ty, Math.max(4, bw * board.percent() / 100), 4, 2, HelperUi.GOLD);
                } else {
                    // No telling how long: a light going to and fro.
                    float at = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 400.0);
                    HelperUi.round(context, cx - bw / 2 + Math.round((bw - 40) * at), ty, 40, 4, 2, HelperUi.GOLD);
                }
            }
            case FAILED -> {
                Kind failed = kind;
                Component retry = Component.translatable("betterloka.leaderboard.retry");
                Component page = Component.translatable("betterloka.leaderboard.open_page");
                int rw = this.font.width(retry) + 18;
                int pw = kind == Kind.RANKED ? this.font.width(page) + 18 : 0;
                int bx = cx - (rw + (pw > 0 ? pw + 6 : 0)) / 2;
                button(context, bx, ty, rw, retry, () -> {
                    boards().retry(failed);
                    board = null;
                });
                if (pw > 0) {
                    button(context, bx + rw + 6, ty, pw, page, () -> open(ARENA_PAGE));
                }
            }
            case NOT_PERMITTED -> {
                Component page = Component.translatable("betterloka.leaderboard.open_page");
                int pw = this.font.width(page) + 18;
                button(context, cx - pw / 2, ty, pw, page, () -> open(Leaderboards.ELO_PAGE));
            }
            case READY -> {
            }
        }
    }

    private void button(GuiGraphicsExtractor context, int x, int y, int w, Component label, Runnable action) {
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + CONTROL;
        HelperUi.framed(context, x, y, w, CONTROL, 3, hover ? HelperUi.CARD_HOVER : HelperUi.ICON_TILE,
                hover ? HelperUi.GOLD : HelperUi.CARD_EDGE_HOVER);
        context.centeredText(this.font, label, x + w / 2, y + 4, HelperUi.TEXT);
        hits.add(new Hit(x, y, w, CONTROL, action));
    }

    /** Through the game's own "open this link?" screen. */
    private void open(String url) {
        ConfirmLinkScreen.confirmLinkNow(this, URI.create(url), true);
    }

    // --- input ---

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (window.mouseClicked(click.x(), click.y())) {
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (list.mouseClicked(click.x(), click.y())) {
                return true;
            }
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (hit.contains(click.x(), click.y())) {
                    this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    hit.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dragX, double dragY) {
        return list.mouseDragged(click.y()) || super.mouseDragged(click, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        list.mouseReleased();
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return list.mouseScrolled(mouseX, mouseY, verticalAmount)
                || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.key() == InputConstants.KEY_LEFT || input.key() == InputConstants.KEY_RIGHT) {
            int count = Kind.values().length;
            choose(Kind.values()[(kind.ordinal() + (input.key() == InputConstants.KEY_LEFT ? count - 1 : 1)) % count]);
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    // --- for the dev harness ---

    /** Opens a board, as a click on its tab would. */
    public void devKind(Kind target, boolean all) {
        choose(target);
        whole(all);
    }

    public Board devBoard() {
        return board;
    }
}
