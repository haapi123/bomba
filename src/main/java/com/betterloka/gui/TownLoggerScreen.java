package com.betterloka.gui;

import com.betterloka.BetterLokaClient;
import com.betterloka.map.Continent;
import com.betterloka.towns.FallenTown;
import com.betterloka.towns.TownLogger;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * The towns that have fallen, newest first, each with the tiles it left: the continent, the number and
 * the coordinates. A click on a tile opens Loka Map on it, a click on the town opens the map on all of
 * them. The one button looks again right now; it is looked at every half minute without it.
 */
public class TownLoggerScreen extends Screen implements LokaStyled {
    private static final int MAX_CONTENT_WIDTH = 420;
    private static final int TOP = 18;
    private static final int HEAD = 18;
    private static final int TILE = 15;
    private static final int GAP = 5;

    /** A tile's row or a town's heading, where it was drawn this frame. */
    private record Spot(int x, int y, int width, int height, Runnable open) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }
    }

    private final Screen parent;
    private final LokaWindow window;
    private final ScrollPanel scrollPanel = new ScrollPanel();
    private final List<Spot> spots = new ArrayList<>();
    private Button checkButton;

    public TownLoggerScreen(Screen parent) {
        super(Component.translatable("betterloka.module.town_logger"));
        this.parent = parent;
        this.window = new LokaWindow(this.title, Component.translatable("betterloka.module.town_logger.desc"),
                this::onClose).content(MAX_CONTENT_WIDTH, 420);
    }

    private static TownLogger logger() {
        return BetterLokaClient.townLogger();
    }

    private int listTop() {
        return window.top() + TOP + 5;
    }

    @Override
    protected void init() {
        window.layout(this.width, this.height);
        scrollPanel.setViewport(window.left(), listTop(), window.innerWidth(), Math.max(20, window.bottom() - listTop()));
        Component label = Component.translatable("betterloka.town_log.check_now");
        int w = this.font.width(label) + 16;
        checkButton = addRenderableWidget(Button.builder(label, button -> logger().checkNow())
                .bounds(window.right() - w, window.top(), w, TOP).build());
        if (!logger().swept()) {
            // Opened before the first look of the session: that is what the player is here for.
            logger().checkNow();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return scrollPanel.mouseScrolled(mouseX, mouseY, verticalAmount)
                || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (window.mouseClicked(click.x(), click.y()) || scrollPanel.mouseClicked(click.x(), click.y())) {
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && scrollPanel.contains(click.x(), click.y())) {
            for (Spot spot : spots) {
                if (spot.contains(click.x(), click.y())) {
                    this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    spot.open().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        return scrollPanel.mouseDragged(click.y()) || super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        scrollPanel.mouseReleased();
        return super.mouseReleased(click);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractBackground(context, mouseX, mouseY, delta);
        window.draw(context, this.font, mouseX, mouseY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        checkButton.active = logger().canCheck();
        super.extractRenderState(context, mouseX, mouseY, delta);
        int left = window.left();
        drawStatus(context, left, window.top() + (TOP - 8) / 2);

        spots.clear();
        List<FallenTown> fallen = logger().fallen();
        int width = scrollPanel.contentWidth();
        context.enableScissor(left, listTop(), left + window.innerWidth(), window.bottom());
        int start = scrollPanel.contentTop();
        int y = start;
        boolean over = scrollPanel.contains(mouseX, mouseY);
        for (FallenTown town : fallen) {
            y = drawTown(context, town, left, y, width, over ? mouseX : -1, over ? mouseY : -1) + GAP;
        }
        context.disableScissor();
        if (fallen.isEmpty()) {
            Component none = Component.translatable(logger().swept() ? "betterloka.town_log.none_fallen" : "betterloka.town_log.state.polling");
            context.centeredText(this.font, none, left + window.innerWidth() / 2, listTop() + 30, GuiTheme.MUTED);
        }
        scrollPanel.setContentHeight(y - start);
        scrollPanel.render(context, mouseX, mouseY);
    }

    /** A dot that says it is watching, and when it last looked. */
    private void drawStatus(GuiGraphicsExtractor context, int x, int y) {
        TownLogger logger = logger();
        int color = switch (logger.state()) {
            case IDLE -> HelperUi.ON;
            case POLLING -> HelperUi.GOLD;
            case FAILED -> GuiTheme.BAD;
        };
        Component status = switch (logger.state()) {
            case POLLING -> Component.translatable("betterloka.town_log.state.polling");
            case FAILED -> Component.translatable("betterloka.town_log.state.failed", logger.lastError() == null ? "?" : logger.lastError());
            case IDLE -> logger.lastCheckAt() == 0 ? Component.translatable("betterloka.town_log.state.every", TownLogger.CHECK_SECONDS)
                    : Component.translatable("betterloka.town_log.state.checked", TownLogger.CHECK_SECONDS, TimeFormat.ago(logger.lastCheckAt()));
        };
        HelperUi.round(context, x + 1, y + 1, 6, 6, 3, color);
        int room = checkButton.getX() - x - 18;
        String text = status.getString();
        context.text(this.font, this.font.width(text) <= room ? text : this.font.plainSubstrByWidth(text, room - 6) + "…", x + 12, y,
                logger.state() == TownLogger.State.FAILED ? GuiTheme.BAD : HelperUi.MUTED);
    }

    /** One town: its name and when it fell, then a row for every tile it left. @return the y under it. */
    private int drawTown(GuiGraphicsExtractor context, FallenTown town, int x, int y, int width, int mouseX, int mouseY) {
        int height = HEAD + Math.max(1, town.tiles().size()) * TILE + 4;
        if (y > window.bottom() || y + height < listTop()) {
            return y + height;
        }
        HelperUi.framed(context, x, y, width, height, 4, HelperUi.CARD, HelperUi.CARD_EDGE);
        context.fill(x + 1, y + 4, x + 3, y + height - 4, GuiTheme.BAD);

        List<FallenTown.Tile> tiles = town.tiles();
        boolean many = tiles.size() > 1;
        boolean overHead = !tiles.isEmpty() && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + HEAD;
        String name = town.name() == null ? town.id() : town.name();
        String when = town.dated() ? TimeFormat.ago(town.at()) : Component.translatable("betterloka.town_log.already_gone").getString();
        int whenW = this.font.width(when);
        context.text(this.font, this.font.plainSubstrByWidth(name, width - whenW - 26), x + 9, y + 6, overHead ? HelperUi.GOLD_LIGHT : HelperUi.TEXT);
        context.text(this.font, when, x + width - 8 - whenW, y + 6, town.dated() ? HelperUi.TEXT : HelperUi.FAINT);
        if (!tiles.isEmpty()) {
            spots.add(new Spot(x, y, width, HEAD, () -> openMap(town, many ? null : tiles.get(0))));
        }

        int rowY = y + HEAD;
        if (tiles.isEmpty()) {
            context.text(this.font, Component.translatable(logger().seatsKnown() ? "betterloka.town_log.no_tile" : "betterloka.town_log.state.polling"), x + 9, rowY + 3, HelperUi.FAINT);
        }
        for (FallenTown.Tile tile : tiles) {
            drawTile(context, town, tile, x + 6, rowY, width - 12, many, mouseX, mouseY);
            rowY += TILE;
        }
        return y + height;
    }

    /** {@code [icon] Garama #78   X 1200  Z 3289        Show on map ›} */
    private void drawTile(GuiGraphicsExtractor context, FallenTown town, FallenTown.Tile tile, int x, int y, int width, boolean many,
                          int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + TILE - 1;
        HelperUi.round(context, x, y, width, TILE - 1, 3, hover ? HelperUi.CARD_HOVER : HelperUi.alpha(0xFFFFFF, 0x0A));
        var pose = context.pose();
        pose.pushMatrix();
        pose.translate(x + 3, y + 2);
        pose.scale(0.65f, 0.65f);
        context.item(new ItemStack(tile.seat() ? Items.BELL : Items.GRASS_BLOCK), 0, 0);
        pose.popMatrix();
        int textX = x + 17;
        String place = tile.continent() + " #" + tile.num();
        context.text(this.font, place, textX, y + 3, hover ? HelperUi.GOLD_LIGHT : HelperUi.TEXT);
        // One under the other whatever the names are, so the numbers can be read down the list.
        int coordsX = textX + Math.max(this.font.width(place), this.font.width("Ascalon #000")) + 12;
        if (tile.placed()) {
            context.text(this.font, "X", coordsX, y + 3, HelperUi.FAINT);
            context.text(this.font, String.valueOf(tile.x()), coordsX + 9, y + 3, HelperUi.GOLD_LIGHT);
            int zX = coordsX + 9 + this.font.width("-0000") + 8;
            context.text(this.font, "Z", zX, y + 3, HelperUi.FAINT);
            context.text(this.font, String.valueOf(tile.z()), zX + 9, y + 3, HelperUi.GOLD_LIGHT);
            coordsX = zX + 9 + this.font.width("-0000");
        }
        Component show = Component.translatable("betterloka.town_log.show");
        int showX = x + width - 6 - this.font.width(show);
        if (hover && showX > coordsX + 8) {
            context.text(this.font, show, showX, y + 3, HelperUi.GOLD);
        } else {
            Component side = many && tile.seat() ? Component.translatable("betterloka.town_log.seat") : null;
            String area = side != null ? side.getString() : tile.areaName() == null ? "" : tile.areaName();
            int areaX = x + width - 6 - this.font.width(area);
            if (areaX > coordsX + 8) {
                context.text(this.font, area, areaX, y + 3, HelperUi.FAINT);
            }
        }
        spots.add(new Spot(x, y, width, TILE - 1, () -> openMap(town, tile)));
    }

    /** Loka Map on one of the town's tiles, or on all of those on the continent it stood on. */
    private void openMap(FallenTown town, FallenTown.Tile tile) {
        FallenTown.Tile on = tile != null ? tile : town.tiles().get(0);
        Continent continent = Continent.ofWorld(on.world());
        if (continent == null) {
            return;
        }
        List<String> numbers = town.tiles().stream().filter(each -> each.world().equals(on.world())).map(FallenTown.Tile::num).toList();
        this.minecraft.gui.setScreen(LokaMapScreen.fallen(this, continent, town.name(), numbers, tile == null ? null : tile.num()));
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    // --- for the harness ---

    /** The middle of the {@code index}th thing that can be clicked. */
    public int[] devSpot(int index) {
        Spot spot = spots.get(index);
        return new int[]{spot.x() + spot.width() / 2, spot.y() + spot.height() / 2};
    }
}
