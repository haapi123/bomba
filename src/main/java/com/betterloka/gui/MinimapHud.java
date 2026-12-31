package com.betterloka.gui;

import com.betterloka.BetterLoka;
import com.betterloka.BetterLokaClient;
import com.betterloka.config.BetterLokaConfig;
import com.betterloka.helper.ImportantPlaces;
import com.betterloka.helper.PlaceIcons;
import com.betterloka.map.Continent;
import com.betterloka.map.MapDataStore;
import com.betterloka.map.MapTerritory;
import com.betterloka.map.Waypoint;
import com.betterloka.map.WaypointHud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/**
 * Loka's map in the top left corner while playing: the ground and the claims around the player, their
 * own arrow in the middle, and whose territory they stand on under it. Zoomed with its own keys, so
 * nothing has to be opened.
 *
 * <p>Seen from above, as Loka's website shows it, with the player, the fixed places and the player's
 * own waypoints. Nobody else is on it: Loka allows a surface map with your own place on it and no
 * radar of any kind.
 */
public final class MinimapHud {
    private static final int MARGIN = 4;
    private static final int FOOT = 12;
    /** One press of a zoom key, and one of the steps it takes while held. */
    private static final double STEP = 1.4;
    private static final double HELD_STEP = 1.12;
    private static final int HELD_AFTER_TICKS = 6;
    private static final double ZOOM_TAU = 0.07;

    /** Where it was last drawn, as x, y, width and height, and when. */
    private static int[] bounds;
    private static long drawnAt;

    private final BetterLokaConfig config;
    /** The zoom drawn, on its way to the one asked for. */
    private double blocks;
    private double target;
    private long lastFrame;
    private int heldTicks;
    private boolean unsaved;

    public MinimapHud(BetterLokaConfig config) {
        this.config = config;
        this.target = config.minimapZoom();
        this.blocks = target;
    }

