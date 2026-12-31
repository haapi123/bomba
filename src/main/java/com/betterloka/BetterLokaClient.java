package com.betterloka;

import com.betterloka.api.ArenaApi;
import com.betterloka.api.EldritchApi;
import com.betterloka.api.HttpTransport;
import com.betterloka.api.LokaApi;
import com.betterloka.api.MarketApi;
import com.betterloka.assistant.AssistantClient;
import com.betterloka.fights.FightWatch;
import com.betterloka.config.BetterLokaConfig;
import com.betterloka.data.TownCache;
import com.betterloka.grind.GrindHud;
import com.betterloka.grind.GrindTimer;
import com.betterloka.grind.GrindTimers;
import com.betterloka.grind.ShrineIcons;
import com.betterloka.grind.ShrineTimers;
import com.betterloka.grind.ShrineTracker;
import com.betterloka.grind.ShrineWaypoints;
import com.betterloka.gui.BetterLokaMenuScreen;
import com.betterloka.helper.GuiScaleController;
import com.betterloka.map.Continent;
import com.betterloka.map.DynmapApi;
import com.betterloka.map.MapDataStore;
import com.betterloka.map.MapIcons;
import com.betterloka.map.MapService;
import com.betterloka.map.MapTerrain;
import com.betterloka.map.WaypointHud;
import com.betterloka.map.WaypointWorldRenderer;
import com.betterloka.stats.ArenaService;
import com.betterloka.stats.BattleIndex;
import com.betterloka.stats.PlayerStatsService;
import com.betterloka.towns.TownActivityStore;
import com.betterloka.towns.TownInfoReader;
import com.betterloka.towns.TownLogStore;
import com.betterloka.towns.TownLogger;
import com.betterloka.translate.ChatChannels;
import com.betterloka.translate.ChatLog;
import com.betterloka.translate.TranslationService;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;

/**
 * Client entry point. Wires up the HTTP layer, the two data sources, the chat capture and the
 * keybind that opens the BetterLoka menu.
 *
 * <p>Everything here is client side — the mod sends nothing to the game server and only ever reads
 * from public HTTP endpoints.
 */
