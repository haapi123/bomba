package com.betterloka;

import com.betterloka.gui.LokaMarketScreen;
import com.betterloka.gui.PlayerFinderScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Development-only driver that reproduces the reported stall and prints numbers for it. Enabled
 * with {@code BETTERLOKA_DIAG=1}.
 *
 * <p>Reads the screens' own fields by reflection rather than through the rendering, because the
 * question is what state a screen is actually in — whether a view is loading, whether its data ever
 * arrived, whether an answer landed in a view that did not ask for it — and a screenshot of an empty
 * panel cannot tell those apart.
 */
public final class DevDiagnostics {
    private final List<Runnable> steps = new ArrayList<>();
    private final List<Integer> waits = new ArrayList<>();
    /** For a step that waits on something rather than a fixed time: the condition, and the most it waits. */
    private final List<java.util.function.BooleanSupplier> untils = new ArrayList<>();
    private final List<Integer> untilLimits = new ArrayList<>();
    private int index;
    private int ticks;

    /** When the current timed wait began, for measuring how long a view takes to fill. */
    private long timerNanos;

    public static void register() {
        new DevDiagnostics().start();
    }

    private static java.util.List<com.betterloka.api.model.ScheduledFight> staged;

    /**
     * For the 0.46 run only ({@code BETTERLOKA_DIAG=v46}): Loka's most recent real fights between
     * two sides, put back on the books as if they had been declared twenty minutes ago, so the
     * calculator and the map's stakes can be photographed when nothing happens to be declared. The
     * sides, towns and territories are the real ones; the Strength figures are left empty, as on a
     * fight not yet begun, so they come from the standings as they are now.
     *
     * @return the staged fights, or {@code null} outside that run
     */
    public static synchronized java.util.List<com.betterloka.api.model.ScheduledFight> stagedFights(
            com.betterloka.api.LokaApi loka) throws com.betterloka.api.ApiException {
        if (!java.util.Set.of("v46", "video", "calc").contains(String.valueOf(System.getenv("BETTERLOKA_DIAG")))) {
            return null;
        }
        if (staged == null) {
            java.util.List<com.betterloka.api.model.ScheduledFight> picked = new ArrayList<>();
            java.util.Set<String> pairs = new java.util.HashSet<>();
            long declared = System.currentTimeMillis() / 1000 - 20 * 60;
            for (com.betterloka.api.model.ScheduledFight fight : loka.fetchRecentBattles()) {
                if (!fight.defended() || fight.id() == null || fight.id().length() != 24
                        || !com.betterloka.conquest.StrengthMath.countsForStrength(fight.world())
                        || !pairs.add(fight.world() + fight.attackerAllianceId() + fight.defenderAllianceId())) {
                    continue;
                }
                String id = String.format(java.util.Locale.ROOT, "%08x", declared - picked.size() * 400L) + fight.id().substring(8);
                picked.add(new com.betterloka.api.model.ScheduledFight(id, fight.territoryId(), fight.name(), fight.world(),
                        fight.relocatedName(), fight.attackerTownId(), fight.attackerAllianceId(), fight.defenderTownId(),
                        fight.defenderAllianceId(), fight.attackerName(), fight.defenderName(), fight.attackers(),
                        fight.defenders(), fight.reinforcementsAllowed(), false, 0, 0, 0));
            }
            staged = java.util.List.copyOf(picked);
            BetterLoka.LOGGER.info("DIAG v46 staged {} recent fights as declared", staged.size());
        }
        return staged;
    }

    private void start() {
        step(80, () -> { });
        step(5, this::createWorld);
        step(300, () -> { });
        if ("map".equals(System.getenv("BETTERLOKA_DIAG"))) {
            mapInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("translator".equals(System.getenv("BETTERLOKA_DIAG"))) {
            translatorInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("shrines".equals(System.getenv("BETTERLOKA_DIAG"))) {
            shrineInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("helper".equals(System.getenv("BETTERLOKA_DIAG"))) {
            helperInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("logo".equals(System.getenv("BETTERLOKA_DIAG"))) {
            for (int scale : new int[]{3, 2}) {
                step(2, () -> {
                    client().options.guiScale().set(scale);
                    client().resizeGui();
                    client().gui.toastManager().clear();
                    client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null));
                });
                shot(10, "logo-menu-" + scale);
            }
            step(2, () -> client().stop());
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        switch (String.valueOf(System.getenv("BETTERLOKA_DIAG"))) {
            case "locks" -> locksInput();
            case "sound" -> soundInput();
            case "boards" -> boardsInput();
            case "theme" -> themeInput();
            case "calc" -> calcInput();
            case "minimap" -> minimapInput();
            case "towns" -> townsInput();
            case "tags" -> tagsInput();
            default -> {
            }
        }
        if (java.util.Set.of("locks", "sound", "boards", "theme", "calc", "minimap", "towns", "tags").contains(String.valueOf(System.getenv("BETTERLOKA_DIAG")))) {
            step(2, () -> client().stop());
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("duel".equals(System.getenv("BETTERLOKA_DIAG"))) {
            duelInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("v48".equals(System.getenv("BETTERLOKA_DIAG"))) {
            v48Input();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("zoomspam".equals(System.getenv("BETTERLOKA_DIAG"))) {
            zoomSpamInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("v46".equals(System.getenv("BETTERLOKA_DIAG"))) {
            v46Input();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("v43".equals(System.getenv("BETTERLOKA_DIAG"))) {
            v43Input();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("v42".equals(System.getenv("BETTERLOKA_DIAG"))) {
            v42Input();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("v41".equals(System.getenv("BETTERLOKA_DIAG"))) {
            v41Input();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("finder".equals(System.getenv("BETTERLOKA_DIAG"))) {
            finderInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("fights".equals(System.getenv("BETTERLOKA_DIAG"))) {
            fightsInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("market".equals(System.getenv("BETTERLOKA_DIAG"))) {
            marketInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("video".equals(System.getenv("BETTERLOKA_DIAG"))) {
            videoInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }
        if ("waypoints".equals(System.getenv("BETTERLOKA_DIAG"))) {
            waypointInput();
            ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
            return;
        }

        step(1, () -> heldPerContinent());
        step(1, () -> bonusesOnBalak());
        step(1, () -> log("baseline, no screen open"));
        step(40, () -> { });
        step(1, () -> fps("baseline, no screen open"));

        // A clean fights refresh on the map, before the Market has queued anything.
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null)));
        step(1, this::startTimer);
        step(2, () -> { });
        step(1, () -> fightState("2 ticks after opening"));
        step(60, () -> { });
        step(1, () -> fightState("3 s after opening (control)"));
        step(1, () -> fps("map with fights, idle"));

        // A search, which is the whole Market now.
        step(2, () -> client().gui.setScreen(new LokaMarketScreen(null)));
        step(2, () -> {
            type(client().gui.screen(), "Diamond Sword");
            click(client().gui.screen(), "Search");
        });
        step(1, this::startTimer);
        step(20, () -> { });
        step(1, () -> { marketState("1 s into a search"); pools("1 s in"); });
        step(100, () -> { });
        step(1, () -> { marketState("6 s into a search"); pools("6 s in"); });
        step(1, () -> dumpBetterLokaThreads("6 s into a search"));
        step(1, () -> fps("market, search loaded"));

        // A refresh submitted straight after the Market has been used, which is where the two
        // screens used to collide.
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null)));
        step(1, this::startTimer);
        step(2, () -> { });
        step(1, () -> fightState("2 ticks after opening, after using the Market"));
        step(60, () -> { });
        step(1, () -> fightState("3 s after opening, after using the Market"));
        step(200, () -> { });
        step(1, () -> fightState("13 s after opening, after using the Market"));
        step(400, () -> { });
        step(1, () -> fightState("33 s after opening, after using the Market"));
        step(1, () -> pools("33 s in"));

        step(400, () -> { });
        step(1, () -> { log("after everything has drained"); pools("drained"); });

        // Scenario A twenty times: search, then move the view before the answer comes back.
        for (int round = 1; round <= 20; round++) {
            int number = round;
            step(2, () -> client().gui.setScreen(new LokaMarketScreen(null)));
            step(2, () -> {
                if (client().gui.screen() instanceof LokaMarketScreen market) {
                    market.devSearch("Diamond Sword");
                }
            });
            // Deliberately no wait: changing the order before the answer lands is the same
            // shape as the reported trigger — the view moves under an in-flight request.
            step(1, () -> {
                if (client().gui.screen() instanceof LokaMarketScreen market) {
                    realClickAt(market.devFilterButton(), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                    realClickAt(market.devFilterOption(1), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                }
            });
            step(60, () -> { });
            step(1, () -> {
                marketState("scenario A round " + number);
                if (number % 5 == 0) {
                    log("after scenario A round " + number);
                    pools("after round " + number);
                    fps("after scenario A round " + number);
                }
            });
        }

        step(1, () -> log("after 20 rounds of scenario A"));
        step(1, () -> dumpBetterLokaThreads("after 20 rounds of scenario A"));

        // Each order photographed with real offers on it, and the profile without the alts
        // section, so the screens are checked rather than assumed.
        step(2, () -> client().gui.setScreen(new LokaMarketScreen(null)));
        step(2, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                market.devSearch("Diamond Sword");
            }
        });
        step(120, () -> { });
        shot(20, "market-cheapest");
        step(1, () -> marketState("after a search"));
        step(2, () -> client().gui.setScreen(new PlayerFinderScreen(null)));
        step(2, () -> {
            type(client().gui.screen(), "haapi");
            click(client().gui.screen(), "Search");
        });
        step(200, () -> { });
        step(1, () -> battleIndex("just after a search"));
        step(400, () -> { });
        step(2, () -> click(client().gui.screen(), "Month"));
        step(60, () -> { });
        shot(20, "player-finder-month");
        step(2, () -> click(client().gui.screen(), "Profile"));
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaHelperScreen(null)));
        step(20, () -> { });
        shot(20, "loka-helper");
        // Set outright rather than toggled: the config persists between runs, so a toggle would
        // turn it off on the second one and the check below would pass for the wrong reason.
        step(2, () -> {
            BetterLokaClient.config().setGuiScaleEnabled(true);
            // 1 and 2 rather than the 3 and 4 a player would pick: the test window is 854x480 and
            // caps at 2, so larger values both clamp to the same number and prove nothing.
            BetterLokaClient.config().setInventoryGuiScale(2);
            BetterLokaClient.config().setHotbarGuiScale(1);
            client().gui.setScreen(new com.betterloka.gui.LokaHelperScreen(null));
        });
        step(20, () -> { });
        shot(20, "loka-helper-on");
        // The point of the feature: the scale has to actually move when a container opens, and
        // come back when it shuts.
        step(2, () -> client().gui.setScreen(null));
        step(20, () -> guiScale("no screen open (hotbar)"));
        step(2, () -> openInventory());
        step(20, () -> guiScale("inventory open"));
        shot(10, "gui-scale-inventory");
        step(2, () -> client().gui.setScreen(null));
        step(20, () -> guiScale("inventory closed again"));
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.TownLoggerScreen(null)));
        step(60, () -> { });
        shot(20, "town-logger");
        step(2, () -> client().gui.setScreen(new PlayerFinderScreen(null)));
        step(2, () -> {
            type(client().gui.screen(), "haapi");
            click(client().gui.screen(), "Search");
        });
        step(600, () -> { });
        step(1, () -> battleIndex("30 s later"));
        step(600, () -> { });
        step(1, () -> battleIndex("60 s later"));
        step(5, () -> scroll(-4000));
        shot(20, "player-finder-no-alts");
        step(5, () -> scroll(4000));
        step(5, () -> scroll(-14));
        shot(20, "player-finder-split");
        step(2, () -> click(client().gui.screen(), "Month"));
        step(40, () -> { });
        shot(20, "player-finder-month");
        // A Balak hex that carries a bonus, which is the point of this round's map change.
        // The GUI scale scenario above leaves its own scale in force, and the map is not a container
        // screen so it inherits the hotbar one. Put it back to what the window supports, or the
        // whole point of the level fix — that a GUI pixel is several real ones — is not exercised.
        step(2, () -> {
            BetterLokaClient.config().setGuiScaleEnabled(false);
            client().options.guiScale().set(3);
            client().resizeGui();
        });
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null)));
        step(5, () -> selectContinent("Balak"));
        step(60, () -> { });
        step(5, () -> bringUnderCursor(com.betterloka.map.MapTerritory::hasBonus));
        step(20, () -> terrainState("Balak, as opened"));
        step(1, () -> mapFrameCost("Balak, as opened"));
        step(2, () -> zoomIn(6));
        step(60, () -> { });
        step(1, () -> terrainState("Balak, zoomed in six steps"));
        shot(20, "map-zoomed-detail");
        step(60, () -> { });
        step(1, () -> terrainState("Balak, after another 3 s"));
        step(1, () -> mapFrameCost("Balak, zoomed in"));
        shot(20, "map-terrain-new");
        // The same view drawn the old way, so the two pictures differ in the level alone.
        step(2, () -> com.betterloka.gui.LokaMapScreen.devLegacyTerrain = true);
        step(80, () -> { });
        step(1, () -> terrainState("Balak, drawn the old way"));
        shot(20, "map-terrain-old");
        step(2, () -> com.betterloka.gui.LokaMapScreen.devLegacyTerrain = false);
        step(60, () -> { });
        shot(20, "map-zoomed-detail-settled");
        step(1, () -> fps("map, detail layer drawn"));
        step(40, () -> panAcross(60));
        step(1, () -> fps("map, panning across the detail layer"));
        step(1, () -> terrainState("Balak, after a pan"));
        shot(20, "map-after-pan");
        // Kalros framed whole is the widest a detail layer ever has to cover, and so the case the
        // tile budget exists for.
        step(5, () -> selectContinent("Kalros"));
        step(10, () -> click(client().gui.screen(), "Fit continent"));
        step(120, () -> { });
        step(1, () -> terrainState("Kalros, whole continent"));
        step(1, () -> mapFrameCost("Kalros, whole continent"));
        step(5, () -> selectContinent("Ascalon"));
        step(10, () -> click(client().gui.screen(), "Fit continent"));
        step(60, () -> { });
        step(1, () -> mapFrameCost("Ascalon, whole continent"));
        shot(20, "map-ascalon-whole");

        // How fast a continent appears that has not been opened in this session yet.
        step(2, () -> selectContinent("Garama"));
        step(10, () -> terrainState("Garama, 0.5 s after opening"));
        step(10, () -> terrainState("Garama, 1 s after opening"));
        step(20, () -> terrainState("Garama, 2 s after opening"));
        step(1, () -> mapFrameCost("Garama, whole continent"));

        // Balak framed whole, the view the website opens on, for a side by side.
        step(5, () -> selectContinent("Balak"));
        step(10, () -> click(client().gui.screen(), "Fit continent"));
        step(80, () -> { });
        shot(20, "map-balak-fit");

        // A capture, faked: one territory changes colour. Every uploaded tile painted under the old
        // claims has to repaint by itself — in view or not — or captures would silently never reach
        // the map, or would show late wherever the player pans next.
        step(2, () -> {
            var data = BetterLokaClient.mapData();
            var before = data.snapshot(com.betterloka.map.Continent.BALAK).territories();
            var changed = new java.util.ArrayList<com.betterloka.map.MapTerritory>(before);
            var t = changed.get(0);
            changed.set(0, new com.betterloka.map.MapTerritory(t.number(), t.areaName(), t.owner(),
                    t.alliance(), t.mutator(), t.xs(), t.zs(), t.centerX(), t.centerZ(), 0xFFE0115F,
                    t.strokeColor(), t.icon(), t.conquestPoints(), t.seat(), t.bonus(), 0.92,
                    t.strokeOpacity(), t.strokeWeight()));
            data.devApply(com.betterloka.map.Continent.BALAK, changed);
            BetterLoka.LOGGER.info("DIAG repaint: changed territory {}; stale tiles right after = {}",
                    t.number(), BetterLokaClient.mapTerrain().devStaleTiles("bigboi"));
        });
        step(20, () -> BetterLoka.LOGGER.info("DIAG repaint: stale tiles after 1 s = {}",
                BetterLokaClient.mapTerrain().devStaleTiles("bigboi")));
        step(40, () -> BetterLoka.LOGGER.info("DIAG repaint: stale tiles after 3 s = {}",
                BetterLokaClient.mapTerrain().devStaleTiles("bigboi")));
        shot(20, "map-balak-repainted");
        shot(20, "map-kalros-whole");

        // The whole-continent download, on the smallest continent so a test run can finish it.
        step(5, () -> selectContinent("Balak"));
        step(60, () -> { });
        step(1, () -> downloadState("before starting"));
        shot(20, "map-download-offer");
        step(2, () -> pressDownload());
        step(40, () -> { });
        step(1, () -> downloadState("2 s in"));
        shot(20, "map-download-running");
        for (int tick = 4; tick <= 40; tick += 4) {
            int at = tick;
            step(80, () -> { });
            step(1, () -> downloadState(at + " s in"));
        }
        shot(20, "map-download-done");
        // Reopening the same view must now cost nothing at all.
        step(2, () -> selectContinent("Kalros"));
        step(20, () -> { });
        step(2, () -> selectContinent("Balak"));
        step(40, () -> { });
        step(1, () -> terrainState("Balak, after the download"));
        step(20, () -> { });
        shot(20, "map-balak-bonus");

        step(2, () -> client().gui.setScreen(null));
        step(60, () -> { });
        step(1, () -> fps("no screen open, after everything"));
        step(1, () -> log("end"));

        step(5, () -> {
            BetterLoka.LOGGER.info("DIAG done");
            client().stop();
        });

        ClientTickEvents.END_CLIENT_TICK.register(ignored -> tick());
    }

    /** How many hexes each continent now reads as held, against what Loka draws as held. */
    private static void heldPerContinent() {
        for (com.betterloka.map.Continent continent : com.betterloka.map.Continent.values()) {
            var snapshot = BetterLokaClient.mapData().snapshot(continent);
            int held = 0;
            int seats = 0;
            var owners = new java.util.TreeSet<String>();
            for (var territory : snapshot.territories()) {
                if (!territory.neutral()) {
                    held++;
                    if (territory.owner() != null) {
                        owners.add(territory.owner());
                    }
                }
                if (territory.seat()) {
                    seats++;
                }
            }
            BetterLoka.LOGGER.info("DIAG map {}: {} territories, {} held, {} seats, holders={}",
                    continent.displayName(), snapshot.territories().size(), held, seats, owners);
        }
    }

    /** Which Balak hexes carry a bonus, and what the parser made of each. */
    private static void bonusesOnBalak() {
        var snapshot = BetterLokaClient.mapData().snapshot(com.betterloka.map.Continent.BALAK);
        int withBonus = 0;
        for (var territory : snapshot.territories()) {
            if (territory.hasBonus()) {
                withBonus++;
                BetterLoka.LOGGER.info("DIAG bonus #{} ({}): {}", territory.number(),
                        territory.neutral() ? "neutral" : territory.owner(), territory.bonus());
            }
        }
        BetterLoka.LOGGER.info("DIAG Balak bonuses: {} of {} hexes",
                withBonus, snapshot.territories().size());
    }

    /** Presses the map's download button, which is painted rather than a widget. */
    private static void pressDownload() {
        if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
            map.devPressDownload();
        }
    }