    public void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(BetterLoka.MOD_ID, "minimap"), this::render);
    }

    /** What the minimap covers right now, for what else wants that corner; {@code null} while it is not shown. */
    public static int[] bounds() {
        return bounds != null && System.currentTimeMillis() - drawnAt < 250 ? bounds : null;
    }

    /** Once a tick: its keys, a press at a time or held down. */
    public void keys(Minecraft client, KeyMapping toggle, KeyMapping in, KeyMapping out) {
        while (toggle.consumeClick()) {
            if (client.gui.screen() == null) {
                config.setMinimapEnabled(!config.minimapEnabled());
                if (client.player != null) {
                    Component state = Component.translatable(config.minimapEnabled() ? "betterloka.minimap.shown" : "betterloka.minimap.hidden",
                            toggle.getTranslatedKeyMessage());
                    client.player.sendOverlayMessage(state);
                }
            }
        }
        boolean usable = config.minimapEnabled() && client.gui.screen() == null;
        while (in.consumeClick()) {
            zoom(usable, 1 / STEP);
        }
        while (out.consumeClick()) {
            zoom(usable, STEP);
        }
        if (usable && in.isDown() != out.isDown()) {
            if (++heldTicks > HELD_AFTER_TICKS) {
                zoom(true, in.isDown() ? 1 / HELD_STEP : HELD_STEP);
            }
        } else {
            heldTicks = 0;
            if (unsaved) {
                // Written once the key is let go, not on every step.
                unsaved = false;
                config.setMinimapZoom(target);
            }
        }
    }

    private void zoom(boolean usable, double by) {
        if (usable) {
            target = Math.max(BetterLokaConfig.MINIMAP_CLOSEST, Math.min(BetterLokaConfig.MINIMAP_FURTHEST, target * by));
            unsaved = true;
        }
    }

    private void render(GuiGraphicsExtractor context, net.minecraft.client.DeltaTracker tick) {
        Minecraft client = Minecraft.getInstance();
        if (!config.minimapEnabled() || client.player == null || client.gui.hud.isHidden() || client.debugEntries.isOverlayVisible()
                || client.gui.screen() != null && !(client.gui.screen() instanceof ChatScreen)) {
            return;
        }
        Continent continent = Whereabouts.continent();
        if (continent == null) {
            if (onLoka(client)) {
                // Said rather than left out, or it looks broken on the spawn island.
                Component none = Component.translatable("betterloka.minimap.nowhere");
                int w = client.font.width(none) + 10;
                HelperUi.framed(context, MARGIN, MARGIN, w, 14, 4, HelperUi.HUD_FILL, HelperUi.HUD_EDGE);
                context.text(client.font, none, MARGIN + 5, MARGIN + 3, HelperUi.MUTED);
                drawn(MARGIN, MARGIN, w, 14);
            }
            return;
        }
        long now = System.nanoTime();
        double seconds = lastFrame == 0 ? 0 : Math.min(0.25, (now - lastFrame) / 1_000_000_000.0);
        lastFrame = now;
        blocks += (target - blocks) * (1 - Math.exp(-seconds / ZOOM_TAU));

        Player player = client.player;
        float partial = tick.getGameTimeDeltaPartialTick(true);
        double px = player.xo + (player.getX() - player.xo) * partial;
        double pz = player.zo + (player.getZ() - player.zo) * partial;
        // Never more than a third of a small window.
        int size = Math.max(50, Math.min(config.minimapSize(), Math.min(context.guiWidth(), context.guiHeight() * 2) / 3));
        int x = MARGIN + 1;
        int y = MARGIN + 1;
        HelperUi.framed(context, MARGIN, MARGIN, size + 2, size + 2 + FOOT, 2, HelperUi.HUD_FILL, HelperUi.CARD_EDGE_HOVER);
        context.enableScissor(x, y, x + size, y + size);
        context.fill(x, y, x + size, y + size, MapStyle.OCEAN);
        new MapGround(continent, px, pz, blocks, x, y, size, size).draw(context);

        float cx = x + size / 2f;
        float cy = y + size / 2f;
        for (ImportantPlaces.Place place : ImportantPlaces.onMapWorld(continent.world())) {
            int[] at = pinned(place.x() + 0.5 - px, place.z() + 0.5 - pz, x, y, size, 7);
            if (at[2] == 0) {
                HelperUi.framed(context, at[0] - 6, at[1] - 6, 12, 12, 3, Theme.navy(0xE6141419), HelperUi.GOLD);
                PlaceIcons.draw(context, place.icon(), at[0] - 5, at[1] - 5, 10);
            }
        }
        for (Waypoint waypoint : BetterLokaClient.map().waypoints()) {
            if (WaypointHud.sameWorld(client, waypoint) && waypoint.world().equalsIgnoreCase(continent.world())) {
                // One further off waits on the edge it lies past, so it says which way to go.
                int[] at = pinned(waypoint.x() - px, waypoint.z() - pz, x, y, size, 4);
                HelperUi.round(context, at[0] - 3, at[1] - 3, 7, 7, 3, 0xFF10151F);
                HelperUi.round(context, at[0] - 2, at[1] - 2, 5, 5, 2, 0xFF000000 | waypoint.color());
            }
        }
        PlayerMarker.draw(context, cx, cy, player.getViewYRot(partial), 0.8f, HelperUi.GOLD);
        context.text(client.font, "N", x + size / 2 - 2, y + 2, 0xC0FFFFFF);
        context.disableScissor();

        // Whose ground it is, in the colour Loka's map gives them.
        MapDataStore.Snapshot snapshot = BetterLokaClient.mapData().snapshot(continent);
        MapTerritory here = snapshot.isEmpty() ? null : snapshot.index().at(px, pz);
        String place = here == null ? continent.displayName() : "#" + here.number() + " " + (here.neutral()
                ? Component.translatable("betterloka.minimap.neutral").getString() : here.owner());
        int textX = x + 3;
        if (here != null && !here.neutral()) {
            HelperUi.round(context, textX, y + size + 3, 5, 5, 2, 0xFF000000 | here.fillColor());
            textX += 8;
        }
        int room = x + size - 2 - textX;
        String scale = scale();
        int scaleW = client.font.width(scale);
        if (client.font.width(place) > room - scaleW - 6) {
            scaleW = -6;
        }
        String shown = client.font.width(place) <= room ? place : client.font.plainSubstrByWidth(place, room - 6) + "…";
        context.text(client.font, shown, textX, y + size + 2, HelperUi.TEXT);
        if (scaleW > 0) {
            context.text(client.font, scale, x + size - 2 - scaleW, y + size + 2, HelperUi.MUTED);
        }
        drawn(MARGIN, MARGIN, size + 2, size + 2 + FOOT);
    }

    /** How much ground is in view from side to side: {@code 400m}. */
    private String scale() {
        int across = (int) Math.round(blocks * config.minimapSize() / 10) * 10;
        return across >= 1000 ? String.format(Locale.ROOT, "%.1fkm", across / 1000.0) : across + "m";
    }

    private static void drawn(int x, int y, int width, int height) {
        bounds = new int[]{x, y, width, height};
        drawnAt = System.currentTimeMillis();
    }

    /**
     * Where something so many blocks away goes, held {@code inset} pixels inside the edge.
     *
     * @return x, y, and 1 if it had to be held in
     */
    private int[] pinned(double dx, double dz, int x, int y, int size, int inset) {
        return pinned(dx / blocks, dz / blocks, x, y, size, inset, new int[3]);
    }

    static int[] pinned(double dx, double dy, int x, int y, int size, int inset, int[] out) {
        double reach = size / 2.0 - inset;
        double most = Math.max(Math.abs(dx), Math.abs(dy));
        double by = most > reach ? reach / most : 1;
        out[0] = (int) Math.round(x + size / 2.0 + dx * by);
        out[1] = (int) Math.round(y + size / 2.0 + dy * by);
        out[2] = by < 1 ? 1 : 0;
        return out;
    }

    private static boolean onLoka(Minecraft client) {
        return client.getCurrentServer() != null && client.getCurrentServer().ip.toLowerCase(Locale.ROOT).contains("lokamc");
    }
}