public class BetterLokaClient implements ClientModInitializer {
    /**
     * Registered once at class initialisation; {@code Category.create} throws if the same identifier
     * is registered twice.
     */
    private static final KeyMapping.Category KEY_CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(BetterLoka.MOD_ID, "main"));

    /**
     * Whether this is a development run. The harness that takes the screenshots drives the game by
     * itself, so it runs only here, and its classes are left out of the released jar.
     */
    private static final boolean DEV = FabricLoader.getInstance().isDevelopmentEnvironment();

    private static KeyMapping openMenuKey;
    private static KeyMapping shulkerTimerKey;
    private static KeyMapping glowstoneTimerKey;
    private static KeyMapping coordsPositionKey;
    private static KeyMapping slotLockKey;
    private static KeyMapping lokaMapKey;
    private static KeyMapping minimapKey;
    private static KeyMapping minimapInKey;
    private static KeyMapping minimapOutKey;
    private static HttpTransport transport;
    private static LokaApi loka;
    private static EldritchApi eldritch;
    private static MarketApi market;
    private static ArenaApi arena;
    private static TownCache towns;
    private static PlayerStatsService stats;
    private static ArenaService arenaStats;
    private static com.betterloka.duel.DuelLog duelLog;
    private static com.betterloka.duel.Duelists duelists;
    private static BattleIndex battleIndex;
    private static com.betterloka.stats.EloService elo;
    private static com.betterloka.stats.Leaderboards leaderboards;
    private static TranslationService translations;
    private static ChatLog chatLog;
    private static TownLogger townLogger;
    private static TownActivityStore townActivity;
    private static MapService map;
    private static MapDataStore mapData;
    private static MapIcons mapIcons;
    private static MapTerrain mapTerrain;
    private static com.betterloka.map.TerrainDownload terrainDownload;
    private static GrindTimers grindTimers;
    private static ShrineTracker shrines;
    private static ShrineIcons shrineIcons;
    private static BetterLokaConfig config;
    private static FightWatch fights;
    private static com.betterloka.conquest.StandingsService standings;

    @Override
    public void onInitializeClient() {
        config = BetterLokaConfig.load(configDir().resolve("config.json"));
        com.betterloka.gui.Theme.set(config.theme());

        transport = new HttpTransport();
        loka = new LokaApi(transport);
        eldritch = new EldritchApi(transport);
        market = new MarketApi(transport);
        arena = new ArenaApi(transport);
        towns = new TownCache(loka, configDir().resolve("towns.json"));
        stats = new PlayerStatsService(loka, eldritch, towns, configDir().resolve("fights.json"));
        // Conquest Elo: one static file from loka-elo.pages.dev, kept on disk and checked for a newer
        // version every half hour. It also knows every name each account has had, which is what finds
        // a player searched for under an old one.
        elo = new com.betterloka.stats.EloService(transport, configDir().resolve("elo.json"),
                transport.backgroundExecutor());
        // Not from a development run: the site does not want automated readers, and a test is one.
        if (!DEV) {
            elo.start();
        }
        stats.useElo(elo);
        // v4: the index also keeps the last two seasons and every player's summed record.
        arenaStats = new ArenaService(arena, configDir().resolve("arena-history-v4.json"));
        duelLog = new com.betterloka.duel.DuelLog(configDir().resolve("duel-log.json"));
        duelists = new com.betterloka.duel.Duelists(BetterLokaClient::lokaApi, BetterLokaClient::arenaStats,
                BetterLokaClient::elo);
        // Loka's battle archive is the only place a career splits by format. Built on demand rather
        // than at startup — it is 77 MB the first time — and kept once built.
        battleIndex = new BattleIndex(loka, configDir().resolve("battle-index.json"));
        leaderboards = new com.betterloka.stats.Leaderboards(
                new com.betterloka.stats.ServerBoards(() -> assistant().leaderboards()), battleIndex,
                new com.betterloka.stats.MonthCharges(eldritch, configDir().resolve("month-charges.json")), elo, loka,
                transport.backgroundExecutor(), transport.bulkExecutor());
        // What the Player Finder's "Nemesis of" and "Previously known as" kept, before both went.
        deleteQuietly(configDir().resolve("nemesis.json"));
        deleteQuietly(configDir().resolve("name-history.json"));
        // The server's AI first (its cheapest model, the key on the server), Google whenever it cannot.
        translations = new TranslationService(transport, () -> assistant()::translate, () -> config.translatorAi());
        chatLog = new ChatLog(translations, config);
        townLogger = new TownLogger(loka,
                new TownLogStore(configDir().resolve("town-log.json")));
        townLogger.start();
        map = new MapService(configDir().resolve("waypoints.json"));
        // The market is fetched ahead of time while the player is online, so its screen does not open
        // on a wait: the last whole market comes back off disk at once, and a
        // fresh one replaces it every few minutes in the background lane.
        market.useCache(configDir().resolve("market-cache.json"));
        java.util.concurrent.ScheduledExecutorService warmup =
                java.util.concurrent.Executors.newSingleThreadScheduledExecutor(runnable -> {
                    Thread thread = new Thread(runnable, "BetterLoka-Warmup");
                    thread.setDaemon(true);
                    return thread;
                });
        warmup.scheduleWithFixedDelay(BetterLokaClient::warmUp, 20, 60, java.util.concurrent.TimeUnit.SECONDS);
        // And straight after joining a server, rather than up to a minute later.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register(
                (handler, sender, client) -> warmup.schedule(BetterLokaClient::warmUp, 3,
                        java.util.concurrent.TimeUnit.SECONDS));

        // The declared fights, for the map: asked for only while the map is open, every fifteen
        // seconds, so a fight placed while somebody is looking is on it within a quarter of a minute.
        fights = new FightWatch(new FightWatch.Source() {
            @Override
            public java.util.List<com.betterloka.api.model.ScheduledFight> fights() throws com.betterloka.api.ApiException {
                java.util.List<com.betterloka.api.model.ScheduledFight> staged =
                        DEV ? DevDiagnostics.stagedFights(loka) : null;
                return staged != null ? staged : loka.fetchScheduledFights();
            }

            @Override
            public com.betterloka.api.model.TerritoryDetails territory(String territoryId)
                    throws com.betterloka.api.ApiException {
                return loka.fetchTerritory(territoryId);
            }
        }, loka.executor());
        // Who stands where in conquest, for the calculator and the fights on the map: read only
        // while one of them is on screen, and then at most once a minute.
        standings = new com.betterloka.conquest.StandingsService(new com.betterloka.conquest.StandingsService.Source() {
            @Override
            public java.util.List<com.betterloka.api.model.LokaAlliance> alliances() throws com.betterloka.api.ApiException {
                return loka.fetchAlliances();
            }

            @Override
            public java.util.List<com.betterloka.api.model.LokaTown> towns() {
                return towns.all();
            }

            @Override
            public com.betterloka.api.model.LokaTown town(String townId) throws com.betterloka.api.ApiException {
                return loka.findTownById(townId);
            }
        }, loka.executor());
        // The map's own data lives on its own, refreshed in the background, so opening the screen
        // is instant and a capture shows up whether or not anybody was looking.
        mapData = new MapDataStore(new DynmapApi(transport), configDir().resolve("mapcache"),
                config.mapRefreshSeconds());
        mapData.start();
        mapIcons = new MapIcons(transport, configDir().resolve("map-icons"));
        mapTerrain = new MapTerrain(transport, configDir().resolve("map-terrain"));
        // The terrain paints the claims into each tile as it decodes it, from the same store the
        // screen reads, so the two can never disagree about who holds what.
        mapTerrain.setClaims(world -> {
            Continent continent = Continent.ofWorld(world);
            return continent == null ? java.util.List.of() : mapData.snapshot(continent).territories();
        });
        terrainDownload = new com.betterloka.map.TerrainDownload(transport, mapTerrain);
        warmMapBase();
        new WaypointHud(map).register();
        new WaypointWorldRenderer(map, mapIcons).register();
        townActivity = new TownActivityStore(configDir().resolve("town-activity.json"));
        // The active count is the number Loka deletes towns on, and the only place it exists is the
        // /town info panel. The mod never runs the command, and reads only the item the player points at.
        new TownInfoReader(townActivity).register();
        grindTimers = new GrindTimers();
        grindTimers.glowstone().setDurationMillis(config.glowstoneMinutes() * 60_000L);
        new GrindHud(grindTimers, config).register();
        // The Nether shrines: markers over each, the ground around each, and a timer per shrine
        // that the player starts by hand.
        shrines = new ShrineTracker(new ShrineTimers(configDir().resolve("shrines.json"),
                () -> config.shrineCooldownMinutes() * 60_000L), config);
        shrines.register();
        shrineIcons = new ShrineIcons();
        new ShrineWaypoints(shrines, shrineIcons, config).register();
        // The inventory and the hotbar get their own GUI scales. Off by default, and it hands the
        // player's own setting back on the way out of a world.
        new GuiScaleController(config).register();

        // Loka sends its chat as system messages; signed player chat is captured too so the
        // Translator also works on servers that use it. The whole Text is inspected rather than just
        // its string, because Loka marks town and alliance chat by colour and nothing else.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                chatLog.record(ChatChannels.read(message));
            }
        });
        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) ->
                chatLog.record(ChatChannels.read(message)));

        openMenuKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.open_menu", InputConstants.KEY_L, KEY_CATEGORY));
        // G and H are free in vanilla, and both are rebindable from Options -> Controls.
        shulkerTimerKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.shulker_timer", InputConstants.KEY_G, KEY_CATEGORY));
        glowstoneTimerKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.glowstone_timer", InputConstants.KEY_H, KEY_CATEGORY));
        // P as asked, though vanilla has Social Interactions there too: both fire, and this one opens
        // its screen after, so the coordinates win. Rebindable from Options -> Controls.
        coordsPositionKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.coords_position", InputConstants.KEY_P, KEY_CATEGORY));
        // K is free in vanilla. In the world it locks the slot in the hand; in a window, the one under the pointer.
        slotLockKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.slot_lock", InputConstants.KEY_K, KEY_CATEGORY));
        // M opens Loka Map just as it was closed, and closes it again. N, + and - are the minimap's. All four
        // are free in vanilla.
        lokaMapKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.loka_map", InputConstants.KEY_M, KEY_CATEGORY));
        minimapKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.minimap", InputConstants.KEY_N, KEY_CATEGORY));
        minimapInKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.minimap_in", InputConstants.KEY_EQUALS, KEY_CATEGORY));
        minimapOutKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.betterloka.minimap_out", InputConstants.KEY_MINUS, KEY_CATEGORY));
        com.betterloka.gui.MinimapHud minimap = new com.betterloka.gui.MinimapHud(config);
        minimap.register();
        com.betterloka.slotlock.SlotLock slotLock = new com.betterloka.slotlock.SlotLock(config);
        slotLock.register();
        new com.betterloka.helper.CoordsHud(config).register();
        // Duels: the player's own statistics after each one. The opponent's are never read, and nothing
        // is sent anywhere.
        new com.betterloka.duel.DuelTracker(config, BetterLokaClient::duelLog, BetterLokaClient::lokaApi).register();
        new com.betterloka.helper.ImportantWaypointsHud(config).register();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.consumeClick()) {
                if (client.gui.screen() == null) {
                    client.gui.setScreen(new BetterLokaMenuScreen(null));
                }
            }
            while (lokaMapKey.consumeClick()) {
                if (client.gui.screen() == null) {
                    client.gui.setScreen(com.betterloka.gui.LokaMapScreen.reopen(null));
                }
            }
            minimap.keys(client, minimapKey, minimapInKey, minimapOutKey);
            while (shulkerTimerKey.consumeClick()) {
                toggleTimer(grindTimers.shulker(), "betterloka.grind.tab.shulker");
            }
            while (glowstoneTimerKey.consumeClick()) {
                toggleTimer(grindTimers.glowstone(), "betterloka.grind.tab.glowstone");
            }
            slotLock.moveOldItemLocks();
            while (slotLockKey.consumeClick()) {
                if (client.gui.screen() == null) {
                    slotLock.toggleHeld();
                }
            }
            while (coordsPositionKey.consumeClick()) {
                var open = client.gui.screen();
                if (open == null || open instanceof net.minecraft.client.gui.screens.social.SocialInteractionsScreen) {
                    client.gui.setScreen(new com.betterloka.gui.CoordsHudPositionScreen(null));
                }
            }
        });

        if (DEV && "1".equals(System.getenv("BETTERLOKA_SHOTS"))) {
            DevShots.register();
        }
        if (DEV && java.util.Set.of("1", "map", "waypoints", "shrines", "translator", "market", "fights", "helper", "finder", "v41", "v42", "v43", "v46", "v48", "logo", "duel", "zoomspam", "video", "locks", "sound", "boards", "theme", "calc", "minimap", "towns", "tags").contains(String.valueOf(System.getenv("BETTERLOKA_DIAG")))) {
            DevDiagnostics.register();
        }

        BetterLoka.LOGGER.info("BetterLoka {} ready — press the BetterLoka key to open the menu", BetterLoka.VERSION);
    }

    /**
     * The keybind starts a timer, restarts one that is already counting, and stops one that has run
     * out. Restarting matters more than stopping: the key gets pressed on a kill, and the second kill
     * of the night should not be ignored because the first timer is still going.
     */
    private static void toggleTimer(GrindTimer timer, String nameKey) {
        String action;
        if (timer.running() || !timer.finished()) {
            timer.start();
            action = "betterloka.grind.started";
        } else {
            timer.stop();
            action = "betterloka.grind.stopped";
        }
        net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getInstance();
        if (client != null && client.player != null) {
            // The action bar, not chat: this fires while grinding, and it should not build a log.
            client.player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(action,
                    net.minecraft.network.chat.Component.translatable(nameKey), timer.durationText()));
        }
    }

    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir().resolve(BetterLoka.MOD_ID);
    }

    /** The one door to the network, for what is built outside this class. */
    public static HttpTransport transport() {
        return transport;
    }

    /** Conquest Elo, from loka-elo.pages.dev. */
    public static com.betterloka.stats.EloService elo() {
        return elo;
    }

    public static BetterLokaConfig config() {
        return config;
    }

    private static AssistantClient assistant;

    /**
     * The Loka Assistant client. It logs in by telling Mojang the player is "joining" the assistant
     * server's one-time id, as joining any server does; the token goes only to Mojang.
     */
    public static synchronized AssistantClient assistant() {
        if (assistant == null) {
            assistant = new AssistantClient(
                    () -> AssistantClient.server(System.getenv()),
                    () -> Minecraft.getInstance().getUser().getName(),
                    serverId -> {
                        Minecraft client = Minecraft.getInstance();
                        User user = client.getUser();
                        client.services().sessionService().joinServer(user.getProfileId(), user.getAccessToken(), serverId);
                    });
        }
        return assistant;
    }

    public static MarketApi market() {
        return market;
    }

    public static PlayerStatsService stats() {
        return stats;
    }

    /** Every duel the mod has counted, kept on this computer. */
    public static com.betterloka.duel.DuelLog duelLog() {
        return duelLog;
    }

    /** The player's own ranked record, for the duel screen. */
    public static com.betterloka.duel.Duelists duelists() {
        return duelists;
    }

    /** The top twenties. */
    public static com.betterloka.stats.Leaderboards leaderboards() {
        return leaderboards;
    }

    /** The key that locks a slot; {@code null} before the game has started. */
    public static KeyMapping slotLockKey() {
        return slotLockKey;
    }

    /** The key that opens Loka Map where it was closed. */
    public static KeyMapping lokaMapKey() {
        return lokaMapKey;
    }

    /** The minimap's keys: show or hide it, closer, further. */
    public static KeyMapping minimapKey() {
        return minimapKey;
    }

    public static KeyMapping minimapInKey() {
        return minimapInKey;
    }

    public static KeyMapping minimapOutKey() {
        return minimapOutKey;
    }

    public static ArenaService arenaStats() {
        return arenaStats;
    }

    /** Every battle on Loka's books, folded into per-player totals. */
    public static BattleIndex battleIndex() {
        return battleIndex;
    }

    public static GrindTimers grindTimers() {
        return grindTimers;
    }

    public static ShrineTracker shrines() {
        return shrines;
    }

    public static ShrineIcons shrineIcons() {
        return shrineIcons;
    }

    /** The key that opens the coordinates' position screen. */
    public static KeyMapping coordsPositionKey() {
        return coordsPositionKey;
    }

    public static KeyMapping shulkerTimerKey() {
        return shulkerTimerKey;
    }

    public static KeyMapping glowstoneTimerKey() {
        return glowstoneTimerKey;
    }

    public static TownLogger townLogger() {
        return townLogger;
    }

    public static TownActivityStore townActivity() {
        return townActivity;
    }

    /** Removes a file the mod no longer uses; one that cannot be removed is left, harmlessly. */
    private static void deleteQuietly(java.nio.file.Path file) {
        try {
            java.nio.file.Files.deleteIfExists(file);
        } catch (java.io.IOException | RuntimeException e) {
            BetterLoka.LOGGER.debug("Could not remove {}", file, e);
        }
    }

    public static MapService map() {
        return map;
    }

    /** Loka's map data, kept current in the background whether or not the screen is open. */
    public static MapDataStore mapData() {
        return mapData;
    }

    public static MapIcons mapIcons() {
        return mapIcons;
    }

    public static MapTerrain mapTerrain() {
        return mapTerrain;
    }

    /**
     * Fetches every continent's coarsest ground in the background, once its claims are known.
     *
     * <p>Waits on the claims because they are what says where a continent is. The map store reads
     * them off disk within a moment of starting and off the network a few seconds later, so the loop
     * tries every few seconds for a while and stops once each continent has been done.
     */
    private static void warmMapBase() {
        Thread warmer = new Thread(() -> {
            java.util.Set<Continent> done = java.util.EnumSet.noneOf(Continent.class);
            for (int attempt = 0; attempt < 60 && done.size() < Continent.values().length; attempt++) {
                try {
                    Thread.sleep(attempt == 0 ? 8_000 : 5_000);
                } catch (InterruptedException e) {
                    return;
                }
                for (Continent continent : Continent.values()) {
                    if (done.contains(continent)) {
                        continue;
                    }
                    var territories = mapData.snapshot(continent).territories();
                    if (territories.isEmpty()) {
                        continue;
                    }
                    int queued = mapTerrain.warmBase(continent,
                            com.betterloka.map.TerrainDownload.Bounds.of(territories));
                    BetterLoka.LOGGER.debug("[betterloka] queued {} base tiles for {}", queued, continent);
                    done.add(continent);
                }
            }
        }, "BetterLoka-MapWarm");
        warmer.setDaemon(true);
        warmer.start();
    }

    /** The whole-continent map download, which the map screen starts and reports on. */
    public static com.betterloka.map.TerrainDownload terrainDownload() {
        return terrainDownload;
    }

    /**
     * How old the market may get, while the player is online, before it is fetched again unasked.
     *
     * <p>Ten minutes, not five: a whole market is forty-five requests against Loka's budget of about
     * one a second, and a sweep nobody asked for every five minutes kept that budget low just when a
     * player pressed Refresh and wanted all of it.
     */
    private static final long MARKET_PREFETCH_MILLIS = 10 * 60 * 1000L;

    /**
     * Keeps what the screens open on ready: a minute after another, while connected to a server.
     * Nothing is fetched in the menus.
     */
    private static void warmUp() {
        try {
            if (net.minecraft.client.Minecraft.getInstance().getConnection() == null) {
                return;
            }
            market.sweep(MARKET_PREFETCH_MILLIS);
            if (!DEV) {
                elo.refreshIfDue();
            }
        } catch (RuntimeException e) {
            BetterLoka.LOGGER.debug("Warm-up failed", e);
        }
    }

    /** The declared fights, which the map polls while it is open. */
    public static FightWatch fights() {
        return fights;
    }

    public static TownCache towns() {
        return towns;
    }

    /** The conquest standings, which the calculator and the map's fights poll while they are open. */
    public static com.betterloka.conquest.StandingsService standings() {
        return standings;
    }

    public static LokaApi lokaApi() {
        return loka;
    }

    /** For screens that need to run a Loka lookup off the render thread. */
    public static java.util.concurrent.ExecutorService lokaExecutor() {
        return loka.executor();
    }

    /** The lane for short background fan-out, such as reading several fight pages at once. */
    public static java.util.concurrent.ExecutorService lokaBulkExecutor() {
        return transport.bulkExecutor();
    }

    /** The lane for long jobs nobody is watching, such as building the battle archive. */
    public static java.util.concurrent.ExecutorService backgroundExecutor() {
        return transport.backgroundExecutor();
    }

    public static TranslationService translations() {
        return translations;
    }

    public static ChatLog chatLog() {
        return chatLog;
    }
}