    /** How far the whole-continent download has got, and what it has cost. */
    private static void downloadState(String label) {
        var download = BetterLokaClient.terrainDownload();
        var p = download.progress();
        BetterLoka.LOGGER.info("DIAG download {}: {} {}/{} ({}%) fetched={} {} KB running={}",
                label, p.continent() == null ? "-" : p.continent().displayName(),
                p.done(), p.total(), Math.round(p.fraction() * 100), p.fetched(),
                p.bytes() / 1024, p.running());
        if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
            BetterLoka.LOGGER.info("DIAG download note {}: hovered=\"{}\" idle=\"{}\"",
                    label, map.devDownloadNote(true), map.devDownloadNote(false));
        }
    }

    /** Presses the map's + button a few times. */
    private static void zoomIn(int times) {
        if (!(client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map)) {
            return;
        }
        for (int i = 0; i < times; i++) {
            map.devZoom(true);
        }
        BetterLoka.LOGGER.info("DIAG pressed + {} times", times);
    }

    /**
     * Drags the map sideways, the way a hand would, to see the ground move under a fetch.
     *
     * <p>One press, several drag events, one release: a single jump would test the placement but not
     * the thing being claimed, which is what happens between frames while tiles are arriving.
     */
    private static void panAcross(int pixels) {
        Minecraft client = client();
        if (!(client.gui.screen() instanceof com.betterloka.gui.LokaMapScreen map)) {
            return;
        }
        double x = client.getWindow().getGuiScaledWidth() / 2.0;
        double y = client.getWindow().getGuiScaledHeight() / 2.0;
        var input = new net.minecraft.client.input.MouseButtonInfo(
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0);
        map.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y, input), false);
        for (int moved = 4; moved <= pixels; moved += 4) {
            map.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(x + moved, y, input), 4, 0);
        }
        map.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(x + pixels, y, input));
        BetterLoka.LOGGER.info("DIAG panned {} px across the map", pixels);
    }

    /** Switches the map to a named continent by pressing its button. */
    private static void selectContinent(String name) {
        click(client().gui.screen(), name);
    }

    /**
     * Drags the map until a hex the predicate accepts sits under the pointer.
     *
     * <p>The card describes what is hovered, and the pointer cannot be moved: the windowing layer
     * will not warp the pointer into a window without input focus, which a headless X server
     * never grants. So the map is moved instead, through the screen's own press, drag and release.
     */
    private static void bringUnderCursor(java.util.function.Predicate<com.betterloka.map.MapTerritory> match) {
        Minecraft client = client();
        if (!(client.gui.screen() instanceof com.betterloka.gui.LokaMapScreen map)) {
            return;
        }
        int[] point = map.devPointAt(match);
        if (point == null) {
            BetterLoka.LOGGER.info("DIAG no territory matched");
            return;
        }
        double cursorX = client.mouseHandler.getScaledXPos(client.getWindow());
        double cursorY = client.mouseHandler.getScaledYPos(client.getWindow());
        map.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(point[0], point[1],
                new net.minecraft.client.input.MouseButtonInfo(
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
        map.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(cursorX, cursorY,
                new net.minecraft.client.input.MouseButtonInfo(
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)),
                cursorX - point[0], cursorY - point[1]);
        map.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(cursorX, cursorY,
                new net.minecraft.client.input.MouseButtonInfo(
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)));
        BetterLoka.LOGGER.info("DIAG dragged a bonus hex under the pointer");
    }

    /**
     * What the GUI scale is set to, what was asked for, and what the window can actually show.
     *
     * <p>The three differ on a small display: the window caps the scale, exactly as Minecraft's own
     * option does, so a 854x480 test window shows 2 whether 3 or 4 was asked for.
     */
    private static void guiScale(String label) {
        var window = client().getWindow();
        BetterLoka.LOGGER.info(
                "DIAG gui scale {}: option={} screen={} | wanted inv={} hotbar={} | window {}x{}"
                        + " supports up to {}",
                label, client().options.guiScale().get(),
                client().gui.screen() == null ? "none"
                        : client().gui.screen().getClass().getSimpleName(),
                BetterLokaClient.config().inventoryGuiScale(),
                BetterLokaClient.config().hotbarGuiScale(),
                window.getScreenWidth(), window.getScreenHeight(),
                window.calculateScale(4, client().isEnforceUnicode()));
    }

    /** Opens the player's own inventory, which is the screen the inventory scale is for. */
    private static void openInventory() {
        if (client().player != null) {
            client().gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(
                    client().player));
        }
    }

    /** What one frame of the map layer cost: quads issued and time per part. */
    private static void mapFrameCost(String label) {
        BetterLoka.LOGGER.info("DIAG map frame {}: quads={} | terrain and claims {} ms, selection {} ms,"
                        + " icons {} ms",
                label, com.betterloka.gui.LokaMapScreen.devFrameQuads,
                ms(com.betterloka.gui.LokaMapScreen.devTerrainNanos),
                ms(com.betterloka.gui.LokaMapScreen.devSelectionNanos),
                ms(com.betterloka.gui.LokaMapScreen.devIconNanos));
    }

    private static String ms(long nanos) {
        return String.format(java.util.Locale.ROOT, "%.2f", nanos / 1_000_000.0);
    }

    /** Which terrain zoom the map is drawing, and whether its tiles have arrived. */
    private static void terrainState(String label) {
        Screen screen = client().gui.screen();
        if (!(screen instanceof com.betterloka.gui.LokaMapScreen)) {
            BetterLoka.LOGGER.info("DIAG terrain {}: map not open", label);
            return;
        }
        Object bpp = field(screen, "blocksPerPixel");
        double blocks = bpp instanceof Double d ? d : -1;
        double real = com.betterloka.map.MapTerrain.perRealPixel(blocks);
        int level = com.betterloka.map.MapTerrain.levelFor(real);
        // What the old core would have picked, so the two can be compared rather than asserted.
        int wasLevel = com.betterloka.map.MapTerrain.levelFor(blocks);
        var terrain = BetterLokaClient.mapTerrain();
        BetterLoka.LOGGER.info("DIAG terrain {}: gui={} real={} blocks/px (scale {}) -> level {}"
                        + " at {} blocks/px, was level {} | detail {} | base {}",
                label, String.format(java.util.Locale.ROOT, "%.3f", blocks),
                String.format(java.util.Locale.ROOT, "%.3f", real),
                client().getWindow().getGuiScale(), level,
                com.betterloka.map.MapTerrain.blocksPerTile(level) / 128.0, wasLevel,
                terrain.stateOf(level),
                terrain.stateOf(com.betterloka.map.MapTerrain.BASE_LEVEL));
    }

    /** How far the battle archive has been read, and what it says about one player. */
    private static void battleIndex(String label) {
        var index = BetterLokaClient.battleIndex();
        var progress = index.progress();
        BetterLoka.LOGGER.info("DIAG battle index {}: sweeping={} indexed={}/{} ({}%)", label,
                progress.sweeping(), progress.battlesIndexed(), progress.battlesTotal(),
                progress.percent());
    }

    private void startTimer() {
        timerNanos = System.nanoTime();
    }

    private long sinceTimerMillis() {
        return (System.nanoTime() - timerNanos) / 1_000_000;
    }

    /** What the Market screen actually holds, as opposed to what it happens to be drawing. */
    private void marketState(String label) {
        Screen screen = client().gui.screen();
        if (!(screen instanceof LokaMarketScreen market)) {
            BetterLoka.LOGGER.info("DIAG {}: market screen not open (is {})", label,
                    screen == null ? "null" : screen.getClass().getSimpleName());
            return;
        }
        BetterLoka.LOGGER.info("DIAG {} [+{} ms]: {} search={} suggestions={}",
                label, sinceTimerMillis(), market.devState(),
                slot(field(market, "searchSlot")), slot(field(market, "suggestSlot")));
    }

    /**
     * One view's slot: what state it is in and what it holds.
     *
     * <p>The whole question the fix turns on is whether a view's own data is its own, so each slot
     * is read separately rather than through a shared field that no longer exists.
     */
    private static String slot(Object slot) {
        if (slot == null) {
            return "absent";
        }
        Object value = field(slot, "value");
        return field(slot, "state") + "/" + sizeOf(value);
    }

    private void fightState(String label) {
        Screen screen = client().gui.screen();
        if (!(screen instanceof com.betterloka.gui.LokaMapScreen map)) {
            BetterLoka.LOGGER.info("DIAG {}: map not open", label);
            return;
        }
        BetterLoka.LOGGER.info("DIAG {} [+{} ms]: {}", label, sinceTimerMillis(), map.devFightsState());
    }

    /** How much work is sitting in each shared pool — the queue a new screen has to get through. */
    private static void pools(String label) {
        BetterLoka.LOGGER.info("DIAG pools {}: api={} bulk={}", label,
                describe("executor"), describe("bulkExecutor"));
    }

    private static String describe(String fieldName) {
        Object transport = transport();
        if (transport == null) {
            return "?";
        }
        try {
            Field field = transport.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            if (field.get(transport) instanceof ThreadPoolExecutor pool) {
                return "active=" + pool.getActiveCount() + " queued=" + pool.getQueue().size()
                        + " done=" + pool.getCompletedTaskCount();
            }
            return "not a ThreadPoolExecutor";
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "<" + e.getClass().getSimpleName() + ">";
        }
    }

    private static Object transport() {
        try {
            Field field = BetterLokaClient.class.getDeclaredField("transport");
            field.setAccessible(true);
            return field.get(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Where the mod's own threads are stopped, and on what. */
    private static void dumpBetterLokaThreads(String label) {
        BetterLoka.LOGGER.info("DIAG thread dump {}:", label);
        Thread.getAllStackTraces().forEach((thread, stack) -> {
            String name = thread.getName();
            if (!name.startsWith("BetterLoka-") && !name.startsWith("betterloka-")) {
                return;
            }
            String top = "";
            for (StackTraceElement element : stack) {
                // The first frame in the mod's own code says more than the sleep it is sitting in.
                if (element.getClassName().startsWith("com.betterloka")) {
                    top = "  <- " + element;
                    break;
                }
            }
            BetterLoka.LOGGER.info("DIAG   {} {} {}{}", name, thread.getState(),
                    stack.length == 0 ? "" : stack[0], top);
        });
    }

    private static void fps(String label) {
        BetterLoka.LOGGER.info("DIAG fps {}: {}", label, client().getFps());
    }

    private static Object field(Object target, String name) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "<" + e.getClass().getSimpleName() + ">";
        }
    }

    /** How much a slot holds, in one word. Never the value's own toString: a snapshot is enormous. */
    private static String sizeOf(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof List<?> list) {
            return list.size() + " rows";
        }
        if (value instanceof Map<?, ?> map) {
            return map.size() + " entries";
        }
        if (value instanceof Boolean || value instanceof Number || value instanceof Enum<?>) {
            return String.valueOf(value);
        }
        return value.getClass().getSimpleName();
    }

    private static void log(String label) {
        Runtime runtime = Runtime.getRuntime();
        long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        Map<String, Integer> threads = new TreeMap<>();
        int total = 0;
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            total++;
            String name = thread.getName();
            if (name.startsWith("BetterLoka-") || name.startsWith("betterloka-")) {
                threads.merge(name.replaceAll("\\d+$", ""), 1, Integer::sum);
            }
        }
        BetterLoka.LOGGER.info(
                "DIAG {}: modThreads={} allThreads={} heap={} MB httpRequests={} cancelled={}",
                label, threads, total, usedMb, counter("requestCount"), counter("cancelledCount"));
    }

    private static String counter(String method) {
        Object transport = transport();
        if (transport == null) {
            return "?";
        }
        try {
            return String.valueOf(transport.getClass().getMethod(method).invoke(transport));
        } catch (ReflectiveOperationException | RuntimeException e) {
            // A missing counter is not worth failing a diagnostic run over.
            return "?";
        }
    }

    private void tick() {
        if (index >= steps.size()) {
            return;
        }
        if (ticks++ < waits.get(index)) {
            return;
        }
        java.util.function.BooleanSupplier until = untils.get(index);
        if (until != null && ticks < waits.get(index) + untilLimits.get(index) && !holds(until)) {
            return;
        }
        ticks = 0;
        Runnable action = steps.get(index++);
        try {
            action.run();
        } catch (RuntimeException e) {
            BetterLoka.LOGGER.error("DIAG step {} failed", index - 1, e);
        }
    }

    private void step(int wait, Runnable action) {
        waits.add(wait);
        steps.add(action);
        untils.add(null);
        untilLimits.add(0);
    }

    /** Waits until {@code condition} holds, or {@code limit} ticks have gone, then runs nothing. */
    private void await(java.util.function.BooleanSupplier condition, int limit) {
        waits.add(0);
        steps.add(() -> { });
        untils.add(condition);
        untilLimits.add(limit);
    }

    private static boolean holds(java.util.function.BooleanSupplier condition) {
        try {
            return condition.getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void shot(int wait, String name) {
        step(wait, () -> BetterLoka.LOGGER.info("DIAG mark shot-{} {}", name, System.currentTimeMillis()));
        step(0, () -> net.minecraft.client.Screenshot.grab(
                client().gameDirectory, name + ".png", client().gameRenderer.mainRenderTarget(), 1,
                message -> BetterLoka.LOGGER.info("DIAG shot {} -> {}", name, message.getString())));
    }

    // --- the promo video: every module in turn, paced for a screen recording ---

    /**
     * {@code BETTERLOKA_DIAG=video}: walks through the modules slowly enough to be filmed. The pointer
     * is moved by a helper outside the game, which reads the {@code DIAG cursor} lines (the game cannot
     * move the system pointer itself without focus), so the hover states are real; {@code DIAG mark}
     * lines carry the wall clock, for cutting the recording. {@code BETTERLOKA_VIDEO} picks the parts.
     */
    private void videoInput() {
        java.util.Set<String> parts = new java.util.HashSet<>(java.util.Arrays.asList(System.getenv()
                .getOrDefault("BETTERLOKA_VIDEO", "menu,finder,translator,market,map,logger,grinder,helper,calculator,assistant")
                .split(",")));
        int scale = Integer.parseInt(System.getenv().getOrDefault("BETTERLOKA_SCALE", "3"));
        step(2, () -> {
            client().options.guiScale().set(scale);
            client().resizeGui();
            client().gui.toastManager().clear();
            BetterLokaClient.config().setAssistantNoticeAccepted(true);
            server("gamerule send_command_feedback false");
            server("gamerule advance_time false");
            server("gamerule advance_weather false");
            server("time set 6000");
            server("weather clear");
            server("gamemode creative @a");
        });
        step(40, () -> {
            client().gui.toastManager().clear();
            client().gui.hud.getChat().clearMessages(false);
        });
        mark("start");
        if (parts.contains("menu")) {
            videoMenu();
        }
        if (parts.contains("finder")) {
            videoFinder();
        }
        if (parts.contains("translator")) {
            videoTranslator();
        }
        if (parts.contains("market")) {
            videoMarket();
        }
        if (parts.contains("map")) {
            videoMap();
        }
        if (parts.contains("logger")) {
            videoLogger();
        }
        if (parts.contains("grinder")) {
            videoGrinder();
        }
        if (parts.contains("helper")) {
            videoHelper();
        }
        if (parts.contains("calculator")) {
            videoCalculator();
        }
        if (parts.contains("assistant")) {
            videoAssistant();
        }
        if (parts.contains("discord")) {
            videoDiscord();
        }
        if (parts.contains("helperui")) {
            videoHelperUi();
        }
        if (parts.contains("redesign")) {
            videoRedesign();
        }
        mark("end");
        step(20, () -> {
            BetterLoka.LOGGER.info("DIAG video done");
            client().stop();
        });
    }

    private static final String[] MODULES = {"Player Finder", "Translator", "Loka Market", "Town Logger",
            "Loka Grinder", "Loka Map", "Loka Helper", "Loka Calculator", "Loka Assistant"};

    private void videoMenu() {
        openMenu();
        mark("menu");
        step(30, () -> { });
        for (String module : MODULES) {
            glide(() -> buttonCentre(module), 8);
            step(6, () -> { });
        }
        glide(() -> buttonCentre("Player Finder"), 14);
        step(20, () -> { });
        mark("menu-end");
    }

    /** The menu, then the module's own button pressed the way a hand would. */
    private void enter(String module) {
        openMenu();
        step(12, () -> { });
        glide(() -> buttonCentre(module), 12);
        step(8, () -> realClick(module, com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
    }

    private void openMenu() {
        step(1, () -> {
            client().gui.toastManager().clear();
            client().gui.hud.getChat().clearMessages(false);
            client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null));
        });
    }

    private void videoFinder() {
        enter("Player Finder");
        mark("finder");
        step(10, () -> { });
        glide(DevDiagnostics::fieldCentre, 10);
        typeSlowly("haapi", 3);
        step(6, () -> { });
        glide(() -> buttonCentre(tr("betterloka.finder.search")), 8);
        step(4, () -> click(client().gui.screen(), tr("betterloka.finder.search")));
        await(() -> client().gui.screen() instanceof PlayerFinderScreen finder && field(finder, "profile") instanceof com.betterloka.stats.PlayerProfile, 600);
        step(60, () -> { });
        mark("finder-loaded");
        // Over the column of details, right of the stand.
        glide(() -> new int[] {client().gui.screen().width / 2 + 90, client().gui.screen().height / 2 + 30}, 14);
        step(60, () -> { });
        for (int i = 0; i < 14; i++) {
            step(4, () -> {
                var screen = client().gui.screen();
                screen.mouseScrolled(screen.width / 2.0 + 90, screen.height / 2.0 + 30, 0, -1);
            });
        }
        step(50, () -> { });
        for (int i = 0; i < 14; i++) {
            step(2, () -> {
                var screen = client().gui.screen();
                screen.mouseScrolled(screen.width / 2.0 + 90, screen.height / 2.0 + 30, 0, 1);
            });
        }
        glide(() -> buttonCentre(tr("betterloka.finder.tab.month")), 12);
        step(6, () -> {
            if (client().gui.screen() instanceof PlayerFinderScreen finder) {
                finder.devTab(true);
            }
        });
        step(90, () -> { });
        mark("finder-end");
    }

    private void videoTranslator() {
        step(2, () -> {
            cursorAway();
            client().gui.setScreen(null);
            BetterLokaClient.config().setNativeLanguage("en");
            BetterLokaClient.config().setChatLanguage("pl");
            BetterLokaClient.config().setTranslatorAi(true);
        });
        step(20, () -> client().gui.toastManager().clear());
        mark("chat");
        step(10, () -> server("tellraw @a {\"text\":\"[Alliance] Wojtek_PL: idziemy na fighta o 20, kto jest online?\",\"color\":\"aqua\"}"));
        step(24, () -> server("tellraw @a \"Lukas_DE: wir brauchen noch zwei Leute am Tor, schnell!\""));
        step(24, () -> server("tellraw @a \"Mateo: alguien vende pociones de fuerza? pago bien\""));
        step(24, () -> server("tellraw @a \"Rin: anyone up for conquest tonight? we need 3 more on Balak\""));
        step(24, () -> server("tellraw @a {\"text\":\"[Town] Aurelie: quelqu'un a vu le boss Warden aujourd'hui ?\",\"color\":\"green\"}"));
        step(60, () -> { });
        mark("chat-end");
        enter("Translator");
        mark("translator");
        await(() -> {
            String target = BetterLokaClient.config().nativeLanguage();
            for (var line : BetterLokaClient.chatLog().recent(10)) {
                if (!line.hasTranslation(target) && !line.needsNoTranslation(target) && !line.failed()) {
                    return false;
                }
            }
            return true;
        }, 300);
        step(90, () -> { });
        mark("translator-compose");
        glide(DevDiagnostics::fieldCentre, 12);
        step(6, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.TranslatorScreen screen) {
                for (GuiEventListener element : screen.children()) {
                    if (element instanceof EditBox box) {
                        screen.setFocused(box);
                    }
                }
            }
        });
        for (char c : "Anyone want to team up for the fight at 8?".toCharArray()) {
            step(2, () -> client().gui.screen().charTyped(new net.minecraft.client.input.CharacterEvent(c)));
        }
        step(10, () -> client().gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(
                com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0)));
        step(60, () -> { });
        glide(() -> buttonCentre("Copy"), 10);
        step(6, () -> realClick("Copy", com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(50, () -> { });
        glide(() -> buttonNth("Translate to", 1), 12);
        step(6, () -> realClickNth("Translate to", 1, com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(20, () -> { });
        glide(() -> client().gui.screen() instanceof com.betterloka.gui.TranslatorScreen t ? t.devPickerCell("de") : null, 12);
        step(8, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.TranslatorScreen translator) {
                realClickAt(translator.devPickerCell("de"), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            }
        });
        step(80, () -> { });
        mark("translator-end");
    }

    private void videoMarket() {
        enter("Loka Market");
        mark("market");
        await(() -> client().gui.screen() instanceof LokaMarketScreen market && market.devStallCentre("armor") != null
                && BetterLokaClient.market().shown() != null && !BetterLokaClient.market().shown().listings().isEmpty(), 600);
        step(40, () -> { });
        mark("market-square");
        for (String stall : new String[] {"weapons", "brewing", "enchanting", "armor"}) {
            glide(() -> client().gui.screen() instanceof LokaMarketScreen m ? m.devStallCentre(stall) : null, 12);
            step(26, () -> { });
        }
        step(4, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                realClickAt(market.devStallCentre("armor"), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            }
        });
        step(40, () -> { });
        mark("market-stall");
        glide(() -> client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen s ? s.devFilterButton() : null, 12);
        step(6, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                realClickAt(stall.devFilterButton(), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            }
        });
        glide(() -> client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen s ? s.devFilterOption(3) : null, 10);
        step(6, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                realClickAt(stall.devFilterOption(3), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            }
        });
        step(50, () -> { });
        glide(() -> client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen s ? s.devRowWhere(listing -> true) : null, 12);
        step(8, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                realClickAt(stall.devRowWhere(listing -> true), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            }
        });
        step(70, () -> { });
        mark("market-item");
        step(60, () -> { });
        step(2, () -> client().gui.screen().onClose());
        step(2, () -> client().gui.screen().onClose());
        step(10, () -> { });
        glide(() -> buttonCentre(tr("betterloka.market.tab.search")), 10);
        step(6, () -> realClick(tr("betterloka.market.tab.search"), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(10, () -> { });
        glide(DevDiagnostics::fieldCentre, 10);
        typeSlowly("diamond sword", 3);
        step(6, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                market.devSearch("diamond sword");
            }
        });
        step(70, () -> { });
        mark("market-search");
        glide(() -> client().gui.screen() instanceof LokaMarketScreen m ? m.devRowWhere(l -> true) : null, 14);
        step(70, () -> { });
        mark("market-end");
    }

    private void videoMap() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        step(1, () -> com.betterloka.gui.LokaMapScreen.devNoHover = false);
        enter("Loka Map");
        step(4, () -> mapScreen().devSelect(com.betterloka.map.Continent.BALAK));
        step(4, () -> click(client().gui.screen(), "Fit continent"));
        step(160, () -> { });
        mark("map");
        // A few hexes under the pointer: the card says whose each is.
        glide(() -> mapScreen().devPointAt(t -> t.seat()), 16);
        step(50, () -> { });
        glide(() -> mapScreen().devPointAt(t -> t.hasBonus()), 16);
        step(50, () -> { });
        glide(() -> mapScreen().devPointAt(t -> t.owner() == null), 16);
        step(50, () -> { });
        mark("map-vuln");
        glide(() -> mapScreen().devPointAt(t -> t.alliance() != null && !t.neutral() && !t.seat()), 16);
        step(80, () -> { });
        glide(() -> mapScreen().devZoomInButton(), 12);
        for (int i = 0; i < 3; i++) {
            step(10, () -> realClickAt(mapScreen().devZoomInButton(), left));
        }
        step(60, () -> { });
        glide(() -> new int[] {client().gui.screen().width / 2, client().gui.screen().height / 2}, 12);
        step(10, () -> panAcross(80));
        step(60, () -> { });
        mark("map-fights");
        glide(() -> mapScreen().devFightsButton(), 12);
        step(6, () -> realClickAt(mapScreen().devFightsButton(), left));
        step(50, () -> { });
        glide(() -> mapScreen().devFightCard(0), 12);
        step(6, () -> realClickAt(mapScreen().devFightCard(0), left));
        step(100, () -> { });
        for (int i = 0; i < 6; i++) {
            step(8, () -> mapScreen().devScrollFights(-1));
        }
        step(60, () -> { });
        glide(() -> mapScreen().devFightsButton(), 12);
        step(6, () -> realClickAt(mapScreen().devFightsButton(), left));
        mark("map-places");
        step(4, () -> {
            cursorAway();
            mapScreen().devSelect(com.betterloka.map.Continent.KALROS);
        });
        step(4, () -> click(client().gui.screen(), "Fit continent"));
        step(140, () -> { });
        step(2, () -> com.betterloka.gui.LokaMapScreen.devHoverPlace = "witch_hunter");
        step(80, () -> com.betterloka.gui.LokaMapScreen.devHoverPlace = null);
        mark("map-town");
        // The continent's biggest town, found by the search and opened in full.
        glide(DevDiagnostics::fieldCentre, 12);
        step(4, () -> {
            String town = biggestTown(mapScreen().devContinent());
            BetterLoka.LOGGER.info("DIAG video town {}", town);
            videoTown = town == null ? "" : town;
        });
        step(2, () -> {
            EditBox box = firstField();
            if (box != null) {
                mapScreen().setFocused(box);
            }
        });
        for (int i = 1; i <= 12; i++) {
            int length = i;
            step(3, () -> {
                if (length <= videoTown.length()) {
                    mapScreen().charTyped(new net.minecraft.client.input.CharacterEvent(videoTown.charAt(length - 1)));
                }
            });
        }
        step(6, () -> mapScreen().devSearch(videoTown));
        step(70, () -> { });
        glide(() -> buttonCentre(tr("betterloka.map.town_info")), 12);
        step(6, () -> click(client().gui.screen(), tr("betterloka.map.town_info")));
        await(() -> client().gui.screen() instanceof com.betterloka.gui.TownInfoScreen, 100);
        step(120, () -> { });
        mark("map-town-info");
        glide(() -> new int[] {client().gui.screen().width / 2 + 60, client().gui.screen().height / 2}, 12);
        for (int i = 0; i < 12; i++) {
            step(4, () -> {
                var screen = client().gui.screen();
                screen.mouseScrolled(screen.width / 2.0 + 60, screen.height / 2.0, 0, -1);
            });
        }
        step(60, () -> { });
        mark("map-end");
    }

    private static String videoTown = "";

    /** Whoever holds the most territories on the continent. */
    private static String biggestTown(com.betterloka.map.Continent continent) {
        Map<String, Integer> held = new java.util.HashMap<>();
        for (var territory : BetterLokaClient.mapData().snapshot(continent).territories()) {
            if (territory.owner() != null && !territory.neutral()) {
                held.merge(territory.owner(), 1, Integer::sum);
            }
        }
        return held.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    private void videoLogger() {
        enter("Town Logger");
        mark("logger");
        step(20, () -> { });
        glide(() -> buttonCentre(tr("betterloka.town_log.check_now")), 12);
        step(6, () -> click(client().gui.screen(), tr("betterloka.town_log.check_now")));
        step(200, () -> { });
        mark("logger-loaded");
        glide(() -> new int[] {client().gui.screen().width / 2, client().gui.screen().height / 2 + 20}, 12);
        for (int i = 0; i < 8; i++) {
            step(5, () -> scroll(-1));
        }
        step(40, () -> { });
        glide(() -> buttonCentre(tr("betterloka.town_log.tab.unowned")), 12);
        step(6, () -> click(client().gui.screen(), tr("betterloka.town_log.tab.unowned")));
        step(80, () -> { });
        mark("logger-end");
    }

    private void videoGrinder() {
        String nether = "execute in minecraft:the_nether run tp @a ";
        step(2, () -> {
            cursorAway();
            client().gui.setScreen(null);
            var config = BetterLokaClient.config();
            config.setShrineWaypointsEnabled(true);
            for (var kind : com.betterloka.grind.ShrineKind.values()) {
                config.setShrineKindEnabled(kind, true);
            }
            server("gamemode spectator @a");
            server("effect give @a minecraft:night_vision infinite 0 true");
        });
        step(2, () -> server(nether + "1075 183 1172 40 8"));
        step(60, () -> {
            String in = "execute in minecraft:the_nether run ";
            server(in + "fill 1015 172 1132 1105 172 1222 minecraft:netherrack");
            server(in + "fill 1030 172 1150 1060 172 1180 minecraft:crimson_nylium");
            server(in + "fill 1062 172 1196 1090 172 1215 minecraft:soul_sand");
            server(in + "fill 1020 172 1185 1040 172 1200 minecraft:warped_nylium");
            server(in + "fill 1036 173 1188 1044 176 1196 minecraft:nether_bricks hollow");
            server(in + "fill 1038 177 1190 1042 177 1194 minecraft:nether_brick_slab");
            for (int[] p : new int[][] {{1050, 1160}, {1085, 1150}, {1095, 1200}, {1025, 1140}, {1070, 1210}}) {
                server(in + "fill " + p[0] + " 173 " + p[1] + " " + (p[0] + 1) + " 178 " + (p[1] + 1) + " minecraft:blackstone");
                server(in + "setblock " + p[0] + " 179 " + p[1] + " minecraft:glowstone");
            }
            server(in + "fill 1056 172 1188 1060 172 1192 minecraft:magma_block");
        });
        step(240, () -> client().gui.toastManager().clear());
        mark("shrines");
        // A slow turn across the shrines' markers.
        for (int yaw = 40; yaw <= 80; yaw += 1) {
            int at = yaw;
            step(2, () -> server("execute in minecraft:the_nether run tp @a 1075 181 1172 " + at + " 14"));
        }
        step(30, () -> { });
        mark("shrines-on");
        step(2, () -> server(nether + "1040 179 1192 60 14"));
        // What the run brought home, picked up before Start is pressed: counted ten seconds after it.
        step(40, () -> {
            server("give @a minecraft:ghast_tear 6");
            server("give @a minecraft:gunpowder 21");
        });
        step(20, () -> BetterLokaClient.shrines().start(com.betterloka.grind.Shrines.byId("ghast-1")));
        step(60, () -> { });
        enter("Loka Grinder");
        step(10, () -> { });
        glide(() -> buttonCentre(tr("betterloka.grind.tab.shrines")), 12);
        step(6, () -> realClick(tr("betterloka.grind.tab.shrines"), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(10, () -> { });
        mark("grinder");
        step(100, () -> { });
        glide(() -> buttonCentre(tr("betterloka.grind.tab.glowstone")), 12);
        step(6, () -> realClick(tr("betterloka.grind.tab.glowstone"), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(60, () -> { });
        glide(() -> buttonCentre(tr("betterloka.grind.tab.shulker")), 12);
        step(6, () -> realClick(tr("betterloka.grind.tab.shulker"), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(60, () -> { });
        mark("grinder-stats");
        step(2, () -> {
            cursorAway();
            com.betterloka.grind.Shrine shrine = com.betterloka.grind.Shrines.at(1040, 1192);
            if (shrine != null) {
                client().gui.setScreen(new com.betterloka.gui.ShrineStatsScreen(
                        new com.betterloka.gui.LokaGrinderScreen(null), shrine));
            }
        });
        step(100, () -> { });
        mark("grinder-hud");
        step(2, () -> {
            client().gui.setScreen(null);
            BetterLokaClient.grindTimers().shulker().start();
            BetterLokaClient.grindTimers().glowstone().start();
            server(nether + "1075 181 1172 60 14");
        });
        step(110, () -> { });
        step(1, () -> {
            BetterLokaClient.grindTimers().shulker().stop();
            BetterLokaClient.grindTimers().glowstone().stop();
        });
        mark("grinder-end");
    }

    private void videoHelper() {
        step(2, () -> {
            cursorAway();
            client().gui.setScreen(null);
            server("execute in minecraft:overworld run tp @a 0 -60 0 0 0");
            server("gamemode creative @a");
            server("time set 6000");
        });
        step(60, () -> { });
        step(1, () -> {
            for (com.betterloka.helper.ImportantPlaces.Region region : com.betterloka.helper.ImportantPlaces.Region.values()) {
                BetterLokaClient.config().setImportantRegionEnabled(region, false);
            }
        });
        enter("Loka Helper");
        step(4, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                h.devPage("waypoints");
            }
        });
        mark("helper");
        step(30, () -> { });
        // The islands: one hovered, then picked and switched on.
        for (var region : new com.betterloka.helper.ImportantPlaces.Region[] {
                com.betterloka.helper.ImportantPlaces.Region.KALROS, com.betterloka.helper.ImportantPlaces.Region.ALADRA}) {
            glide(() -> client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h ? h.devIslandCentre(region) : null, 14);
            step(14, () -> { });
            step(2, () -> {
                if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                    realClickAt(h.devIslandCentre(region), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                }
            });
            step(30, () -> BetterLokaClient.config().setImportantRegionEnabled(region, true));
            step(30, () -> { });
        }
        mark("helper-pages");
        for (String page : new String[] {"display", "duels"}) {
            step(2, () -> {
                cursorAway();
                if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                    h.devPage(page);
                }
            });
            step(40, () -> { });
            if (page.equals("display")) {
                step(2, () -> BetterLokaClient.config().setCoordsHudEnabled(true));
                step(30, () -> { });
            } else {
                step(40, () -> { });
            }
        }
        mark("helper-coords");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen helper) {
                helper.devSet(true);
            }
            BetterLokaClient.config().setCoordsHudScale(200);
            cursorAway();
        });
        step(10, () -> client().gui.setScreen(null));
        step(80, () -> { });
        mark("helper-important");
        step(2, () -> {
            server("execute at @a run fill ~-13 ~-2 ~-13 ~13 ~5 ~13 minecraft:air");
            server("gamemode creative @a");
            for (com.betterloka.helper.ImportantPlaces.Region region : com.betterloka.helper.ImportantPlaces.Region.values()) {
                BetterLokaClient.config().setImportantRegionEnabled(region, region == com.betterloka.helper.ImportantPlaces.Region.ALADRA);
            }
            server("fill -126 79 54 -114 79 66 minecraft:stone");
            server("tp @a -120 80 60 -40 0");
        });
        step(60, () -> { });
        for (int yaw = -40; yaw <= 60; yaw += 2) {
            int at = yaw;
            step(2, () -> server("tp @a -120 80 60 " + at + " 0"));
        }
        step(40, () -> { });
        mark("helper-gui-scale");
        step(2, () -> server("gamemode survival @a"));
        step(20, () -> {
            server("effect clear @a");
            BetterLokaClient.config().setGuiScaleEnabled(true);
            BetterLokaClient.config().setInventoryGuiScale(4);
        });
        step(10, () -> {
            client().gui.toastManager().clear();
            client().gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client().player));
        });
        step(5, () -> client().gui.toastManager().clear());
        step(20, () -> { });
        step(60, () -> { });
        step(2, () -> {
            client().gui.setScreen(null);
            BetterLokaClient.config().setGuiScaleEnabled(false);
            BetterLokaClient.config().setCoordsHudScale(100);
            BetterLokaClient.config().setCoordsHudEnabled(false);
            for (com.betterloka.helper.ImportantPlaces.Region region : com.betterloka.helper.ImportantPlaces.Region.values()) {
                BetterLokaClient.config().setImportantRegionEnabled(region, false);
            }
            server("gamemode creative @a");
        });
        mark("helper-end");
    }

    private void videoCalculator() {
        com.betterloka.gui.BrewerCalculatorScreen.devSet(false, com.betterloka.brewing.Brewing.Effect.HEALING,
                com.betterloka.brewing.Brewing.Form.SPLASH, com.betterloka.brewing.Brewing.Level.STRONG, "64", "8");
        step(1, () -> {
            com.betterloka.gui.CalculatorTabs.devSet(com.betterloka.gui.CalculatorTabs.Tab.STRENGTH);
            BetterLokaClient.config().setCalculatorTown("");
            com.betterloka.gui.LokaCalculatorScreen.devQuery("");
        });
        enter("Loka Calculator");
        mark("calculator");
        step(60, () -> { });
        glide(DevDiagnostics::fieldCentre, 12);
        step(2, () -> {
            var fights = BetterLokaClient.fights().fights();
            videoTown = fights.isEmpty() ? "Silvermoon" : fights.get(0).attackerName();
            BetterLoka.LOGGER.info("DIAG video calculator town {}", videoTown);
        });
        for (int i = 1; i <= 14; i++) {
            int length = i;
            step(3, () -> {
                if (length <= videoTown.length()) {
                    com.betterloka.gui.LokaCalculatorScreen.devQuery(videoTown.substring(0, length));
                }
            });
        }
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devQuery(videoTown));
        step(160, () -> { });
        mark("calculator-town");
        for (int i = 0; i < 6; i++) {
            step(6, () -> com.betterloka.gui.LokaCalculatorScreen.devScroll(-1));
        }
        step(40, () -> com.betterloka.gui.LokaCalculatorScreen.devPick(2));
        step(50, () -> { });
        mark("calculator-sim");
        step(2, () -> {
            com.betterloka.gui.LokaCalculatorScreen.devScroll(100);
            com.betterloka.gui.LokaCalculatorScreen.devPick(0);
            com.betterloka.gui.LokaCalculatorScreen.devSimulate(0, true);
        });
        for (int i = 0; i < 4; i++) {
            step(14, () -> com.betterloka.gui.LokaCalculatorScreen.devSimulate(1, true));
        }
        step(14, () -> com.betterloka.gui.LokaCalculatorScreen.devSimulate(1, false));
        for (int i = 0; i < 7; i++) {
            step(6, () -> com.betterloka.gui.LokaCalculatorScreen.devScroll(-1));
        }
        step(70, () -> { });
        mark("brewer");
        step(2, () -> {
            com.betterloka.gui.LokaCalculatorScreen.devSimulate(0, true);
            cursorAway();
            com.betterloka.gui.CalculatorTabs.devSet(com.betterloka.gui.CalculatorTabs.Tab.BREWER);
            client().gui.setScreen(com.betterloka.gui.CalculatorTabs.open(null));
        });
        step(80, () -> { });
        for (int i = 0; i < 8; i++) {
            step(5, () -> com.betterloka.gui.BrewerCalculatorScreen.devScroll(-1));
        }
        step(40, () -> com.betterloka.gui.BrewerCalculatorScreen.devSet(true, com.betterloka.brewing.Brewing.Effect.HEALING,
                com.betterloka.brewing.Brewing.Form.SPLASH, com.betterloka.brewing.Brewing.Level.STRONG, "20k", "8"));
        step(80, () -> { });
        mark("calculator-end");
    }

    /** The menu's Discord button: hovered (its tooltip), pressed (the game's link check), at two scales. */
    private void videoDiscord() {
        openMenu();
        step(20, () -> { });
        glide(() -> buttonCentre("Discord"), 12);
        shot(20, "discord-hover");
        step(4, () -> realClick("Discord", com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(10, () -> BetterLoka.LOGGER.info("DIAG discord pressed, screen: {}", client().gui.screen()));
        shot(10, "discord-confirm");
        step(2, () -> {
            cursorAway();
            client().options.guiScale().set(2);
            client().resizeGui();
            client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null));
        });
        shot(20, "discord-menu-2");
        step(2, () -> {
            client().options.guiScale().set(4);
            client().resizeGui();
        });
        shot(20, "discord-menu-4");
    }

    /**
     * Every module in the new window, one picture each: the menu (and a tile hovered), then each screen
     * opened from it with its data in. {@code BETTERLOKA_REDESIGN} narrows it to a few of them.
     */
    private void videoRedesign() {
        java.util.Set<String> only = new java.util.HashSet<>(java.util.Arrays.asList(System.getenv()
                .getOrDefault("BETTERLOKA_REDESIGN", "menu,finder,translator,market,logger,grinder,shrines,map,town,helper,calculator,brewer,assistant,hud")
                .split(",")));
        String tag = "rd" + System.getenv().getOrDefault("BETTERLOKA_SCALE", "3") + "-";
        java.util.function.Supplier<Screen> menu = () -> new com.betterloka.gui.BetterLokaMenuScreen(null);
        if (only.contains("menu")) {
            openMenu();
            step(2, DevDiagnostics::cursorAway);
            shot(30, tag + "menu");
            glide(() -> buttonCentre("Loka Map"), 8);
            shot(12, tag + "menu-hover");
            step(1, DevDiagnostics::cursorAway);
        }
        if (only.contains("finder")) {
            step(1, () -> client().gui.setScreen(new PlayerFinderScreen(menu.get())));
            step(5, () -> {
                if (client().gui.screen() instanceof PlayerFinderScreen finder
                        && field(finder, "nameField") instanceof net.minecraft.client.gui.components.EditBox box) {
                    box.setValue("haapi");
                }
                click(client().gui.screen(), tr("betterloka.finder.search"));
            });
            await(() -> client().gui.screen() instanceof PlayerFinderScreen finder
                    && field(finder, "profile") instanceof com.betterloka.stats.PlayerProfile, 600);
            shot(240, tag + "finder");
            step(2, () -> click(client().gui.screen(), tr("betterloka.finder.tab.month")));
            shot(60, tag + "finder-month");
        }
        if (only.contains("translator")) {
            step(1, () -> client().gui.setScreen(new com.betterloka.gui.TranslatorScreen(menu.get())));
            shot(40, tag + "translator");
        }
        if (only.contains("market")) {
            step(1, () -> client().gui.setScreen(new com.betterloka.gui.LokaMarketScreen(menu.get())));
            await(() -> client().gui.screen() instanceof LokaMarketScreen market && market.devStallCentre("armor") != null
                    && BetterLokaClient.market().shown() != null && !BetterLokaClient.market().shown().listings().isEmpty(), 600);
            shot(40, tag + "market");
            step(2, () -> {
                if (client().gui.screen() instanceof LokaMarketScreen market) {
                    realClickAt(market.devStallCentre("armor"), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                }
            });
            shot(40, tag + "market-stall");
            step(2, () -> {
                if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                    realClickAt(stall.devFilterButton(), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                }
            });
            shot(10, tag + "market-filter");
            step(2, () -> {
                if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                    realClickAt(stall.devFilterOption(3), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                }
            });
            step(20, () -> {
                if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                    realClickAt(stall.devRowWhere(listing -> true), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                }
            });
            step(2, DevDiagnostics::cursorAway);
            shot(50, tag + "market-item");
            step(1, () -> {
                client().gui.setScreen(new com.betterloka.gui.LokaMarketScreen(menu.get(), "diamond sword"));
            });
            step(4, () -> {
                if (client().gui.screen() instanceof LokaMarketScreen market) {
                    market.devSearch("diamond sword");
                }
            });
            shot(80, tag + "market-search");
        }
        if (only.contains("logger")) {
            step(1, () -> client().gui.setScreen(new com.betterloka.gui.TownLoggerScreen(menu.get())));
            shot(80, tag + "logger");
        }
        if (only.contains("grinder")) {
            step(1, () -> client().gui.setScreen(new com.betterloka.gui.LokaGrinderScreen(menu.get())));
            shot(30, tag + "grinder");
        }
        if (only.contains("map")) {
            step(1, () -> client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(menu.get())));
            shot(160, tag + "map");
            step(2, () -> click(client().gui.screen(), tr("betterloka.map.waypoint_list")));
            shot(30, tag + "waypoints");
        }
        if (only.contains("town")) {
            step(1, () -> {
                var map = new com.betterloka.gui.LokaMapScreen(menu.get());
                client().gui.setScreen(map);
            });
            step(120, () -> {
                if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                    map.devSelect(com.betterloka.map.Continent.KALROS);
                }
            });
            step(60, () -> {
                if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                    map.devOpenAnyTown();
                }
            });
            shot(80, tag + "town");
        }
        if (only.contains("vuln")) {
            // A territory of a town in an alliance, one of a town on its own, and a town's screen.
            step(1, () -> {
                com.betterloka.gui.LokaMapScreen.devNoHover = false;
                client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(menu.get()));
            });
            step(120, () -> mapScreen().devSelect(com.betterloka.map.Continent.KALROS));
            step(60, () -> BetterLoka.LOGGER.info("DIAG vuln zone {}", java.time.ZoneId.systemDefault()));
            glide(() -> mapScreen().devPointAt(t -> t.alliance() != null && !t.neutral()), 14);
            shot(30, tag + "vuln-alliance");
            glide(() -> mapScreen().devPointAt(t -> t.alliance() == null && !t.neutral()), 14);
            shot(30, tag + "vuln-town");
            step(2, () -> {
                cursorAway();
                mapScreen().devOpenAnyTown();
            });
            shot(80, tag + "vuln-townscreen");
        }
        if (only.contains("shrines")) {
            step(1, () -> client().gui.setScreen(new com.betterloka.gui.LokaGrinderScreen(menu.get())));
            step(4, () -> click(client().gui.screen(), tr("betterloka.grind.tab.shrines")));
            shot(30, tag + "grinder-shrines");
        }
        if (only.contains("helper")) {
            step(1, () -> client().gui.setScreen(new com.betterloka.gui.LokaHelperScreen(menu.get())));
            step(2, () -> {
                if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                    h.devPage("waypoints");
                }
            });
            shot(30, tag + "helper");
            for (String page : new String[] {"display", "duels"}) {
                step(2, () -> {
                    if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                        h.devPage(page);
                    }
                });
                shot(20, tag + "helper-" + page);
            }
        }
        if (only.contains("calculator")) {
            step(1, () -> {
                com.betterloka.gui.CalculatorTabs.devSet(com.betterloka.gui.CalculatorTabs.Tab.STRENGTH);
                client().gui.setScreen(com.betterloka.gui.CalculatorTabs.open(menu.get()));
            });
            shot(120, tag + "calculator");
        }
        if (only.contains("brewer")) {
            step(1, () -> {
                com.betterloka.gui.CalculatorTabs.devSet(com.betterloka.gui.CalculatorTabs.Tab.BREWER);
                client().gui.setScreen(com.betterloka.gui.CalculatorTabs.open(menu.get()));
            });
            shot(40, tag + "brewer");
        }
        if (only.contains("assistant")) {
            step(1, () -> client().gui.setScreen(new com.betterloka.gui.AssistantScreen(menu.get())));
            shot(40, tag + "assistant");
        }
        if (only.contains("hud")) {
            // The boxes over the world: the coordinates, both timers and a waypoint.
            com.betterloka.map.Waypoint[] demo = new com.betterloka.map.Waypoint[1];
            java.util.Set<com.betterloka.helper.ImportantPlaces.Region> wereOn = new java.util.HashSet<>();
            step(1, () -> {
                client().gui.setScreen(null);
                for (var region : com.betterloka.helper.ImportantPlaces.Region.values()) {
                    if (BetterLokaClient.config().importantRegionEnabled(region)) {
                        wereOn.add(region);
                    }
                    BetterLokaClient.config().setImportantRegionEnabled(region, false);
                }
                BetterLokaClient.config().setCoordsHudEnabled(true);
                BetterLokaClient.grindTimers().shulker().start();
                BetterLokaClient.grindTimers().glowstone().start();
                var player = client().player;
                demo[0] = BetterLokaClient.map().add(new com.betterloka.map.Waypoint("Base", "overworld",
                        player.getX() + 40, player.getY(), player.getZ() + 120, 0x4FC3F7, null));
            });
            shot(60, tag + "hud");
            step(1, () -> {
                BetterLokaClient.map().toggle(demo[0]);
                BetterLokaClient.grindTimers().shulker().stop();
                BetterLokaClient.grindTimers().glowstone().stop();
                BetterLokaClient.config().setCoordsHudEnabled(false);
                for (var region : wereOn) {
                    BetterLokaClient.config().setImportantRegionEnabled(region, true);
                }
            });
        }
        step(1, () -> client().gui.setScreen(null));
    }

    /** The new Loka Helper: the islands hovered and picked, then every section, at two scales. */
    private void videoHelperUi() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        step(1, () -> {
            for (com.betterloka.helper.ImportantPlaces.Region region : com.betterloka.helper.ImportantPlaces.Region.values()) {
                BetterLokaClient.config().setImportantRegionEnabled(region,
                        region == com.betterloka.helper.ImportantPlaces.Region.KALROS
                                || region == com.betterloka.helper.ImportantPlaces.Region.ALADRA);
            }
        });
        enter("Loka Helper");
        mark("helperui");
        step(20, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen helper) {
                helper.devPage("waypoints");
            }
        });
        shot(20, "helperui-waypoints");
        for (var region : new com.betterloka.helper.ImportantPlaces.Region[] {
                com.betterloka.helper.ImportantPlaces.Region.GARAMA, com.betterloka.helper.ImportantPlaces.Region.BALAK,
                com.betterloka.helper.ImportantPlaces.Region.ALADRA}) {
            glide(() -> client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h ? h.devIslandCentre(region) : null, 12);
            shot(8, "helperui-hover-" + region.id());
            step(2, () -> {
                if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                    realClickAt(h.devIslandCentre(region), left);
                }
            });
            shot(14, "helperui-picked-" + region.id());
        }
        for (String page : new String[] {"display", "keys", "duels", "shulkers"}) {
            step(2, () -> {
                cursorAway();
                if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                    h.devPage(page);
                }
            });
            shot(16, "helperui-" + page);
        }
        step(2, () -> {
            client().options.guiScale().set(2);
            client().resizeGui();
            if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                h.devPage("waypoints");
            }
        });
        shot(16, "helperui-scale2");
        step(2, () -> {
            client().options.guiScale().set(4);
            client().resizeGui();
        });
        shot(16, "helperui-scale4");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen h) {
                h.devPage("duels");
            }
        });
        shot(16, "helperui-duels-scale4");
        step(2, () -> {
            client().options.guiScale().set(3);
            client().resizeGui();
        });
        mark("helperui-end");
    }

    private void videoAssistant() {
        String question = "How do I beat the Witch Hunter?";
        enter("Loka Assistant");
        await(() -> BetterLokaClient.assistant().loggedInAs() != null, 200);
        step(20, () -> { });
        mark("assistant");
        glide(DevDiagnostics::fieldCentre, 12);
        typeSlowly(question, 2);
        step(8, () -> com.betterloka.gui.AssistantScreen.devAsk(question));
        step(140, () -> { });
        mark("assistant-answer");
        step(120, () -> { });
        mark("assistant-end");
    }

    private void mark(String name) {
        step(0, () -> BetterLoka.LOGGER.info("DIAG mark {} {}", name, System.currentTimeMillis()));
    }

    /** Moves the pointer to a point of the GUI over {@code ticks}, then waits that long. */
    private void glide(java.util.function.Supplier<int[]> to, int ticks) {
        step(0, () -> {
            int[] point;
            try {
                point = to.get();
            } catch (RuntimeException e) {
                point = null;
            }
            if (point == null) {
                BetterLoka.LOGGER.info("DIAG cursor: nothing to point at");
                return;
            }
            double scale = client().getWindow().getGuiScale();
            BetterLoka.LOGGER.info("DIAG cursor {} {} {}", Math.round(point[0] * scale), Math.round(point[1] * scale), ticks * 50);
        });
        step(ticks + 2, () -> { });
    }

    private static void cursorAway() {
        BetterLoka.LOGGER.info("DIAG cursor away");
    }

    /** Types into the open screen's first text field one letter at a time. */
    private void typeSlowly(String text, int ticksPerLetter) {
        for (int i = 1; i <= text.length(); i++) {
            String part = text.substring(0, i);
            step(ticksPerLetter, () -> {
                EditBox box = firstField();
                if (box != null) {
                    client().gui.screen().setFocused(box);
                    box.setValue(part);
                }
            });
        }
    }

    private static EditBox firstField() {
        Screen screen = client().gui.screen();
        if (screen == null) {
            return null;
        }
        for (GuiEventListener element : screen.children()) {
            if (element instanceof EditBox box && box.isVisible()) {
                return box;
            }
        }
        return null;
    }

    private static int[] fieldCentre() {
        EditBox box = firstField();
        return box == null ? null : new int[] {box.getX() + Math.min(box.getWidth() / 2, 60), box.getY() + box.getHeight() / 2};
    }

    /** Where a slot of the open container screen is, in GUI coordinates. */
    private static int[] slotCentre(int index) {
        if (!(client().gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen)) {
            return null;
        }
        try {
            Field left = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.getDeclaredField("leftPos");
            Field top = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.getDeclaredField("topPos");
            left.setAccessible(true);
            top.setAccessible(true);
            var slot = screen.getMenu().slots.get(index);
            return new int[] {left.getInt(screen) + slot.x + 8, top.getInt(screen) + slot.y + 8};
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static int[] buttonCentre(String label) {
        return buttonNth(label, 0);
    }

    private static int[] buttonNth(String label, int n) {
        Screen screen = client().gui.screen();
        if (screen == null) {
            return null;
        }
        int seen = 0;
        for (GuiEventListener element : screen.children()) {
            if (element instanceof Button widget && widget.getMessage().getString().contains(label) && seen++ == n) {
                return new int[] {widget.getX() + widget.getWidth() / 2, widget.getY() + widget.getHeight() / 2};
            }
        }
        return null;
    }

    // --- the map's controls, pressed the way a hand presses them ---

    /**
     * Clicks, right clicks and the search, each sent through the screen's own mouse and key handlers
     * at a point on screen, with the button numbers Minecraft 26.3 really sends.
     *
     * <p>The rest of this driver presses buttons by calling them directly, which is how the map's
     * clicks came to be broken in a release without one check noticing: nothing went through the
     * code that reads which button was pressed. This does nothing else.
     */
    private void mapInput() {
        step(2, () -> {
            client().options.guiScale().set(3);
            client().resizeGui();
        });
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null)));
        step(100, () -> { });
        step(1, () -> mapCheck("opened"));
        step(2, () -> realClick("Ascalon", com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(60, () -> mapCheck("left click on the Ascalon tab -> continent should be ASCALON"));
        step(2, () -> realClick("Fit continent", com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(20, () -> mapCheck("left click on Fit continent"));
        step(2, () -> realClickAt(mapScreen().devZoomInButton(),
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(20, () -> mapCheck("left click on + -> zoom should drop by 1.25x"));
        step(2, () -> realClickAt(mapScreen().devZoomOutButton(),
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(20, () -> mapCheck("left click on - -> zoom back"));
        step(2, () -> realClickAt(mapScreen().devZoomInButton(),
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT));
        step(20, () -> mapCheck("right click on + -> no zoom, no pin"));
        step(2, () -> realClickAt(new int[] {client().getWindow().getGuiScaledWidth() / 2,
                client().getWindow().getGuiScaledHeight() / 2},
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT));
        step(5, () -> mapCheck("right click on the map -> pin"));
        shot(5, "map-right-click-pin");
        step(2, () -> realClick("Balak", com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(40, () -> mapCheck("left click on the Balak tab -> continent should be BALAK"));
        step(2, () -> realClick("Ascalon", com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        step(40, () -> mapCheck("back to Ascalon"));

        // The search, with the example it was asked for.
        step(2, () -> mapScreen().devSearch("Forest 65"));
        step(1, () -> {
            mapCheck("searched Forest 65, first frame");
            mapFrameCost("search: Forest 65 lit, in flight");
        });
        shot(8, "map-search-forest65-pulse");
        step(60, () -> {
            mapCheck("searched Forest 65, settled");
            mapFrameCost("search: Forest 65 lit, at rest");
        });
        shot(5, "map-search-forest65");
        step(2, () -> mapScreen().devSearch("proxima"));
        step(60, () -> {
            mapCheck("searched proxima (a town)");
            mapFrameCost("search: Proxima's 18 territories lit");
        });
        shot(5, "map-search-town");
        step(2, () -> mapScreen().devSearch("floralys"));
        step(40, () -> mapCheck("searched floralys (Florálys, accent left out)"));
        step(2, () -> mapScreen().devSearch("Forest 9999"));
        step(5, () -> mapCheck("searched Forest 9999 -> not found"));
        shot(5, "map-search-miss");
        step(2, () -> {
            var map = mapScreen();
            map.devSearch("");
            // Typing without Enter: the line under the field says where Enter would go.
            for (char c : "mang".toCharArray()) {
                map.charTyped(new net.minecraft.client.input.CharacterEvent(c));
            }
        });
        step(5, () -> mapCheck("typed 'mang' without Enter"));
        shot(5, "map-search-typing");
        step(2, () -> {
            var map = mapScreen();
            map.devSearch("Forest 65");
        });
        step(40, () -> { });
        // A real left click on another hex: selects it and puts the search's light out.
        step(2, () -> {
            var map = mapScreen();
            int[] point = map.devPointAt(t -> !"65".equals(t.number()));
            realClickAt(point, com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        });
        step(5, () -> mapCheck("left click on another hex -> selected, light out"));
        step(2, () -> client().gui.setScreen(null));
        step(20, () -> BetterLoka.LOGGER.info("DIAG map input checks done"));
    }

    /**
     * The waypoint list, driven through real clicks: opened from the map's bar, a waypoint added
     * from the selection and two from the right-click bubble, then copied and deleted on the list.
     */
    private void waypointInput() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        int right = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
        step(2, () -> {
            client().options.guiScale().set(3);
            client().resizeGui();
            BetterLokaClient.map().clear();
        });
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null)));
        step(100, () -> { });
        step(2, () -> realClick("Ascalon", left));
        step(40, () -> mapScreen().devSearch("Forest 65"));
        step(40, () -> waypointsState("Forest 65 selected on the map"));
        step(2, () -> realClick("Waypoint List", left));
        step(10, () -> waypointsState("list opened from the bar"));
        shot(5, "waypoints-empty");
        step(2, () -> realClick("Add waypoint", left));
        step(5, () -> waypointsState("pressed Add waypoint: Forest 65"));
        step(2, () -> realClick("Back", left));
        step(10, () -> waypointsState("back on the map"));
        step(2, () -> realClickAt(new int[] {client().getWindow().getGuiScaledWidth() / 2 + 40,
                client().getWindow().getGuiScaledHeight() / 2 - 30}, right));
        step(5, () -> realClickAt(mapScreen().devPinWaypointButton(), left));
        step(5, () -> waypointsState("bubble Waypoint pressed"));
        shot(3, "map-pin-waypoint");
        step(2, () -> realClickAt(mapScreen().devPinWaypointButton(), left));
        step(5, () -> waypointsState("bubble Waypoint pressed again -> no duplicate"));
        step(2, () -> realClick("Kalros", left));
        step(60, () -> realClickAt(new int[] {client().getWindow().getGuiScaledWidth() / 2,
                client().getWindow().getGuiScaledHeight() / 2}, right));
        step(5, () -> realClickAt(mapScreen().devPinWaypointButton(), left));
        step(5, () -> waypointsState("a Kalros waypoint added"));
        step(2, () -> realClick("Waypoint List", left));
        step(10, () -> waypointsState("list with waypoints"));
        shot(5, "waypoints-list");
        step(2, () -> realClickAt(listAction(0), left));
        step(3, () -> waypointsState("Copy pressed on the first card"));
        shot(2, "waypoints-copied");
        step(2, () -> realClickAt(listAction(1), left));
        step(3, () -> waypointsState("Delete pressed once -> armed, nothing deleted"));
        shot(2, "waypoints-confirm");
        step(2, () -> realClickAt(listAction(1), left));
        step(5, () -> waypointsState("Delete pressed again -> deleted"));
        shot(5, "waypoints-after-delete");
        step(2, () -> client().gui.setScreen(null));
        step(20, () -> BetterLoka.LOGGER.info("DIAG waypoint checks done"));
    }

    /**
     * The Nether shrines in a real Nether: markers seen from outside, a shrine's ground walked onto,
     * purge lines sent by the server itself — one the location has to resolve, one that names its
     * shrine, one nobody can place, one learned at a shrine — then the switches and the tab.
     */
    private void shrineInput() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        String nether = "execute in minecraft:the_nether run tp @a ";
        step(2, () -> {
            client().options.guiScale().set(3);
            client().resizeGui();
            var config = BetterLokaClient.config();
            config.setShrineWaypointsEnabled(true);
            for (var kind : com.betterloka.grind.ShrineKind.values()) {
                config.setShrineKindEnabled(kind, true);
            }
        });
        step(2, () -> server("gamemode spectator @a"));
        step(20, () -> shrineState("still in the overworld"));
        // Outside every shrine, looking towards Ghast Shrine 1 with the others beyond it.
        step(2, () -> server(nether + "1075 183 1172 60 8"));
        step(200, () -> shrineState("in the Nether, outside every shrine"));
        shot(5, "shrines-markers");
        // Onto Ghast Shrine 1 while it is ready: it activates and the other markers step aside.
        step(2, () -> server(nether + "1040 180 1192 60 8"));
        step(10, () -> shrineState("on Ghast Shrine 1's ground"));
        shot(2, "shrines-activated");
        // The fight's drops, as the inventory sees them.
        step(2, () -> {
            server("give @a minecraft:ghast_tear 3");
            server("give @a minecraft:gunpowder 7");
            server("give @a minecraft:cobblestone 5");
        });
        // The server's purge line on its own starts nothing: only the player's Start does.
        step(40, () -> server("tellraw @a {\"text\":\"Ghast Shrine was purged!\",\"color\":\"gold\"}"));
        step(5, () -> shrineState("'Ghast Shrine was purged!' on Ghast Shrine 1 -> still Ready, still activated"));
        step(2, () -> BetterLokaClient.shrines().start(com.betterloka.grind.Shrines.byId("ghast-1")));
        step(5, () -> shrineState("Start pressed for Ghast Shrine 1"));
        shot(2, "shrines-started");
        step(2, () -> server("give @a minecraft:ghast_tear 1"));
        step(260, () -> shrineState("13 s after Start: the run should be counted"));
        step(2, () -> server(nether + "1075 183 1172 60 8"));
        step(60, () -> BetterLokaClient.config().setShrineKindEnabled(com.betterloka.grind.ShrineKind.GHAST, false));
        shot(5, "shrines-no-ghasts");
        step(2, () -> BetterLokaClient.config().setShrineKindEnabled(com.betterloka.grind.ShrineKind.GHAST, true));
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaGrinderScreen(null)));
        step(5, () -> realClick("Shrines", left));
        step(10, () -> shrineState("Shrines Grinder tab open"));
        shot(5, "shrines-tab");
        // The Statistics button on Ghast Shrine 1's row, pressed like a person would.
        step(2, () -> realClickAt(grinderAction(0), left));
        step(10, () -> BetterLoka.LOGGER.info("DIAG shrines statistics screen: {}",
                client().gui.screen() == null ? "none" : client().gui.screen().getClass().getSimpleName()));
        shot(5, "shrines-stats");
        step(2, () -> client().gui.screen().onClose());
        // A one minute timer, started by hand on Ghast Shrine 2, and the notice in the overworld.
        step(5, () -> {
            BetterLokaClient.config().setShrineCooldownMinutes(1);
            // Lays the open screen out again, so its timer button shows the new length.
            client().resizeGui();
        });
        step(5, () -> realClickAt(grinderAction(3), left));
        step(5, () -> shrineState("Start on Ghast Shrine 2 with a 1 minute timer"));
        shot(5, "shrines-tab-started");
        step(2, () -> client().gui.setScreen(null));
        step(2, () -> server("execute in minecraft:overworld run tp @a 0 100 0"));
        step(1260, () -> shrineState("a minute later, in the overworld"));
        shot(5, "shrines-restart-chat");
        step(2, () -> BetterLokaClient.config().setShrineCooldownMinutes(20));
        step(20, () -> BetterLoka.LOGGER.info("DIAG shrine checks done"));
    }

    /**
     * The Translator with real chat in it: lines in Polish, German and English, town and alliance
     * chat by colour, a line of bare numbers, sent by the server as Loka sends its chat. Then the
     * language picker, and the writing section with its own language and the copy.
     */
    private void translatorInput() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        step(2, () -> {
            client().options.guiScale().set(3);
            client().resizeGui();
            BetterLokaClient.config().setNativeLanguage("pl");
            BetterLokaClient.config().setChatLanguage("en");
        });
        step(5, () -> {
            server("tellraw @a \"Kxrma: anyone up for conquest tonight? we need 3 more on Balak\"");
            server("tellraw @a {\"text\":\"Ghuraa: wir brauchen noch zwei Leute am Tor, schnell!\",\"color\":\"green\"}");
            server("tellraw @a {\"text\":\"[Alliance] Rezorie: idziemy na fighta o 20, kto jest online?\",\"color\":\"aqua\"}");
            server("tellraw @a \"Duelist_77: 1234 64 -560\"");
            server("tellraw @a \"Nemo: ¿alguien vende pociones de fuerza? pago bien\"");
        });
        step(40, () -> BetterLoka.LOGGER.info("DIAG translator lines captured: {}", BetterLokaClient.chatLog().size()));
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.TranslatorScreen(null)));
        step(80, () -> translatorState("opened, chat into Polish"));
        shot(5, "translator-chat");
        step(2, () -> realClick("Translate to", left));
        shot(5, "translator-picker");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.TranslatorScreen translator) {
                realClickAt(translator.devPickerCell("en"), left);
            }
        });
        step(80, () -> translatorState("picked English for chat"));
        shot(5, "translator-english");
        step(2, () -> {
            var screen = client().gui.screen();
            for (char c : "siema, ktos chetny na fighta o 20?".toCharArray()) {
                screen.charTyped(new net.minecraft.client.input.CharacterEvent(c));
            }
            screen.keyPressed(new net.minecraft.client.input.KeyEvent(
                    com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
        });
        step(40, () -> translatorState("typed a Polish line and pressed Enter"));
        step(2, () -> realClick("Copy", left));
        step(5, () -> translatorState("pressed Copy"));
        shot(5, "translator-compose");
        // The writing section's own language: the second "Translate to" button.
        step(2, () -> realClickNth("Translate to", 1, left));
        step(5, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.TranslatorScreen translator) {
                realClickAt(translator.devPickerCell("de"), left);
            }
        });
        step(40, () -> translatorState("writing section switched to German"));
        shot(5, "translator-german");
        step(2, () -> {
            BetterLokaClient.config().setNativeLanguage("pl");
            BetterLokaClient.config().setChatLanguage("en");
            client().gui.setScreen(null);
        });
        step(20, () -> BetterLoka.LOGGER.info("DIAG translator checks done"));
    }

    // --- Loka Helper: coordinates, and the warmed-up screens ---

    private void helperInput() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        step(2, () -> {
            client().options.guiScale().set(3);
            client().resizeGui();
        });
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaHelperScreen(null)));
        shot(10, "helper-default");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaHelperScreen helper) {
                helper.devSet(true);
            }
        });
        shot(5, "helper-on");
        step(2, () -> client().gui.setScreen(null));
        step(2, () -> server("time set noon"));
        shot(10, "coords-hud");
        // P, pressed the way the keyboard would.
        step(2, () -> net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(com.mojang.blaze3d.platform.InputConstants.KEY_P)));
        step(5, () -> BetterLoka.LOGGER.info("DIAG after P: screen={}", client().gui.screen() == null ? "none"
                : client().gui.screen().getClass().getSimpleName()));
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.CoordsHudPositionScreen screen) {
                int[] box = screen.devBox();
                var info = new net.minecraft.client.input.MouseButtonInfo(left, 0);
                int targetX = client().getWindow().getGuiScaledWidth() - 60;
                int targetY = client().getWindow().getGuiScaledHeight() - 40;
                screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(box[0], box[1], info), false);
                screen.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(targetX, targetY, info),
                        targetX - box[0], targetY - box[1]);
                screen.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(targetX, targetY, info));
            }
        });
        shot(5, "coords-position");
        step(2, () -> client().gui.screen().onClose());
        step(5, () -> BetterLoka.LOGGER.info("DIAG coords saved at {}, {}", BetterLokaClient.config().coordsHudX(),
                BetterLokaClient.config().coordsHudY()));
        shot(5, "coords-moved");
        step(2, () -> BetterLokaClient.config().setCoordsHudPosition(0, 0));
        // The market and ranked ladders, warmed up behind the game: how long before they are ready.
        step(400, () -> {
            var market = BetterLokaClient.market();
            var shown = market.shown();
            BetterLoka.LOGGER.info("DIAG warm-up after 20 s: market shown={} offers, refreshing={}",
                    shown == null ? -1 : shown.listings().size(), market.refreshing());
        });
        step(2, () -> client().gui.setScreen(new LokaMarketScreen(null)));
        shot(5, "market-instant");
        step(2, () -> client().gui.setScreen(new PlayerFinderScreen(null)));
        step(2, () -> {
            type(client().gui.screen(), "haapi");
            click(client().gui.screen(), "Search");
        });
        step(1, this::startTimer);
        step(40, () -> BetterLoka.LOGGER.info("DIAG finder 2 s after search: profile={} best loading={}",
                field(client().gui.screen(), "profile") != null, field(client().gui.screen(), "arenaHistoryLoading")));
        shot(2, "finder-2s");
        step(100, () -> BetterLoka.LOGGER.info("DIAG finder 7 s after search: current={} best={}",
                field(client().gui.screen(), "arenaCurrent"), field(client().gui.screen(), "arenaBest")));
        shot(2, "finder-7s");
        step(2, () -> {
            BetterLoka.LOGGER.info("DIAG helper checks done");
            client().stop();
        });
    }

    // --- 0.42: Lore Creator, the ping switch, Garama's boss ---

    /**
     * 0.43: Loka Assistant against a local assistant server in demo mode (canned answers from its
     * knowledge base, no API key): the first-run panels, a chat, rating, teaching and approving.
     */
    private void v43Input() {
        // Questions in the game's language (known only once the game is up); for the README
        // (English) the wrong-answer step is left out.
        java.util.function.BooleanSupplier polish = () -> client().options.languageCode.startsWith("pl");
        java.util.function.Supplier<String> known = () -> polish.getAsBoolean() ? "Gdzie jest boss Warden?" : "Where is the Warden boss?";
        java.util.function.Supplier<String> unknown = () -> polish.getAsBoolean() ? "Ile kosztuje założenie townu?" : "When is the Festival of Flame?";
        java.util.function.Supplier<String> teach = () -> polish.getAsBoolean()
                ? "Town zakłada się w Aladrze przy Town Portalu (-145 67 21). Koszt podaje strona Loki w zakładce Towns."
                : "Festival of Flame 2026 is announced on lokamc.com/news, with its dates and rewards.";
        step(2, () -> {
            client().options.guiScale().set(2);
            client().resizeGui();
            client().gui.toastManager().clear();
            BetterLokaClient.config().setAssistantNoticeAccepted(false);
        });
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null)));
        shot(10, "v43-menu");
        step(2, () -> BetterLoka.LOGGER.info("DIAG v43 assistant server {}", com.betterloka.assistant.AssistantClient.server(System.getenv())));
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.AssistantScreen(null)));
        shot(10, "v43-notice");
        step(2, com.betterloka.gui.AssistantScreen::devAccept);
        step(60, () -> BetterLoka.LOGGER.info("DIAG v43 logged in as {} (admin {}, left {})",
                BetterLokaClient.assistant().loggedInAs(), BetterLokaClient.assistant().admin(),
                BetterLokaClient.assistant().questionsLeft()));
        shot(5, "v43-welcome");
        step(2, () -> com.betterloka.gui.AssistantScreen.devAsk(known.get()));
        shot(1, "v43-thinking");
        step(60, () -> { });
        shot(2, "v43-answer");
        step(2, () -> com.betterloka.gui.AssistantScreen.devAsk(unknown.get()));
        step(60, () -> { });
        shot(2, "v43-unknown");
        step(2, () -> {
            if (polish.getAsBoolean()) {
                com.betterloka.gui.AssistantScreen.devRate(0, false);
            }
        });
        step(40, () -> { });
        shot(2, "v43-rated");
        step(2, () -> com.betterloka.gui.AssistantScreen.devTab("HELP"));
        step(40, () -> { });
        shot(2, "v43-help");
        step(2, () -> {
            com.betterloka.gui.AssistantScreen.devSelectOpen(unknown.get().substring(0, 12));
            com.betterloka.gui.AssistantScreen.devWriteAnswer(teach.get());
        });
        shot(5, "v43-help-writing");
        step(2, com.betterloka.gui.AssistantScreen::devPropose);
        step(40, () -> { });
        shot(2, "v43-help-sent");
        // Approving happens on Discord now; the game only sends the answer in.
        step(2, () -> com.betterloka.gui.AssistantScreen.devTab("ASK"));
        step(10, () -> { });
        shot(2, "v43-ask-after");
        step(2, () -> {
            BetterLoka.LOGGER.info("DIAG v43 checks done");
            client().stop();
        });
    }

    /**
     * 0.46: Loka Calculator for a real alliance with Loka's latest fights staged as declared (see
     * {@link #stagedFights}), then the same stakes on the map's fights panel.
     */
    private void v46Input() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        String town = System.getenv().getOrDefault("BETTERLOKA_CALC_TOWN", "Silvermoon");
        step(2, () -> {
            client().options.guiScale().set(2);
            client().resizeGui();
            client().gui.toastManager().clear();
            BetterLokaClient.config().setCalculatorTown("");
        });
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null)));
        shot(10, "v46-menu");
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaCalculatorScreen(null)));
        step(160, () -> BetterLoka.LOGGER.info("DIAG v46 opened: {}", com.betterloka.gui.LokaCalculatorScreen.devState()));
        shot(2, "v46-empty");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devQuery("zzz"));
        shot(10, "v46-no-match");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devQuery("s"));
        shot(10, "v46-suggestions");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devQuery(town));
        step(200, () -> BetterLoka.LOGGER.info("DIAG v46 town: {}", com.betterloka.gui.LokaCalculatorScreen.devState()));
        shot(2, "v46-town");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devScroll(-6));
        shot(5, "v46-town-table");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devPick(2));
        step(5, () -> BetterLoka.LOGGER.info("DIAG v46 picked: {}", com.betterloka.gui.LokaCalculatorScreen.devState()));
        shot(5, "v46-picked");
        // 0.47: the simulation — five wins over the side above, one fight Loka would not allow, one loss.
        step(2, () -> {
            com.betterloka.gui.LokaCalculatorScreen.devScroll(100);
            com.betterloka.gui.LokaCalculatorScreen.devPick(0);
            com.betterloka.gui.LokaCalculatorScreen.devSimulate(0, true);
        });
        shot(5, "v47-sim-empty");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devSimulate(5, true));
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devPick(2));
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devSimulate(1, true));
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devPick(0));
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devSimulate(1, false));
        step(5, () -> BetterLoka.LOGGER.info("DIAG v47 simulated: {}", com.betterloka.gui.LokaCalculatorScreen.devState()));
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devScroll(-7));
        shot(5, "v47-sim");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devScroll(-6));
        shot(5, "v47-sim-2");
        step(2, () -> {
            com.betterloka.gui.LokaCalculatorScreen.devSimulate(0, true);
            com.betterloka.gui.LokaCalculatorScreen.devScroll(100);
        });
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devBalak(true));
        step(10, () -> BetterLoka.LOGGER.info("DIAG v46 balak: {}", com.betterloka.gui.LokaCalculatorScreen.devState()));
        shot(5, "v46-balak");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devBalak(false));
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devQuery("Pantheon"));
        step(120, () -> BetterLoka.LOGGER.info("DIAG v46 lone town: {}", com.betterloka.gui.LokaCalculatorScreen.devState()));
        shot(2, "v46-lone-town");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devQuery(town));
        step(2, () -> {
            com.betterloka.gui.LokaMapScreen.devNoHover = true;
            client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null));
        });
        step(140, () -> fightState("map open"));
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                realClickAt(map.devFightsButton(), left);
            }
        });
        step(40, () -> fightState("panel open"));
        shot(5, "v46-fights-list");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                realClickAt(map.devFightCard(0), left);
            }
        });
        step(80, () -> fightState("first fight opened"));
        shot(5, "v46-fight-detail");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                map.devScrollFights(-9);
            }
        });
        shot(5, "v46-fight-detail-scrolled");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                map.devOpenFight(BetterLokaClient.fights().fights().get(Math.min(1, BetterLokaClient.fights().fights().size() - 1)).id());
            }
        });
        step(80, () -> fightState("second fight opened"));
        shot(5, "v46-fight-detail-2");
        step(2, () -> {
            BetterLoka.LOGGER.info("DIAG v46 checks done");
            client().stop();
        });
    }

    /**
     * The zoom buttons pressed thirty times in a row, then another continent: how long until its
     * ground is drawn. {@code BETTERLOKA_TILES_FIFO=1} runs the old first-in, first-out tile queue.
     */
    private void zoomSpamInput() {
        com.betterloka.map.MapTerrain.devFirstInFirstOut = "1".equals(System.getenv("BETTERLOKA_TILES_FIFO"));
        step(2, () -> {
            client().options.guiScale().set(2);
            client().resizeGui();
            client().gui.toastManager().clear();
        });
        step(2, () -> {
            com.betterloka.gui.LokaMapScreen.devNoHover = true;
            client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null));
        });
        step(5, () -> mapScreen().devSelect(com.betterloka.map.Continent.KALROS));
        step(120, () -> BetterLoka.LOGGER.info("DIAG zoomspam fifo={} before: {}",
                com.betterloka.map.MapTerrain.devFirstInFirstOut, mapScreen().devTerrainState()));
        for (int i = 0; i < 14; i++) {
            step(1, () -> mapScreen().devZoom(true));
        }
        for (int i = 0; i < 14; i++) {
            step(1, () -> mapScreen().devZoom(false));
        }
        for (int i = 0; i < 8; i++) {
            step(1, () -> mapScreen().devZoom(true));
        }
        step(1, () -> BetterLoka.LOGGER.info("DIAG zoomspam after spam: {}", mapScreen().devTerrainState()));
        step(1, () -> {
            startTimer();
            mapScreen().devSelect(com.betterloka.map.Continent.GARAMA);
        });
        for (int i = 1; i <= 24; i++) {
            int at = i;
            step(10, () -> BetterLoka.LOGGER.info("DIAG zoomspam +{} ms: {}", sinceTimerMillis(), mapScreen().devTerrainState()));
            if (at == 4) {
                shot(1, "zoomspam-2s");
            }
        }
        shot(2, "zoomspam-end");
        step(2, () -> {
            BetterLoka.LOGGER.info("DIAG zoomspam checks done");
            client().stop();
        });
    }

    /**
     * Duels: Loka Helper's new section (scrolled when the screen is short), "Match Ready!" answered
     * by nobody, and a fight against a dummy with a real sword — swings, hits, sweeps, a jump crit
     * and a miss — so the server's own packets go through the hooks, then the summary in chat.
     */
    // --- 0.67: Slot Lock, Duels Bind, the leaderboards and the colours ---

    private static void scale(int scale) {
        client().options.guiScale().set(scale);
        client().resizeGui();
        client().gui.toastManager().clear();
    }

    private static void check(String what, boolean ok) {
        BetterLoka.LOGGER.info("DIAG check {} {}", ok ? "OK  " : "FAIL", what);
    }

    private static net.minecraft.world.item.ItemStack inv(int slot) {
        return client().player.getInventory().getItem(slot);
    }

    /** What the server thinks is there, which is what counts. */
    private static net.minecraft.world.item.ItemStack serverInv(int slot) {
        return client().getSingleplayerServer().getPlayerList().getPlayers().getFirst().getInventory().getItem(slot);
    }

    private static int menuSlot(int inventorySlot) {
        for (net.minecraft.world.inventory.Slot slot : client().player.containerMenu.slots) {
            if (slot.container instanceof net.minecraft.world.entity.player.Inventory && slot.getContainerSlot() == inventorySlot) {
                return slot.index;
            }
        }
        return -1;
    }

    private static void clickSlot(int slot, int button, net.minecraft.world.inventory.ContainerInput input) {
        client().gameMode.handleContainerInput(client().player.containerMenu.containerId, slot, button, input, client().player);
    }

    private static void press(int key) {
        net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(key));
    }

    // --- 0.70: the minimap, the map's key and the player on it ---

    private static String mapView;

    private static String openMapView() {
        return client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map ? map.devView() : "no map open";
    }

    private void minimapInput() {
        int m = com.mojang.blaze3d.platform.InputConstants.KEY_M;
        int n = com.mojang.blaze3d.platform.InputConstants.KEY_N;
        int in = com.mojang.blaze3d.platform.InputConstants.KEY_EQUALS;
        int out = com.mojang.blaze3d.platform.InputConstants.KEY_MINUS;
        step(2, () -> {
            scale(3);
            BetterLokaClient.config().setMinimapEnabled(true);
            BetterLokaClient.config().setMinimapZoom(4);
            BetterLokaClient.map().clear();
            // Garama's own spawn makes the test world pass for Garama.
            server("setworldspawn 4382 -60 2097");
            server("tp @a 4382 -60 2097 60 0");
        });
        shot(160, "minimap");
        step(2, () -> press(in));
        step(2, () -> press(in));
        shot(60, "minimap-in");
        for (int i = 0; i < 6; i++) {
            step(3, () -> press(out));
        }
        step(2, () -> {
            BetterLokaClient.config().setCoordsHudEnabled(true);
            BetterLokaClient.config().setCoordsHudPosition(0, 0);
            BetterLokaClient.map().add(new com.betterloka.map.Waypoint("far", "south", 900, 64, 5000, 0xFF55FF, null));
        });
        shot(80, "minimap-out-coords");
        step(2, () -> check("the zoom is kept: " + BetterLokaClient.config().minimapZoom(), BetterLokaClient.config().minimapZoom() > 6));
        step(2, () -> press(n));
        step(3, () -> check("hidden by its key", !BetterLokaClient.config().minimapEnabled()));
        shot(6, "minimap-hidden");
        step(2, () -> press(n));
        step(3, () -> check("shown by its key", BetterLokaClient.config().minimapEnabled()));

        step(2, () -> press(m));
        shot(100, "map-key-first");
        step(2, () -> check("opens where the player is: " + openMapView(), openMapView().startsWith("GARAMA")));
        step(2, () -> realClickAt(((com.betterloka.gui.LokaMapScreen) client().gui.screen()).devMeButton(), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        shot(60, "map-key-me");
        step(2, () -> ((com.betterloka.gui.LokaMapScreen) client().gui.screen()).devSelect(com.betterloka.map.Continent.KALROS));
        step(40, () -> ((com.betterloka.gui.LokaMapScreen) client().gui.screen()).devSearch("74"));
        step(60, () -> ((com.betterloka.gui.LokaMapScreen) client().gui.screen()).devZoom(false));
        shot(40, "map-key-moved");
        step(2, () -> {
            mapView = openMapView();
            realKey(m);
        });
        step(3, () -> check("its key closes it", client().gui.screen() == null));
        step(20, () -> press(m));
        step(2, () -> check("and opens it the same: " + mapView + " / " + openMapView(), openMapView().equals(mapView)));
        shot(1, "map-key-again");
        step(20, () -> realClickAt(((com.betterloka.gui.LokaMapScreen) client().gui.screen()).devMeButton(), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        shot(60, "map-key-me-from-kalros");
        step(2, () -> check("and goes to the player from another continent: " + openMapView(), openMapView().startsWith("GARAMA 438")));
        step(2, () -> {
            var helper = new com.betterloka.gui.LokaHelperScreen(null);
            client().gui.setScreen(helper);
            helper.devPage("display");
        });
        shot(20, "helper-minimap");
        step(2, () -> {
            client().gui.setScreen(null);
            BetterLokaClient.config().setMinimapSize(160);
            scale(2);
            server("tp @a 3524 -60 3209 200 0");
        });
        shot(80, "minimap-large");
        step(2, () -> {
            BetterLokaClient.config().setMinimapSize(100);
            BetterLokaClient.config().setCoordsHudEnabled(false);
            BetterLokaClient.map().clear();
        });
    }

    /** A key pressed on the open screen, as the keyboard would. */
    private static void realKey(int key) {
        client().gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(key, 0, 0));
    }

    // --- 0.70: the fallen towns and their tiles ---

    private void townsInput() {
        step(2, () -> {
            scale(3);
            client().gui.setScreen(new com.betterloka.gui.TownLoggerScreen(null));
        });
        step(1200, () -> { });
        shot(400, "towns");
        step(2, () -> BetterLokaClient.townLogger().fallen().forEach(town -> BetterLoka.LOGGER.info("DIAG board fallen {}", town)));
        step(2, () -> check("every fallen town has a tile", !BetterLokaClient.townLogger().fallen().isEmpty()
                && BetterLokaClient.townLogger().fallen().stream().allMatch(town -> town.tiles().stream().anyMatch(com.betterloka.towns.FallenTown.Tile::placed))));
        step(2, () -> realClickAt(((com.betterloka.gui.TownLoggerScreen) client().gui.screen()).devSpot(1), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        shot(160, "towns-tile");
        step(2, () -> check("the map is on the tile: " + openMapView(), openMapView().contains("fallen=Aperture")));
        step(2, () -> realKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE));
        step(5, () -> check("and goes back", client().gui.screen() instanceof com.betterloka.gui.TownLoggerScreen));
        step(5, () -> realClickAt(((com.betterloka.gui.TownLoggerScreen) client().gui.screen()).devSpot(2), com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT));
        shot(160, "towns-many");
        step(2, () -> check("all its tiles: " + openMapView(), openMapView().contains("selected=null")));
        step(2, () -> {
            scale(4);
            client().gui.setScreen(new com.betterloka.gui.TownLoggerScreen(null));
        });
        shot(20, "towns-scale4");
    }

    // --- 0.70: the numbers over players' heads, in the jar that has them ---

    private void tagsInput() {
        step(2, () -> {
            scale(3);
            server("tp @a 0 -60 0 0 0");
            client().gui.setScreen(new com.betterloka.gui.PlayerFinderScreen(null));
        });
        shot(20, "tags-finder");
        for (String name : new String[]{"K/D", "ELO", "Ping"}) {
            step(3, () -> client().gui.screen().children().stream()
                    .filter(net.minecraft.client.gui.components.Button.class::isInstance).map(net.minecraft.client.gui.components.Button.class::cast)
                    .filter(button -> button.getMessage().getString().startsWith(name) && button.getMessage().getString().endsWith("OFF"))
                    .forEach(button -> realClickAt(new int[]{button.getX() + 5, button.getY() + 5}, com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT)));
        }
        step(3, () -> type(client().gui.screen(), "haapi"));
        step(3, () -> click(client().gui.screen(), "Search"));
        shot(200, "tags-finder-on");
        step(2, () -> {
            client().gui.setScreen(null);
            fakePlayer("haapi", 47, 1);
            fakePlayer("Rezorie", 210, -1);
        });
        shot(120, "tags-world");
    }

    /** Another player standing in front of the camera, known to the player list with the ping given. */
    private static void fakePlayer(String name, int ping, double side) {
        try {
            var profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(name.getBytes()), name);
            var info = new net.minecraft.client.multiplayer.PlayerInfo(profile, false);
            var latency = info.getClass().getDeclaredField("latency");
            latency.setAccessible(true);
            latency.setInt(info, ping);
            var map = net.minecraft.client.multiplayer.ClientPacketListener.class.getDeclaredField("playerInfoMap");
            map.setAccessible(true);
            @SuppressWarnings("unchecked")
            var players = (java.util.Map<java.util.UUID, net.minecraft.client.multiplayer.PlayerInfo>) map.get(client().getConnection());
            players.put(profile.id(), info);
            var player = new net.minecraft.client.player.RemotePlayer(client().level, profile);
            player.setPos(client().player.getX() + side, client().player.getY(), client().player.getZ() + 4);
            player.setId(900_000 + ping);
            client().level.addEntity(player);
        } catch (ReflectiveOperationException e) {
            BetterLoka.LOGGER.info("DIAG check FAIL no fake player: {}", e.toString());
        }
    }

    // --- 0.70: the calculator in three steps ---

    private void calcInput() {
        String town = System.getenv().getOrDefault("BETTERLOKA_CALC_TOWN", "Silvermoon");
        step(2, () -> {
            scale(Integer.parseInt(System.getenv().getOrDefault("BETTERLOKA_SCALE", "3")));
            BetterLokaClient.config().setCalculatorTown("");
            com.betterloka.gui.CalculatorTabs.devSet(com.betterloka.gui.CalculatorTabs.Tab.STRENGTH);
            client().gui.setScreen(new com.betterloka.gui.LokaCalculatorScreen(null));
        });
        shot(160, "calc-empty");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devQuery("s"));
        shot(10, "calc-suggestions");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devQuery(town));
        shot(160, "calc-rivals");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devPick(2));
        step(5, () -> BetterLoka.LOGGER.info("DIAG calc picked: {}", com.betterloka.gui.LokaCalculatorScreen.devState()));
        shot(5, "calc-picked");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devView("declared"));
        shot(10, "calc-declared");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devView("series"));
        shot(10, "calc-series-empty");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devSimulate(5, true));
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devSimulate(2, false));
        step(5, () -> check("seven fights played: " + com.betterloka.gui.LokaCalculatorScreen.devState(),
                com.betterloka.gui.LokaCalculatorScreen.devState().contains("simulated=7")));
        shot(5, "calc-series");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devView("manual"));
        shot(10, "calc-manual");
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devView("rivals"));
        step(2, () -> com.betterloka.gui.LokaCalculatorScreen.devBalak(true));
        shot(10, "calc-balak");
        step(2, () -> scale(4));
        shot(10, "calc-scale4");
        step(2, () -> scale(2));
        shot(10, "calc-scale2");
        step(2, () -> {
            com.betterloka.gui.LokaCalculatorScreen.devSimulate(0, true);
            com.betterloka.gui.LokaCalculatorScreen.devBalak(false);
        });
    }

    private void locksInput() {
        var config = BetterLokaClient.config();
        step(2, () -> {
            scale(3);
            config.clearLocks();
            config.setSlotLockEnabled(true);
            server("gamemode survival @a");
            server("clear @a");
            server("tp @a 0 -60 0 0 40");
            server("setblock 0 -60 2 chest");
            server("item replace entity @a hotbar.0 with diamond_sword[enchantments={sharpness:5}]");
            server("item replace entity @a hotbar.1 with ender_pearl 16");
            server("item replace entity @a hotbar.2 with cobblestone 64");
            server("item replace entity @a hotbar.3 with golden_apple 5");
            server("item replace entity @a inventory.0 with bow");
            server("item replace entity @a armor.chest with diamond_chestplate");
        });
        // The key in the world locks the sword; Q then does nothing, and still drops what is not locked.
        step(20, () -> {
            client().player.getInventory().setSelectedSlot(0);
            press(BetterLokaClient.slotLockKey().getDefaultKey().getValue());
        });
        step(5, () -> check("the key locks the slot in the hand", config.slotLocked(0) && config.lockedSlotCount() == 1));
        step(5, () -> press(com.mojang.blaze3d.platform.InputConstants.KEY_Q));
        step(10, () -> check("Q does not drop from it", !inv(0).isEmpty() && !serverInv(0).isEmpty()));
        shot(2, "locks-hotbar");
        step(5, () -> client().player.getInventory().setSelectedSlot(2));
        step(5, () -> press(com.mojang.blaze3d.platform.InputConstants.KEY_Q));
        step(10, () -> check("Q still drops an unlocked item", serverInv(2).getCount() == 63));
        step(2, () -> com.betterloka.slotlock.SlotLock.set(1, true));
        step(2, () -> client().player.getInventory().setSelectedSlot(1));
        step(5, () -> press(com.mojang.blaze3d.platform.InputConstants.KEY_Q));
        step(10, () -> check("nor from a slot locked as the page does it", serverInv(1).getCount() == 16));

        // F: neither hand's locked slot is emptied, and an unlocked one still swaps.
        step(5, () -> press(com.mojang.blaze3d.platform.InputConstants.KEY_F));
        step(10, () -> check("F keeps a locked slot in place", serverInv(1).getCount() == 16 && serverInv(40).isEmpty()));
        step(5, () -> client().player.getInventory().setSelectedSlot(3));
        step(5, () -> press(com.mojang.blaze3d.platform.InputConstants.KEY_F));
        step(10, () -> check("F still swaps an unlocked one", serverInv(3).isEmpty() && serverInv(40).getCount() == 5));
        step(5, () -> press(com.mojang.blaze3d.platform.InputConstants.KEY_F));
        step(10, () -> check("and back", serverInv(3).getCount() == 5));

        step(5, () -> client().gameMode.useItemOn(client().player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(0.5, -59.5, 2.5),
                        net.minecraft.core.Direction.NORTH, new net.minecraft.core.BlockPos(0, -60, 2), false)));
        step(20, () -> check("a chest is open", client().player.containerMenu instanceof net.minecraft.world.inventory.ChestMenu));
        shot(5, "locks-chest");
        var quick = net.minecraft.world.inventory.ContainerInput.QUICK_MOVE;
        var pickup = net.minecraft.world.inventory.ContainerInput.PICKUP;
        var swap = net.minecraft.world.inventory.ContainerInput.SWAP;
        var thrown = net.minecraft.world.inventory.ContainerInput.THROW;
        step(5, () -> {
            clickSlot(menuSlot(0), 0, quick);
            clickSlot(menuSlot(1), 0, quick);
            clickSlot(menuSlot(3), 0, quick);
        });
        step(10, () -> check("shift-click keeps both locked slots, moves the rest",
                !serverInv(0).isEmpty() && serverInv(1).getCount() == 16 && serverInv(3).isEmpty()));
        step(5, () -> {
            clickSlot(5, 0, swap);
            clickSlot(6, 1, swap);
        });
        step(10, () -> check("number keys keep them out of the chest", !serverInv(0).isEmpty() && serverInv(1).getCount() == 16));
        step(5, () -> {
            clickSlot(menuSlot(0), 1, thrown);
            clickSlot(menuSlot(1), 1, thrown);
            clickSlot(menuSlot(1), 0, pickup);
        });
        step(10, () -> check("neither thrown nor picked up", !serverInv(0).isEmpty() && serverInv(1).getCount() == 16
                && client().player.containerMenu.getCarried().isEmpty()));
        // The slot locked with the key holds just as the one locked on the page: not even to another slot.
        step(5, () -> clickSlot(menuSlot(0), 0, pickup));
        step(10, () -> check("the slot locked with the key is not picked up from either",
                client().player.containerMenu.getCarried().isEmpty() && !serverInv(0).isEmpty()));
        // The key again lets it go.
        step(5, () -> {
            com.betterloka.slotlock.SlotLock.toggle(0);
            clickSlot(menuSlot(0), 0, pickup);
        });
        step(5, () -> clickSlot(menuSlot(4), 0, pickup));
        step(10, () -> check("unlocked, it moves", serverInv(0).isEmpty()
                && serverInv(4).is(net.minecraft.world.item.Items.DIAMOND_SWORD)));
        // Into an empty locked slot, and then not out of it.
        step(5, () -> {
            config.setSlotLocked(8, true);
            clickSlot(menuSlot(9), 0, pickup);
            clickSlot(menuSlot(8), 0, pickup);
        });
        step(10, () -> check("an item can be put into a locked slot", serverInv(8).is(net.minecraft.world.item.Items.BOW)));
        step(5, () -> clickSlot(menuSlot(8), 0, pickup));
        step(10, () -> check("and does not come out", serverInv(8).is(net.minecraft.world.item.Items.BOW)
                && client().player.containerMenu.getCarried().isEmpty()));
        step(5, () -> {
            config.setSlotLockEnabled(false);
            clickSlot(menuSlot(8), 0, quick);
        });
        step(10, () -> {
            check("switched off, nothing is held back", serverInv(8).isEmpty());
            config.setSlotLockEnabled(true);
            client().player.closeContainer();
        });
        step(5, () -> {
            server("item replace entity @a inventory.4 with shield");
            server("item replace entity @a inventory.13 with shield");
            client().gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client().player));
        });
        // The key over whatever slot the pointer is on; the harness's pointer rests mid-window.
        step(10, () -> {
            int before = config.lockedSlotCount();
            var key = new net.minecraft.client.input.KeyEvent(BetterLokaClient.slotLockKey().getDefaultKey().getValue(), 0, 0);
            boolean taken = client().gui.screen().keyPressed(key);
            check("the key locks the slot under the pointer", taken && config.lockedSlotCount() == before + 1);
            client().gui.screen().keyPressed(key);
            check("and again lets it go", config.lockedSlotCount() == before);
            client().gui.screen().keyPressed(key);
        });
        shot(10, "locks-inventory");

        // The settings: the picture painted by dragging, and the duel sound.
        step(5, () -> {
            com.betterloka.gui.LokaHelperScreen helper = new com.betterloka.gui.LokaHelperScreen(null);
            client().gui.setScreen(helper);
            helper.devPage("slots");
        });
        shot(15, "locks-page");
        // A click on the picture, and the key over it, put on and take off the very same lock.
        step(5, () -> {
            var page = (com.betterloka.gui.LokaHelperScreen) client().gui.screen();
            int[] at = page.devSlot(4);
            var click = new net.minecraft.client.input.MouseButtonEvent(at[0], at[1], new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
            page.mouseClicked(click, false);
            page.mouseReleased(click);
            check("a click on the page locks a slot", config.slotLocked(4));
            clickSlot(menuSlot(4), 0, thrown);
        });
        step(10, () -> {
            check("and nothing comes out of it", serverInv(4).is(net.minecraft.world.item.Items.DIAMOND_SWORD));
            com.betterloka.slotlock.SlotLock.toggleHovered(client().player.inventoryMenu.slots.get(36 + 4));
            check("the key over it in the inventory lets it go", !config.slotLocked(4));
            int before = config.lockedSlotCount();
            client().gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(
                    BetterLokaClient.slotLockKey().getDefaultKey().getValue(), 0, 0));
            BetterLoka.LOGGER.info("DIAG check note the key over the page: {} -> {} locked", before, config.lockedSlotCount());
        });
        // What the key locked before 0.69 ends up on the slots its items are in.
        step(2, () -> {
            config.clearLocks();
            config.devOldItemLock(com.betterloka.slotlock.ItemKey.of(inv(4)));
        });
        step(5, () -> check("an old item lock becomes a lock on its slot", config.slotLocked(4)
                && config.lockedSlotCount() == 1 && config.oldItemLocks().isEmpty()));
        step(2, () -> ((com.betterloka.gui.LokaHelperScreen) client().gui.screen()).devPage("duels"));
        shot(10, "locks-duels");
        step(2, config::clearLocks);
    }

    /** Needs a sound device; {@code ALSOFT_DRIVERS=wave} records what is played. */
    private void soundInput() {
        var config = BetterLokaClient.config();
        step(2, () -> {
            config.setDuelBindEnabled(true);
            config.setDuelBindSound("faceit");
            com.betterloka.duel.DuelTracker.get().onMessage(matchReady(null));
        });
        step(10, () -> check("the Faceit sound plays when a duel is found", com.betterloka.duel.DuelBind.isPlaying()));
        step(130, () -> check("and ends by itself", !com.betterloka.duel.DuelBind.isPlaying()));
        step(2, () -> {
            config.setDuelBindSound("default");
            com.betterloka.duel.DuelTracker.get().onMessage(matchReady(null));
        });
        step(5, () -> check("the default one plays", com.betterloka.duel.DuelBind.isPlaying()));
        step(60, () -> {
            config.setDuelBindEnabled(false);
            com.betterloka.duel.DuelTracker.get().onMessage(matchReady(null));
        });
        step(5, () -> {
            check("switched off, none does", !com.betterloka.duel.DuelBind.isPlaying());
            config.setDuelBindEnabled(true);
        });
    }

    private void boardsInput() {
        step(2, () -> {
            scale(3);
            client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null));
        });
        shot(20, "boards-menu");
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LeaderboardScreen(null)));
        shot(100, "boards-ranked-live");
        if ("ranked".equals(System.getenv("BETTERLOKA_BOARD"))) {
            return;
        }
        for (var kind : new com.betterloka.stats.Leaderboards.Kind[] {com.betterloka.stats.Leaderboards.Kind.KILLS,
                com.betterloka.stats.Leaderboards.Kind.CHARGES, com.betterloka.stats.Leaderboards.Kind.RIVI,
                com.betterloka.stats.Leaderboards.Kind.ELO}) {
            step(2, () -> ((com.betterloka.gui.LeaderboardScreen) client().gui.screen()).devKind(kind,
                    System.getenv("BETTERLOKA_MONTH") == null));
            // With a server to ask, a board is there within a second or two (BETTERLOKA_WAIT=40); without one it is read here.
            shot(kind == com.betterloka.stats.Leaderboards.Kind.ELO ? 20 : Integer.parseInt(System.getenv().getOrDefault("BETTERLOKA_WAIT", "300")), "boards-" + kind.name().toLowerCase(java.util.Locale.ROOT));
            step(2, () -> {
                var board = ((com.betterloka.gui.LeaderboardScreen) client().gui.screen()).devBoard();
                BetterLoka.LOGGER.info("DIAG board {} {} {}/{} rows={} {}", kind, board.state(), board.done(), board.total(),
                        board.rows().size(), board.rows().stream().limit(4).toList());
            });
        }
        // The ladder cannot be read from here, so it is shown with made-up records of the kills board's players.
        step(2, () -> {
            var rows = BetterLokaClient.leaderboards().board(com.betterloka.stats.Leaderboards.Kind.KILLS, false).rows();
            String[] ranks = {"Bedrock", "Netherite III", "Netherite II", "Netherite I", "Diamond III", "Diamond II"};
            java.util.List<com.betterloka.api.model.ArenaEntry> ladder = new ArrayList<>();
            for (var row : rows) {
                int i = row.place() - 1;
                ladder.add(new com.betterloka.api.model.ArenaEntry(String.valueOf(row.name()), row.uuid(), 214 - 9 * i, 41 + 3 * i,
                        com.betterloka.api.model.ArenaRank.parse(ranks[Math.min(5, i / 2)]), 0, 0, i + 1));
            }
            BetterLokaClient.leaderboards().devRanked(ladder);
            ((com.betterloka.gui.LeaderboardScreen) client().gui.screen()).devKind(com.betterloka.stats.Leaderboards.Kind.RANKED, true);
        });
        shot(60, "boards-ranked-staged");
        step(2, () -> scale(4));
        shot(40, "boards-ranked-scale4");
        step(2, () -> scale(2));
        shot(40, "boards-ranked-scale2");
        step(2, () -> {
            scale(4);
            client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null));
        });
        shot(20, "boards-menu-scale4");
    }

    private void themeInput() {
        step(2, () -> {
            scale(3);
            client().gui.setScreen(new com.betterloka.gui.ThemeScreen(null));
        });
        shot(15, "theme-default");
        for (com.betterloka.gui.Theme.Preset preset : new com.betterloka.gui.Theme.Preset[] {
                com.betterloka.gui.Theme.Preset.CRIMSON, com.betterloka.gui.Theme.Preset.SAKURA}) {
            String name = preset.name().toLowerCase(java.util.Locale.ROOT);
            step(2, () -> {
                BetterLokaClient.config().setTheme(preset.palette());
                client().gui.setScreen(new com.betterloka.gui.ThemeScreen(null));
            });
            shot(15, "theme-" + name);
            step(2, () -> client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null)));
            shot(15, "theme-" + name + "-menu");
            step(2, () -> {
                com.betterloka.gui.LokaHelperScreen helper = new com.betterloka.gui.LokaHelperScreen(null);
                client().gui.setScreen(helper);
                helper.devPage("display");
            });
            shot(15, "theme-" + name + "-helper");
        }
        step(2, () -> {
            BetterLokaClient.config().setTheme(com.betterloka.gui.Theme.Preset.NAVY.palette());
            scale(4);
            client().gui.setScreen(new com.betterloka.gui.ThemeScreen(null));
        });
        shot(15, "theme-scale4");
    }

    /** Who the staged duel is against: a ranked player, for the ranked lines. */
    private static final String DUEL_OPPONENT = System.getenv().getOrDefault("BETTERLOKA_DUEL_OPPONENT", "Knucior");
    /** A named opponent means the run is being filmed: tidier chat, an opponent that stands its ground. */
    private static final boolean FILMED = System.getenv("BETTERLOKA_DUEL_OPPONENT") != null;

    private void duelInput() {
        int scale = Integer.parseInt(System.getenv().getOrDefault("BETTERLOKA_SCALE", "3"));
        step(2, () -> {
            client().options.guiScale().set(scale);
            client().resizeGui();
            client().gui.toastManager().clear();
            BetterLokaClient.config().setDuelStats(true);
            client().gui.setScreen(new com.betterloka.gui.LokaHelperScreen(null));
        });
        shot(10, "duel-helper");
        step(2, () -> client().gui.screen().mouseScrolled(10, 100, 0, -10));
        shot(3, "duel-helper-scrolled");
        step(2, () -> {
            client().gui.setScreen(null);
            com.betterloka.duel.DuelTracker.devAnyTarget = true;
            server("gamemode survival @a");
            server("difficulty easy");
            server("time set day");
            server("effect give @a resistance 600 4 true");
            if (FILMED) {
                server("gamerule send_command_feedback false");
                server("gamerule show_advancement_messages false");
                server("time set 6000");
            }
            server("effect give @a regeneration 600 4 true");
            server("tp @a 0 -60 0 0 0");
            server("item replace entity @a weapon.mainhand with diamond_sword");
        });
        // A world of its own for the duel, as Loka has a server of its own for it.
        step(2, () -> server("execute in minecraft:the_nether run forceload add -16 -16 16 16"));
        step(40, () -> {
            server("execute in minecraft:the_nether run fill -6 99 -6 6 99 6 minecraft:obsidian");
            server("execute in minecraft:the_nether run fill -6 100 -6 6 105 6 minecraft:air");
            server("effect give @a fire_resistance 600 0 true");
        });
        step(20, () -> {
            if (FILMED) {
                // Shown as Loka shows it; the tracker hears it below, as it would from the server.
                client().gui.hud.getChat().addClientSystemMessage(matchReady(null).copy().withStyle(net.minecraft.ChatFormatting.GOLD));
            }
            com.betterloka.duel.DuelTracker.get().onMessage(matchReady(null));
            BetterLoka.LOGGER.info("DIAG duel after Match Ready, screen: {}", client().gui.screen());
        });
        step(10, () -> server("execute in minecraft:the_nether run tp @a 0 100 0 0 0"));
        step(20, () -> {
            BetterLoka.LOGGER.info("DIAG duel arrived at the duel: {} in {}", com.betterloka.duel.DuelTracker.get().devState(),
                    client().level.dimension());
            // An opponent that fights back with a sword, so its swings come as the server's swing
            // packet — the one an opponent's swings were missed on. Named after a ranked player, for
            // the ranked lines (found by name: the zombie's UUID is nobody's).
            server("execute as @a at @s run summon zombie ^ ^ ^2.5 "
                    + "{PersistenceRequired:1b,Silent:1b,CustomName:'" + DUEL_OPPONENT + "',Health:500f,"
                    + "attributes:[{id:\"minecraft:max_health\",base:500},{id:\"minecraft:knockback_resistance\",base:1.0}],"
                    + "equipment:{mainhand:{id:\"minecraft:iron_sword\",count:1}}}");
        });
        // On film the opponent holds still, so the hits land where the camera looks.
        step(2, () -> {
            if (FILMED) {
                server("effect give @e[type=zombie] minecraft:slowness infinite 255 true");
            }
        });
        shot(20, "duel-nether");
        // Full-strength hits standing still: a sword sweeps.
        for (int i = 0; i < 4; i++) {
            step(14, DevDiagnostics::attack);
        }
        // Two crits: jump, and hit on the way down.
        step(2, () -> client().player.setXRot(30));
        for (int i = 0; i < 2; i++) {
            step(14, () -> client().player.jumpFromGround());
            step(8, DevDiagnostics::attack);
        }
        step(2, () -> client().player.setXRot(0));
        // A miss: turned away, at the air.
        step(14, () -> client().player.setYRot(180));
        step(2, DevDiagnostics::attack);
        step(14, () -> client().player.setYRot(0));
        // Pots: three thrown by the player (as a player throws them), two by the opponent.
        step(2, () -> client().player.setXRot(-60));
        for (int i = 0; i < 3; i++) {
            // One at a time: splash potions do not stack.
            step(4, () -> server("item replace entity @a weapon.mainhand with splash_potion[potion_contents={potion:\"minecraft:strong_healing\"}]"));
            step(6, () -> client().gameMode.useItem(client().player, net.minecraft.world.InteractionHand.MAIN_HAND));
        }
        step(4, () -> {
            client().player.setXRot(0);
            server("item replace entity @a weapon.mainhand with diamond_sword");
            int[] owner = net.minecraft.core.UUIDUtil.uuidToIntArray(duelZombie());
            for (int i = 0; i < 2; i++) {
                server("execute as @e[type=zombie,limit=1] at @s run summon splash_potion ~ ~3 ~ "
                        + "{Item:{id:\"minecraft:splash_potion\",count:1,components:{\"minecraft:potion_contents\":"
                        + "{potion:\"minecraft:strong_healing\"}}},Owner:[I;" + owner[0] + "," + owner[1] + "," + owner[2] + ","
                        + owner[3] + "]}");
            }
            // And one that is not a heal, which does not count.
            server("execute as @e[type=zombie,limit=1] at @s run summon splash_potion ~ ~3 ~ "
                    + "{Item:{id:\"minecraft:splash_potion\",count:1,components:{\"minecraft:potion_contents\":"
                    + "{potion:\"minecraft:swiftness\"}}},Owner:[I;" + owner[0] + "," + owner[1] + "," + owner[2] + ","
                    + owner[3] + "]}");
        });
        step(20, DevDiagnostics::attack);
        step(20, () -> BetterLoka.LOGGER.info("DIAG duel before the end: {}", com.betterloka.duel.DuelTracker.get().devState()));
        // Loka lets nobody die: the server's word is what says who won.
        step(2, () -> server("title @a title \"§6§lVICTORY!\""));
        step(10, () -> BetterLoka.LOGGER.info("DIAG duel before the move: {}", com.betterloka.duel.DuelTracker.get().devState()));
        // Sent on after the duel, as Loka sends its players to another server.
        step(2, () -> server("execute in minecraft:overworld run tp @a 0 -60 0 0 0"));
        step(10, () -> BetterLoka.LOGGER.info("DIAG duel just after the move: {}", com.betterloka.duel.DuelTracker.get().devState()));
        step(80, () -> BetterLoka.LOGGER.info("DIAG duel after arriving: {} in {}", com.betterloka.duel.DuelTracker.get().devState(),
                client().level.dimension()));
        step(2, () -> client().gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false)));
        shot(10, "duel-chat");
        // The line's click, through the same path a click in chat takes.
        step(2, () -> {
            com.betterloka.duel.DuelLog log = BetterLokaClient.duelLog();
            com.betterloka.duel.DuelLog.Entry last = log.recent(client().player.getUUID(), 1).get(0);
            try {
                java.lang.reflect.Method handle = net.minecraft.client.gui.screens.Screen.class.getDeclaredMethod(
                        "defaultHandleGameClickEvent", net.minecraft.network.chat.ClickEvent.class,
                        net.minecraft.client.Minecraft.class, net.minecraft.client.gui.screens.Screen.class);
                handle.setAccessible(true);
                handle.invoke(null, com.betterloka.duel.DuelTracker.openDuel(last.id()), client(), client().gui.screen());
            } catch (ReflectiveOperationException e) {
                BetterLoka.LOGGER.warn("DIAG duel: could not click", e);
            }
            BetterLoka.LOGGER.info("DIAG duel clicked duel #{}: {}", last.id(), client().gui.screen());
        });
        shot(200, "duel-result");
        step(2, () -> scrollPanels(-30));
        shot(20, "duel-result-scrolled");
        // The ranked lines, if they had to follow the summary rather than come with it.
        step(400, DevDiagnostics::logDuelChat);
        shot(10, "duel-chat-later");
        step(2, () -> {
            BetterLoka.LOGGER.info("DIAG duel checks done");
            client().stop();
        });
    }

    /** The mouse wheel over both of a duel screen's panels: negative scrolls down. */
    private static void scrollPanels(double notches) {
        var screen = client().gui.screen();
        if (screen == null) {
            BetterLoka.LOGGER.warn("DIAG duel: no screen to scroll");
            return;
        }
        screen.mouseScrolled(screen.width * 0.2, screen.height * 0.75, 0, notches);
        screen.mouseScrolled(screen.width * 0.8, screen.height * 0.75, 0, notches);
    }

    /** Loka's "Match Ready!" line, with a tooltip on its button if {@code tooltip} is given. */
    private static net.minecraft.network.chat.Component matchReady(String tooltip) {
        return net.minecraft.network.chat.Component.literal("Match Ready! ").append(
                net.minecraft.network.chat.Component.literal("[Click to join]").withStyle(style -> {
                    var styled = style.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/join"));
                    return tooltip == null ? styled : styled.withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(
                            net.minecraft.network.chat.Component.literal(tooltip)));
                }));
    }

    /** The zombie standing in for the opponent. */
    private static java.util.UUID duelZombie() {
        for (net.minecraft.world.entity.Entity entity : client().level.entitiesForRendering()) {
            // Exactly a zombie: in the Nether a zombified piglin is one too.
            if (entity.getClass() == net.minecraft.world.entity.monster.zombie.Zombie.class) {
                return entity.getUUID();
            }
        }
        BetterLoka.LOGGER.warn("DIAG duel: no zombie found");
        return new java.util.UUID(0, 0);
    }

    /** Every line the mod said in chat, with what each tooltip says. */
    private static void logDuelChat() {
        try {
            java.lang.reflect.Field field = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("allMessages");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.List<net.minecraft.client.multiplayer.chat.GuiMessage> messages =
                    (java.util.List<net.minecraft.client.multiplayer.chat.GuiMessage>) field.get(client().gui.hud.getChat());
            for (int i = messages.size() - 1; i >= 0; i--) {
                net.minecraft.network.chat.Component content = messages.get(i).content();
                if (!content.getString().startsWith("[BetterLoka]")) {
                    continue;
                }
                StringBuilder out = new StringBuilder();
                java.util.Set<String> hovers = new java.util.LinkedHashSet<>();
                content.visit((style, text) -> {
                    out.append(text);
                    if (style.getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowText show
                            && hovers.add(show.value().getString())) {
                        out.append(" {hover: ").append(show.value().getString().replace("\n", " / ")).append("}");
                    }
                    return java.util.Optional.empty();
                }, net.minecraft.network.chat.Style.EMPTY);
                BetterLoka.LOGGER.info("DIAG duel chat: {}", out.toString().replace("\n", " ⏎ "));
            }
        } catch (ReflectiveOperationException e) {
            BetterLoka.LOGGER.warn("DIAG duel: could not read the chat", e);
        }
    }

    /** A left click, as the attack key does it. */
    private static void attack() {
        try {
            var method = Minecraft.class.getDeclaredMethod("startAttack");
            method.setAccessible(true);
            Object hit = method.invoke(client());
            StringBuilder dummies = new StringBuilder();
            for (var entity : client().level.entitiesForRendering()) {
                if (entity instanceof net.minecraft.world.entity.LivingEntity living && entity != client().player
                        && entity.distanceTo(client().player) < 8) {
                    dummies.append(' ').append(entity.getType().toShortString()).append('#').append(entity.getId())
                            .append(String.format(java.util.Locale.ROOT, "@%.1f,%.1f,%.1f hp%.0f", entity.getX(), entity.getY(),
                                    entity.getZ(), living.getHealth()));
                }
            }
            BetterLoka.LOGGER.info("DIAG duel click: hit={} target={} result={} me={} at {} | near:{}", hit,
                    client().hitResult == null ? null : client().hitResult.getType(),
                    com.betterloka.duel.DuelTracker.get().devState(), client().player.getId(),
                    client().player.position(), dummies);
        } catch (ReflectiveOperationException e) {
            BetterLoka.LOGGER.error("DIAG could not click", e);
        }
    }

    /**
     * 0.48: Loka Helper's continent switches, its places pinned on Loka Map, and the Brewer
     * Calculator both ways round. {@code BETTERLOKA_SCALE} sets the GUI scale (3 by default).
     */
    private void v48Input() {
        int scale = Integer.parseInt(System.getenv().getOrDefault("BETTERLOKA_SCALE", "3"));
        step(2, () -> {
            client().options.guiScale().set(scale);
            client().resizeGui();
            client().gui.toastManager().clear();
        });
        step(2, () -> {
            for (com.betterloka.helper.ImportantPlaces.Region region : com.betterloka.helper.ImportantPlaces.Region.values()) {
                BetterLokaClient.config().setImportantRegionEnabled(region,
                        region == com.betterloka.helper.ImportantPlaces.Region.KALROS
                                || region == com.betterloka.helper.ImportantPlaces.Region.GARAMA);
            }
            client().gui.setScreen(new com.betterloka.gui.LokaHelperScreen(null));
        });
        shot(10, "v48-helper");

        com.betterloka.gui.BrewerCalculatorScreen.devSet(false, com.betterloka.brewing.Brewing.Effect.HEALING,
                com.betterloka.brewing.Brewing.Form.SPLASH, com.betterloka.brewing.Brewing.Level.STRONG, "64", "8");
        step(2, () -> {
            com.betterloka.gui.CalculatorTabs.devSet(com.betterloka.gui.CalculatorTabs.Tab.BREWER);
            client().gui.setScreen(com.betterloka.gui.CalculatorTabs.open(null));
        });
        step(5, () -> BetterLoka.LOGGER.info("DIAG v48 brewer mats: {}", com.betterloka.gui.BrewerCalculatorScreen.devState()));
        shot(5, "v48-brewer-mats");
        step(2, () -> com.betterloka.gui.BrewerCalculatorScreen.devScroll(-6));
        shot(3, "v48-brewer-mats-mid");
        step(2, () -> com.betterloka.gui.BrewerCalculatorScreen.devScroll(-20));
        shot(3, "v48-brewer-mats-end");
        step(2, () -> com.betterloka.gui.BrewerCalculatorScreen.devSet(false, com.betterloka.brewing.Brewing.Effect.STRENGTH,
                com.betterloka.brewing.Brewing.Form.DRINK, com.betterloka.brewing.Brewing.Level.NORMAL, "63", "8"));
        step(3, () -> BetterLoka.LOGGER.info("DIAG v48 brewer 63: {}", com.betterloka.gui.BrewerCalculatorScreen.devState()));
        shot(3, "v48-brewer-round");
        step(2, () -> com.betterloka.gui.BrewerCalculatorScreen.devSet(true, com.betterloka.brewing.Brewing.Effect.HEALING,
                com.betterloka.brewing.Brewing.Form.SPLASH, com.betterloka.brewing.Brewing.Level.STRONG, "20k", "8"));
        step(3, () -> BetterLoka.LOGGER.info("DIAG v48 brewer target: {}", com.betterloka.gui.BrewerCalculatorScreen.devState()));
        shot(3, "v48-brewer-target");
        step(2, () -> com.betterloka.gui.BrewerCalculatorScreen.devFit(com.betterloka.brewing.Brewing.Fit.FULL_STACKS));
        step(3, () -> BetterLoka.LOGGER.info("DIAG v48 brewer full stacks: {}", com.betterloka.gui.BrewerCalculatorScreen.devState()));
        shot(3, "v48-brewer-target-full");
        step(2, () -> com.betterloka.gui.BrewerCalculatorScreen.devFit(com.betterloka.brewing.Brewing.Fit.ABOVE));
        step(2, () -> com.betterloka.gui.BrewerCalculatorScreen.devPicker(true));
        shot(3, "v48-brewer-picker");
        step(2, () -> {
            com.betterloka.gui.BrewerCalculatorScreen.devPicker(false);
            com.betterloka.gui.CalculatorTabs.devSet(com.betterloka.gui.CalculatorTabs.Tab.STRENGTH);
            client().gui.setScreen(com.betterloka.gui.CalculatorTabs.open(null));
        });
        shot(80, "v48-strength-tab");

        step(2, () -> {
            com.betterloka.gui.LokaMapScreen.devNoHover = true;
            client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null));
        });
        step(5, () -> mapScreen().devSelect(com.betterloka.map.Continent.KALROS));
        shot(240, "v48-map-kalros");
        step(2, () -> com.betterloka.gui.LokaMapScreen.devHoverPlace = "witch_hunter");
        shot(3, "v48-map-card");
        step(2, () -> {
            com.betterloka.gui.LokaMapScreen.devHoverPlace = null;
            mapScreen().devSelect(com.betterloka.map.Continent.GARAMA);
        });
        shot(240, "v48-map-garama");
        step(2, () -> mapScreen().devSelect(com.betterloka.map.Continent.BALAK));
        shot(240, "v48-map-balak");
        step(2, () -> mapScreen().devSelect(com.betterloka.map.Continent.ASCALON));
        shot(240, "v48-map-ascalon");
        step(2, () -> mapScreen().devSelect(com.betterloka.map.Continent.RIVINA));
        shot(240, "v48-map-rivina");
        step(2, () -> {
            BetterLoka.LOGGER.info("DIAG v48 checks done");
            client().stop();
        });
    }

    private void v42Input() {
        step(2, () -> {
            client().options.guiScale().set(2);
            client().resizeGui();
            client().gui.toastManager().clear();
        });
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null)));
        shot(10, "v42-menu");
        step(2, () -> client().gui.setScreen(new PlayerFinderScreen(null)));
        step(2, () -> {
            type(client().gui.screen(), "haapi");
            click(client().gui.screen(), tr("betterloka.finder.search"));
        });
        step(160, () -> { });
        shot(2, "v42-finder");
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.ImportantWaypointsScreen(null)));
        step(2, () -> {
            var screen = client().gui.screen();
            for (int i = 0; i < 20; i++) {
                screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            }
        });
        shot(5, "v42-important-garama");
        step(2, () -> {
            BetterLoka.LOGGER.info("DIAG v42 checks done");
            client().stop();
        });
    }

    // --- 0.41: the map's fights and towns, Elo, important places, the market's Refresh ---

    private long marketRefreshStart;

    /** A button's label in whatever language the game is in, for pressing it by name. */
    private static String tr(String key) {
        return net.minecraft.network.chat.Component.translatable(key).getString();
    }

    private void v41Input() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        step(2, () -> {
            client().options.guiScale().set(2);
            client().resizeGui();
            client().gui.toastManager().clear();
        });
        // The map opens with the fights panel shut; Fights opens it.
        step(2, () -> {
            com.betterloka.gui.LokaMapScreen.devNoHover = true;
            client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null));
        });
        step(200, () -> BetterLoka.LOGGER.info("DIAG v41 map open, fights {}",
                client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map ? map.devFightsState() : "?"));
        shot(5, "v41-map-closed");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                realClickAt(map.devFightsButton(), left);
            }
        });
        shot(10, "v41-map-fights");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                realClickAt(map.devFightsButton(), left);
            }
        });
        // A town, found by the map's search, opened in full. Tyralnia is on Ascalon.
        step(2, () -> click(client().gui.screen(), "Ascalon"));
        step(100, () -> { });
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                map.devSearch("Tyralnia");
            }
        });
        step(60, () -> BetterLoka.LOGGER.info("DIAG v41 searched a town: selected {}",
                client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map ? map.devSelectedLabel() : "?"));
        shot(5, "v41-map-town-selected");
        step(2, () -> click(client().gui.screen(), tr("betterloka.map.town_info")));
        step(200, () -> BetterLoka.LOGGER.info("DIAG v41 town screen: {}",
                client().gui.screen() == null ? "none" : client().gui.screen().getClass().getSimpleName()));
        shot(5, "v41-town-info");
        step(2, () -> {
            var screen = client().gui.screen();
            for (int i = 0; i < 8; i++) {
                screen.mouseScrolled(screen.width / 2.0 + 60, screen.height / 2.0, 0, -1);
            }
        });
        shot(5, "v41-town-info-scrolled");
        step(2, () -> {
            var screen = client().gui.screen();
            for (int i = 0; i < 40; i++) {
                screen.mouseScrolled(screen.width / 2.0 + 60, screen.height / 2.0, 0, -1);
            }
        });
        shot(5, "v41-town-info-bottom");
        step(2, () -> click(client().gui.screen(), tr("betterloka.town.show_on_map")));
        step(80, () -> BetterLoka.LOGGER.info("DIAG v41 back on the map at {}",
                client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map ? map.devSelectedLabel() : "?"));
        shot(5, "v41-town-on-map");

        // The Player Finder with Elo, and a player found under an old name.
        step(2, () -> client().gui.setScreen(new PlayerFinderScreen(null)));
        step(2, () -> {
            var elo = BetterLokaClient.elo();
            BetterLoka.LOGGER.info("DIAG v41 elo ready={} players={}", elo.ready(), elo.size());
            type(client().gui.screen(), "haapi");
            click(client().gui.screen(), tr("betterloka.finder.search"));
        });
        step(1, this::startTimer);
        step(200, () -> BetterLoka.LOGGER.info("DIAG v41 finder haapi profile={}",
                field(client().gui.screen(), "profile") != null));
        shot(2, "v41-finder-elo");
        step(2, () -> {
            type(client().gui.screen(), "jagardumm");
            click(client().gui.screen(), tr("betterloka.finder.search"));
        });
        step(160, () -> {
            Object profile = field(client().gui.screen(), "profile");
            BetterLoka.LOGGER.info("DIAG v41 finder jagardumm -> {}",
                    profile instanceof com.betterloka.stats.PlayerProfile p ? p.name() : String.valueOf(profile));
        });
        shot(2, "v41-finder-renamed");

        // Loka Helper's important waypoints: the section, the screen, and the markers at spawn.
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.LokaHelperScreen(null)));
        shot(10, "v41-helper");
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.ImportantWaypointsScreen(null)));
        shot(10, "v41-important-off");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.ImportantWaypointsScreen screen) {
                screen.devToggle(com.betterloka.helper.ImportantPlaces.Region.ALADRA);
                screen.devToggle(com.betterloka.helper.ImportantPlaces.Region.KALROS);
            }
        });
        shot(5, "v41-important-on");
        step(2, () -> {
            client().gui.setScreen(null);
            server("time set noon");
            server("gamemode creative @a");
            server("fill -126 79 54 -114 79 66 minecraft:stone");
            server("tp @a -120 80 60 -40 0");
        });
        step(60, () -> BetterLoka.LOGGER.info("DIAG v41 region here: {}",
                com.betterloka.helper.ImportantWaypointsHud.currentRegion(client())));
        shot(10, "v41-important-hud-east");
        step(2, () -> server("tp @a -120 80 60 100 0"));
        shot(20, "v41-important-hud-west");
        step(2, () -> server("tp @a -150 80 60 160 0"));
        shot(20, "v41-important-hud-north");

        // The market's Refresh, timed to the last page.
        step(2, () -> client().gui.setScreen(new LokaMarketScreen(null)));
        step(40, () -> {
            marketRefreshStart = System.currentTimeMillis();
            click(client().gui.screen(), tr("betterloka.market.refresh"));
        });
        for (int i = 0; i < 30; i++) {
            step(10, () -> {
                var sweep = BetterLokaClient.market().currentSweep();
                if (sweep != null && marketRefreshStart > 0 && !sweep.running()) {
                    BetterLoka.LOGGER.info("DIAG v41 market refresh done in {} ms: {} offers, {}/{} pages",
                            System.currentTimeMillis() - marketRefreshStart, sweep.listings().size(),
                            sweep.pagesDone(), sweep.pagesTotal());
                    marketRefreshStart = 0;
                }
            });
        }
        shot(2, "v41-market-refreshed");
        step(2, () -> {
            for (com.betterloka.helper.ImportantPlaces.Region region : com.betterloka.helper.ImportantPlaces.Region.values()) {
                BetterLokaClient.config().setImportantRegionEnabled(region, false);
            }
            BetterLoka.LOGGER.info("DIAG v41 checks done");
            client().stop();
        });
    }

    // --- 0.40: the coordinates' size and switch, and the Player Finder's stand ---

    private void finderInput() {
        step(2, () -> {
            client().options.guiScale().set(2);
            client().resizeGui();
        });
        step(2, () -> BetterLoka.LOGGER.info("DIAG coords on at start: {} size {}",
                BetterLokaClient.config().coordsHudEnabled(), BetterLokaClient.config().coordsHudScale()));
        step(2, () -> client().gui.setScreen(null));
        shot(10, "coords-default-off");
        step(2, () -> net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type
                .KEYBOARD.getOrCreate(com.mojang.blaze3d.platform.InputConstants.KEY_P)));
        shot(10, "coords-position-off");
        step(2, () -> click(client().gui.screen(), "Coordinates: "));
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.CoordsHudPositionScreen screen) {
                screen.devResize(-3);
            }
        });
        step(2, () -> BetterLoka.LOGGER.info("DIAG after switch and three steps smaller: on={} size={}",
                BetterLokaClient.config().coordsHudEnabled(), BetterLokaClient.config().coordsHudScale()));
        shot(5, "coords-position-small");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.CoordsHudPositionScreen screen) {
                screen.devResize(6);
            }
        });
        shot(5, "coords-position-big");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.CoordsHudPositionScreen screen) {
                screen.devResize(-5);
            }
        });
        step(2, () -> client().gui.screen().onClose());
        shot(10, "coords-hud-small");

        step(2, () -> client().gui.setScreen(new PlayerFinderScreen(null)));
        shot(10, "finder-empty");
        step(2, () -> {
            type(client().gui.screen(), "haapi");
            click(client().gui.screen(), "Search");
        });
        step(200, () -> BetterLoka.LOGGER.info("DIAG finder 10 s after search: profile={} skin={}",
                field(client().gui.screen(), "profile") != null, field(client().gui.screen(), "skin")));
        shot(2, "finder-profile");
        step(30, () -> { });
        shot(2, "finder-profile-turned");
        // Over the column of details, right of the stand.
        step(2, () -> {
            var screen = client().gui.screen();
            for (int i = 0; i < 12; i++) {
                screen.mouseScrolled(screen.width / 2.0 + 60, screen.height / 2.0, 0, -1);
            }
        });
        shot(5, "finder-profile-scrolled");
        step(2, () -> {
            var screen = client().gui.screen();
            for (int i = 0; i < 40; i++) {
                screen.mouseScrolled(screen.width / 2.0 + 60, screen.height / 2.0, 0, -1);
            }
        });
        shot(5, "finder-profile-bottom");
        step(2, () -> {
            if (client().gui.screen() instanceof PlayerFinderScreen finder) {
                finder.devTab(true);
            }
        });
        shot(10, "finder-month");
        step(2, () -> {
            if (client().gui.screen() instanceof PlayerFinderScreen finder) {
                finder.devTab(false);
            }
            client().options.guiScale().set(3);
            client().resizeGui();
        });
        shot(10, "finder-scale3");
        step(2, () -> {
            client().options.guiScale().set(2);
            client().resizeGui();
            type(client().gui.screen(), "Rezorie");
            click(client().gui.screen(), "Search");
        });
        step(200, () -> { });
        shot(2, "finder-other");
        step(2, () -> {
            BetterLokaClient.config().setCoordsHudEnabled(false);
            BetterLokaClient.config().setCoordsHudScale(100);
            BetterLokaClient.config().setCoordsHudPosition(0, 0);
            BetterLoka.LOGGER.info("DIAG finder checks done");
            client().stop();
        });
    }

    // --- the fights, on the map ---

    private void fightsInput() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        step(2, () -> {
            client().options.guiScale().set(3);
            client().resizeGui();
        });
        step(2, () -> client().gui.setScreen(new com.betterloka.gui.BetterLokaMenuScreen(null)));
        shot(10, "fights-menu");
        step(2, () -> {
            com.betterloka.gui.LokaMapScreen.devNoHover = true;
            client().gui.setScreen(new com.betterloka.gui.LokaMapScreen(null));
        });
        step(100, () -> fightState("map open 5 s"));
        shot(5, "fights-list");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                realClickAt(map.devFightCard(0), left);
            }
        });
        step(80, () -> fightState("first fight opened"));
        shot(5, "fights-detail");
        step(2, () -> scroll(-10));
        shot(5, "fights-detail-scrolled");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                realClickAt(map.devFightsButton(), left);
            }
        });
        step(20, () -> fightState("panel shut"));
        shot(5, "fights-map-only");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                realClickAt(map.devFightsButton(), left);
            }
        });
        step(5, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                realClickAt(map.devFightCard(1), left);
            }
        });
        step(80, () -> fightState("second fight opened"));
        shot(5, "fights-detail-2");
        // The panel scrolled, by the wheel over it.
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map) {
                int[] card = map.devFightsButton();
                map.mouseScrolled(card[0] + 20, card[1] + 120, 0, -6);
            }
        });
        shot(5, "fights-detail-2-scrolled");
        step(2, () -> client().gui.setScreen(null));
        step(20, () -> {
            BetterLoka.LOGGER.info("DIAG fights checks done");
            client().stop();
        });
    }

    // --- the Market: square, stall, filter, profile, search ---

    private void marketInput() {
        int left = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        step(2, () -> {
            client().options.guiScale().set(3);
            client().resizeGui();
        });
        step(2, () -> client().gui.setScreen(new LokaMarketScreen(null)));
        step(20, () -> marketScreenState("square, 1 s in"));
        shot(2, "market-square-loading");
        step(200, () -> marketScreenState("square, 11 s in"));
        shot(5, "market-square");
        step(2, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                market.devHover("weapons");
            }
        });
        shot(5, "market-square-hover");
        step(2, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                market.devHover(null);
                realClickAt(market.devStallCentre("armor"), left);
            }
        });
        step(20, () -> marketScreenState("armor stall"));
        shot(5, "market-stall-armor");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                realClickAt(stall.devFilterButton(), left);
            }
        });
        shot(5, "market-filter-open");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                realClickAt(stall.devFilterOption(3), left);
            }
        });
        step(5, () -> marketScreenState("armor stall, cheapest"));
        shot(5, "market-stall-cheapest");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                realClickAt(stall.devFilterButton(), left);
                realClickAt(stall.devFilterOption(2), left);
            }
        });
        shot(10, "market-stall-dearest");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                realClickAt(stall.devRowWhere(listing -> true), left);
            }
        });
        step(60, () -> marketScreenState("profile from the armor stall"));
        shot(5, "market-profile-armor");
        step(2, () -> client().gui.screen().onClose());
        step(2, () -> client().gui.screen().onClose());
        step(5, () -> marketScreenState("back on the square"));
        step(5, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                realClickAt(market.devStallCentre("colored"), left);
            }
        });
        shot(20, "market-stall-colored");
        step(2, () -> client().gui.screen().onClose());
        step(5, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                realClickAt(market.devStallCentre("misc"), left);
            }
        });
        shot(20, "market-stall-misc");
        step(2, () -> {
            if (client().gui.screen() instanceof com.betterloka.gui.MarketStallScreen stall) {
                realClickAt(stall.devRowWhere(listing -> listing.isLokaItem()), left);
            }
        });
        shot(40, "market-profile-loka");
        step(2, () -> client().gui.screen().onClose());
        step(2, () -> client().gui.screen().onClose());
        step(5, () -> realClick("Search", left));
        step(5, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                market.devSearch("diamond sword");
            }
        });
        step(60, () -> marketScreenState("searched diamond sword"));
        shot(5, "market-search");
        step(2, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                realClickAt(market.devFilterButton(), left);
                realClickAt(market.devFilterOption(2), left);
            }
        });
        shot(10, "market-search-dearest");
        step(2, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                realClickAt(market.devRowWhere(listing -> listing.isSpecial() && !listing.loreJson().isEmpty()), left);
            }
        });
        step(60, () -> marketScreenState("profile of a named sword"));
        shot(5, "market-profile-named");
        step(2, () -> scroll(-10));
        shot(5, "market-profile-named-scrolled");
        step(2, () -> realClick("Other offers", left));
        step(60, () -> marketScreenState("other offers"));
        shot(5, "market-other-offers");
        step(2, () -> {
            if (client().gui.screen() instanceof LokaMarketScreen market) {
                market.devSearch("xp bottle");
            }
        });
        step(60, () -> marketScreenState("searched xp bottle"));
        shot(5, "market-search-xp");
        step(2, () -> client().gui.setScreen(null));
        step(20, () -> {
            BetterLoka.LOGGER.info("DIAG market checks done");
            client().stop();
        });
    }

    private static void marketScreenState(String label) {
        Screen screen = client().gui.screen();
        String state = screen instanceof LokaMarketScreen market ? market.devState()
                : screen instanceof com.betterloka.gui.MarketStallScreen stall ? stall.devState()
                : screen == null ? "no screen" : screen.getClass().getSimpleName();
        BetterLoka.LOGGER.info("DIAG market {}: {} requests={}", label, state,
                counter("requestCount"));
    }

    private static void translatorState(String label) {
        StringBuilder lines = new StringBuilder();
        String target = BetterLokaClient.config().nativeLanguage();
        for (var line : BetterLokaClient.chatLog().recent(10)) {
            lines.append("\n    [").append(line.channel()).append("] ").append(line.sender()).append(" (")
                    .append(line.source()).append("): ").append(line.message()).append(" => ")
                    .append(line.hasTranslation(target) ? line.translated()
                            : line.needsNoTranslation(target) ? "(none needed)"
                            : line.failed() ? "(failed)" : "(pending)");
        }
        String output = client().gui.screen() instanceof com.betterloka.gui.TranslatorScreen translator
                ? translator.devTranslated() : "-";
        BetterLoka.LOGGER.info("DIAG translator {}: chat->{} text->{} output='{}' clipboard='{}'{}", label, target,
                BetterLokaClient.config().chatLanguage(), output, client().keyboardHandler.getClipboard(), lines);
    }

    /** Presses the {@code n}th button whose label contains {@code label}, counting from nought. */
    private static void realClickNth(String label, int n, int button) {
        Screen screen = client().gui.screen();
        if (screen == null) {
            return;
        }
        int seen = 0;
        for (GuiEventListener element : screen.children()) {
            if (element instanceof Button widget && widget.getMessage().getString().contains(label) && seen++ == n) {
                realClickAt(new int[] {widget.getX() + widget.getWidth() / 2,
                        widget.getY() + widget.getHeight() / 2}, button);
                return;
            }
        }
        BetterLoka.LOGGER.info("DIAG no button {} labelled {}", n, label);
    }

    private static void server(String command) {
        var server = client().getSingleplayerServer();
        if (server == null) {
            BetterLoka.LOGGER.info("DIAG no integrated server for: {}", command);
            return;
        }
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private static int[] grinderAction(int index) {
        if (client().gui.screen() instanceof com.betterloka.gui.LokaGrinderScreen grinder
                && grinder.devActions().size() > index) {
            return grinder.devActions().get(index);
        }
        return null;
    }

    private static void shrineState(String label) {
        var shrines = BetterLokaClient.shrines();
        long now = System.currentTimeMillis();
        StringBuilder timers = new StringBuilder();
        for (var shrine : com.betterloka.grind.Shrines.ALL) {
            var state = shrines.timers().state(shrine, now);
            if (state != com.betterloka.grind.ShrineTimers.State.UNKNOWN) {
                timers.append(' ').append(shrine.id()).append('=').append(state)
                        .append('(').append(com.betterloka.grind.ShrineTimers.clock(shrines.timers().remaining(shrine, now)))
                        .append(')');
            }
        }
        var config = BetterLokaClient.config();
        var player = client().player;
        var ghast1 = com.betterloka.grind.Shrines.byId("ghast-1");
        var stats = shrines.timers().stats(ghast1);
        BetterLoka.LOGGER.info("DIAG shrines {}: activated={} ghast-1 runs={} totals={}", label,
                shrines.activated() == null ? null : shrines.activated().label(), stats.runs(), stats.totals());
        BetterLoka.LOGGER.info("DIAG shrines {}: nether={} at={} inside={} timers:{} shown(all={} ghast={} blaze={} magma={})",
                label, com.betterloka.grind.ShrineTracker.inNether(client()),
                player == null ? "-" : String.format(java.util.Locale.ROOT, "%.0f,%.0f,%.0f",
                        player.getX(), player.getY(), player.getZ()),
                shrines.inside() == null ? null : shrines.inside().label(), timers,
                config.shrineWaypointsEnabled(),
                config.shrineKindEnabled(com.betterloka.grind.ShrineKind.GHAST),
                config.shrineKindEnabled(com.betterloka.grind.ShrineKind.BLAZE),
                config.shrineKindEnabled(com.betterloka.grind.ShrineKind.MAGMA_CUBE));
    }

    private static int[] listAction(int index) {
        if (client().gui.screen() instanceof com.betterloka.gui.WaypointListScreen list
                && list.devActions().size() > index) {
            return list.devActions().get(index);
        }
        return null;
    }

    private static void waypointsState(String label) {
        var waypoints = com.betterloka.map.MapService.forListing(BetterLokaClient.map().waypoints());
        StringBuilder names = new StringBuilder();
        for (var waypoint : waypoints) {
            names.append(" [").append(waypoint.label()).append(" @ ").append(waypoint.world())
                    .append(' ').append(waypoint.coordinates()).append(']');
        }
        BetterLoka.LOGGER.info("DIAG waypoints {}: screen={} count={}{} clipboard='{}'", label,
                client().gui.screen() == null ? "none" : client().gui.screen().getClass().getSimpleName(),
                waypoints.size(), names, client().keyboardHandler.getClipboard());
    }

    private static com.betterloka.gui.LokaMapScreen mapScreen() {
        return client().gui.screen() instanceof com.betterloka.gui.LokaMapScreen map ? map : null;
    }

    private static void mapCheck(String label) {
        var map = mapScreen();
        if (map == null) {
            BetterLoka.LOGGER.info("DIAG map check {}: map not open", label);
            return;
        }
        double[] center = map.devTargetCenter();
        BetterLoka.LOGGER.info("DIAG map check {}: continent={} zoom={} center={},{} pinned={}"
                        + " selected={} lit={} line={}",
                label, map.devContinent(), String.format(java.util.Locale.ROOT, "%.3f", map.devTargetZoom()),
                Math.round(center[0]), Math.round(center[1]), map.devPinned(), map.devSelectedLabel(),
                map.devLitCount(), map.devSearchLine());
    }

    /** Presses a button by where it is on screen, through the screen's own mouse handlers. */
    private static void realClick(String label, int button) {
        Screen screen = client().gui.screen();
        if (screen == null) {
            return;
        }
        for (GuiEventListener element : screen.children()) {
            if (element instanceof Button widget && widget.getMessage().getString().contains(label)) {
                realClickAt(new int[] {widget.getX() + widget.getWidth() / 2,
                        widget.getY() + widget.getHeight() / 2}, button);
                return;
            }
        }
        BetterLoka.LOGGER.info("DIAG no button labelled {}", label);
    }

    private static void realClickAt(int[] point, int button) {
        Screen screen = client().gui.screen();
        if (screen == null || point == null) {
            BetterLoka.LOGGER.info("DIAG nothing to click");
            return;
        }
        var info = new net.minecraft.client.input.MouseButtonInfo(button, 0);
        boolean handled = screen.mouseClicked(
                new net.minecraft.client.input.MouseButtonEvent(point[0], point[1], info), false);
        screen.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(point[0], point[1], info));
        BetterLoka.LOGGER.info("DIAG {} click at {},{} handled={}",
                button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT ? "right" : "left",
                point[0], point[1], handled);
    }

    /** Scrolls the open screen, for a profile whose interesting part is below the fold. */
    private static void scroll(int amount) {
        Screen screen = client().gui.screen();
        if (screen != null) {
            screen.mouseScrolled(client().getWindow().getGuiScaledWidth() / 2.0,
                    client().getWindow().getGuiScaledHeight() / 2.0, 0, amount);
        }
    }

    private static Minecraft client() {
        return Minecraft.getInstance();
    }

    private void createWorld() {
        Minecraft client = client();
        Screen old = client.gui.screen();
        net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(client, () -> client.gui.setScreen(old));
        if (!(client.gui.screen()
                instanceof net.minecraft.client.gui.screens.worldselection.CreateWorldScreen create)) {
            BetterLoka.LOGGER.error("DIAG could not open the world creator");
            return;
        }
        var creator = create.getUiState();
        creator.setWorldType(new net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.WorldTypeEntry(
                creator.getSettings().worldgenLoadContext()
                        .lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                        .getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)));
        creator.setSeed("1");
        creator.setGenerateStructures(false);
        // The button's own words in the game's language, so a Polish run finds it too.
        click(client.gui.screen(), net.minecraft.network.chat.Component.translatable("selectWorld.create").getString());
    }

    private static void click(Screen screen, String label) {
        if (screen == null) {
            return;
        }
        // Collected first: pressing a tab button rebuilds the screen's widget list.
        List<Button> matches = new ArrayList<>();
        for (GuiEventListener element : screen.children()) {
            if (element instanceof Button button
                    && button.getMessage().getString().contains(label)) {
                matches.add(button);
            }
        }
        for (Button button : matches) {
            button.onPress(null);
        }
    }

    private static void type(Screen screen, String text) {
        if (screen == null) {
            return;
        }
        for (GuiEventListener element : screen.children()) {
            if (element instanceof EditBox field) {
                field.setValue(text);
            }
        }
    }

}
