package com.betterloka.config;

import com.betterloka.BetterLoka;
import com.betterloka.grind.ShrineKind;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** User settings, stored as JSON next to the mod's other files in the config directory. */
public final class BetterLokaConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** The language chat is translated into in the Translator: the player's own. */
    private String nativeLanguage = "pl";

    /** What the player's own text is translated into in the Translator. English unless changed. */
    private String chatLanguage = "en";

    /**
     * Whether the Translator uses the BetterLoka server's AI (Claude) before Google. On: it reads
     * chat and slang better, and falls back to Google by itself whenever the server cannot.
     */
    private boolean translatorAi = true;


    /**
     * Seconds between checks that Loka's map has changed.
     *
     * <p>A check is about three hundred bytes — Dynmap's own "anything since?" endpoint — and the
     * hundred-and-twenty-kilobyte marker file is only refetched when the answer is yes or the data
     * has gone five minutes old. Forty-five seconds is therefore cheap and keeps a capture visible
     * within about a minute.
     */
    private int mapRefreshSeconds = 45;

    /** How long the glowstone timer counts, in minutes. Three hours, adjustable from the screen. */
    private int glowstoneMinutes = 180;

    /** Draw the shulker countdown in the corner of the screen while it runs. */
    private boolean shulkerHudEnabled = true;

    /** Draw the glowstone countdown in the corner of the screen while it runs. */
    private boolean glowstoneHudEnabled = true;

    /** Whether to run the inventory and hotbar at their own GUI scales. Off unless asked for. */
    private boolean guiScaleEnabled = false;

    /** GUI scale while an inventory is open. 4 is roomy enough to hit a slot without aiming. */
    private int inventoryGuiScale = 4;

    /** GUI scale the rest of the time, which is what sizes the hotbar. */
    private int hotbarGuiScale = 3;

    /** Draw the Nether shrine waypoints at all. Each kind has its own switch below as well. */
    private boolean shrineWaypointsEnabled = true;
    private boolean shrineGhastEnabled = true;
    private boolean shrineBlazeEnabled = true;
    private boolean shrineMagmaCubeEnabled = true;

    /** Say in chat, in any world, when a shrine timer the player started has run out. */
    private boolean shrineNotifications = true;

    // --- Loka Helper ---

    /** The coordinates and facing, on screen. Off until the player turns them on. */
    private boolean coordsHudEnabled = false;
    /** How big the coordinates box is, in percent of its normal size. */
    private int coordsHudScale = 100;
    /**
     * Where they are, as a fraction of the room the screen leaves for them: 0 is the left or top
     * edge, 1 the right or bottom. A fraction rather than pixels, so a resize or a new GUI scale
     * keeps them in the same corner rather than pushing them off the screen.
     */
    private double coordsHudX = 0.0;
    private double coordsHudY = 0.0;
    /** Whether each duel ends with the player's own statistics in chat. On: it only ever writes to the player. */
    private boolean duelStats = true;
    /**
     * The continents whose important places are marked, by id. Empty until the player switches one
     * on: every continent starts off.
     */
    private java.util.List<String> importantRegions = new java.util.ArrayList<>();

    /** How long a shrine's timer counts, in minutes: how long Loka takes to bring one back. */
    private int shrineCooldownMinutes = 20;

    /**
     * Whether a cooldown saved under the old default has been moved to the new one. 0.35 started at
     * fifteen minutes and wrote that into every config it saved; the default is now twenty, and a
     * saved fifteen is the old default rather than a choice, so it is moved once. Set afterwards, a
     * fifteen is the player's own and stays.
     */
    private boolean shrineCooldownMigrated = false;

    /**
     * Whether the coordinates have been turned off once. 0.39 showed them from the start and wrote
     * that into every config it saved; they now start off, and a saved "on" from then is the old
     * default rather than a choice, so it is turned off once. Turned on afterwards, it stays on.
     */
    private boolean coordsHudDefaultMigrated = false;

    // --- the map and the minimap ---

    /** The continent the map was last closed on, by name, and where on each one the view was: x, z, blocks per pixel. */
    private String mapContinent = "";
    private java.util.Map<String, double[]> mapViews = new java.util.HashMap<>();

    /** The minimap in the top left corner: whether it shows, how far out it is, and how big. */
    private boolean minimapEnabled = true;
    private double minimapZoom = 4;
    private int minimapSize = 100;

    /** Whether the player has read where their questions go. */
    private boolean assistantNoticeAccepted = false;

    /** The town or alliance last worked out in the Loka Calculator; empty until one is. */
    private String calculatorTown = "";

    // --- Slot Lock ---

    /** Whether locks are in force at all; nothing is locked until the player locks it. */
    private boolean slotLockEnabled = true;
    /** The locked inventory slots, by their place: 0–8 the hotbar, 9–35 the rest, 36–39 armour, 40 the offhand. */
    private java.util.List<Integer> lockedSlots = new java.util.ArrayList<>();
    /**
     * Read only: what the key locked before 0.69, when it locked items rather than slots. Turned into
     * locks on their slots by {@code SlotLock.moveOldItemLocks}, then empty for good.
     */
    private java.util.List<LockedItem> lockedItems = new java.util.ArrayList<>();

    /** An old item lock: {@code key} is what tells it from other items, see {@code ItemKey}. */
    public record LockedItem(String key) {
    }

    // --- Duels Bind ---

    /** Whether a sound plays when a duel is found, which one, and how loud in percent. */
    private boolean duelBindEnabled = true;
    private String duelBindSound = "default";
    private int duelBindVolume = 80;

    // --- the mod's colours; see com.betterloka.gui.Theme ---

    private String themeBackground = "#0D131F";
    private String themeAccent = "#F2BE4E";
    private String themeText = "#F0F3F8";
    private int themeOpacity = 95;

    private transient Path file;

    public static BetterLokaConfig load(Path file) {
        BetterLokaConfig config = new BetterLokaConfig();
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                BetterLokaConfig loaded = GSON.fromJson(reader, BetterLokaConfig.class);
                if (loaded != null) {
                    config = loaded;
                }
            } catch (IOException | JsonSyntaxException e) {
                BetterLoka.LOGGER.warn("Could not read the BetterLoka config, using defaults", e);
            }
        }
        config.file = file;
        if (!config.shrineCooldownMigrated) {
            if (config.shrineCooldownMinutes == 15) {
                config.shrineCooldownMinutes = 20;
            }
            config.shrineCooldownMigrated = true;
            if (Files.isRegularFile(file)) {
                config.save();
            }
        }
        if (!config.coordsHudDefaultMigrated) {
            config.coordsHudEnabled = false;
            config.coordsHudDefaultMigrated = true;
            if (Files.isRegularFile(file)) {
                config.save();
            }
        }
        return config;
    }

    /** Writes through a temporary file so an interrupted save cannot leave a truncated config. */
    public void save() {
        if (file == null) {
            return;
        }
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            BetterLoka.LOGGER.warn("Could not save the BetterLoka config", e);
        }
    }

    public boolean slotLockEnabled() {
        return slotLockEnabled;
    }

    public void setSlotLockEnabled(boolean slotLockEnabled) {
        this.slotLockEnabled = slotLockEnabled;
        save();
    }

    public boolean slotLocked(int slot) {
        return lockedSlots != null && lockedSlots.contains(slot);
    }

    public void setSlotLocked(int slot, boolean locked) {
        if (lockedSlots == null) {
            lockedSlots = new java.util.ArrayList<>();
        }
        lockedSlots.remove(Integer.valueOf(slot));
        if (locked) {
            lockedSlots.add(slot);
        }
        save();
    }

    public int lockedSlotCount() {
        return lockedSlots == null ? 0 : lockedSlots.size();
    }

    /** The keys of the items locked before 0.69 whose slots are still to be found. */
    public java.util.List<String> oldItemLocks() {
        return lockedItems == null ? java.util.List.of() : lockedItems.stream()
                .filter(item -> item != null && item.key() != null).map(LockedItem::key).toList();
    }

    /** For the dev harness: a lock as versions before 0.69 wrote them. */
    public void devOldItemLock(String key) {
        lockedItems = new java.util.ArrayList<>(java.util.List.of(new LockedItem(key)));
    }

    public void forgetOldItemLocks() {
        lockedItems = new java.util.ArrayList<>();
        save();
    }

    /** Takes every lock off. */
    public void clearLocks() {
        lockedSlots = new java.util.ArrayList<>();
        lockedItems = new java.util.ArrayList<>();
        save();
    }

    public boolean duelBindEnabled() {
        return duelBindEnabled;
    }

    public void setDuelBindEnabled(boolean duelBindEnabled) {
        this.duelBindEnabled = duelBindEnabled;
        save();
    }

    public String duelBindSound() {
        return duelBindSound == null ? "default" : duelBindSound;
    }

    public void setDuelBindSound(String duelBindSound) {
        this.duelBindSound = duelBindSound;
        save();
    }

    /** 10 to 100, in percent. */
    public int duelBindVolume() {
        return Math.max(10, Math.min(100, duelBindVolume));
    }

    public void setDuelBindVolume(int percent) {
        this.duelBindVolume = Math.max(10, Math.min(100, percent));
        save();
    }

    /** The mod's colours; one that cannot be read is the original. */
    public com.betterloka.gui.Theme.Palette theme() {
        return new com.betterloka.gui.Theme.Palette(colour(themeBackground, com.betterloka.gui.Theme.NAVY),
                colour(themeAccent, com.betterloka.gui.Theme.GOLD), colour(themeText, com.betterloka.gui.Theme.INK),
                themeOpacity).readable();
    }

    /** Puts the colours on without writing them, for while a slider is being dragged. */
    public void previewTheme(com.betterloka.gui.Theme.Palette palette) {
        themeBackground = com.betterloka.gui.Theme.hex(palette.background());
        themeAccent = com.betterloka.gui.Theme.hex(palette.accent());
        themeText = com.betterloka.gui.Theme.hex(palette.text());
        themeOpacity = palette.opacity();
        com.betterloka.gui.Theme.set(palette);
    }

    public void setTheme(com.betterloka.gui.Theme.Palette palette) {
        previewTheme(palette);
        save();
    }

    private static int colour(String hex, int fallback) {
        int parsed = com.betterloka.gui.Theme.parse(hex);
        return parsed < 0 ? fallback : parsed;
    }

    public boolean shrineWaypointsEnabled() {
        return shrineWaypointsEnabled;
    }

    public void setShrineWaypointsEnabled(boolean shrineWaypointsEnabled) {
        this.shrineWaypointsEnabled = shrineWaypointsEnabled;
        save();
    }

    /** Whether one kind of shrine is shown, before the master switch is considered. */
    public boolean shrineKindEnabled(ShrineKind kind) {
        return switch (kind) {
            case GHAST -> shrineGhastEnabled;
            case BLAZE -> shrineBlazeEnabled;
            case MAGMA_CUBE -> shrineMagmaCubeEnabled;
        };
    }

    public void setShrineKindEnabled(ShrineKind kind, boolean enabled) {
        switch (kind) {
            case GHAST -> shrineGhastEnabled = enabled;
            case BLAZE -> shrineBlazeEnabled = enabled;
            case MAGMA_CUBE -> shrineMagmaCubeEnabled = enabled;
        }
        save();
    }

    public boolean shrineNotifications() {
        return shrineNotifications;
    }

    public void setShrineNotifications(boolean shrineNotifications) {
        this.shrineNotifications = shrineNotifications;
        save();
    }

    public boolean coordsHudEnabled() {
        return coordsHudEnabled;
    }

    public void setCoordsHudEnabled(boolean coordsHudEnabled) {
        this.coordsHudEnabled = coordsHudEnabled;
        save();
    }

    public double coordsHudX() {
        return clamp01(coordsHudX);
    }

    public double coordsHudY() {
        return clamp01(coordsHudY);
    }

    /** Where the coordinates go, each 0 to 1 across the room the screen leaves for them. */
    public void setCoordsHudPosition(double x, double y) {
        this.coordsHudX = clamp01(x);
        this.coordsHudY = clamp01(y);
        save();
    }

    public boolean importantRegionEnabled(com.betterloka.helper.ImportantPlaces.Region region) {
        return importantRegions != null && importantRegions.contains(region.id());
    }

    /** Whether any continent's important places are switched on — the marker layer's quick exit. */
    public boolean anyImportantRegion() {
        return importantRegions != null && !importantRegions.isEmpty();
    }

    public void setImportantRegionEnabled(com.betterloka.helper.ImportantPlaces.Region region, boolean enabled) {
        if (importantRegions == null) {
            importantRegions = new java.util.ArrayList<>();
        }
        importantRegions.remove(region.id());
        if (enabled) {
            importantRegions.add(region.id());
        }
        save();
    }

    /** The smallest and largest the coordinates box can be, in percent, and the step between. */
    public static final int COORDS_SCALE_MIN = 50;
    public static final int COORDS_SCALE_MAX = 150;
    public static final int COORDS_SCALE_STEP = 10;

    /** How big the coordinates box is, in percent of its normal size. */
    public int coordsHudScale() {
        return clampCoordsScale(coordsHudScale);
    }

    public void setCoordsHudScale(int percent) {
        this.coordsHudScale = clampCoordsScale(percent);
        save();
    }

    private static int clampCoordsScale(int percent) {
        // Zero is what a config written before the setting existed reads as.
        if (percent <= 0) {
            return 100;
        }
        return Math.max(COORDS_SCALE_MIN, Math.min(COORDS_SCALE_MAX, percent));
    }

    private static double clamp01(double value) {
        return Double.isFinite(value) ? Math.max(0, Math.min(1, value)) : 0;
    }

    public boolean duelStats() {
        return duelStats;
    }

    public void setDuelStats(boolean duelStats) {
        this.duelStats = duelStats;
        save();
    }

    public static final int SHRINE_COOLDOWN_MIN = 1;
    public static final int SHRINE_COOLDOWN_MAX = 180;

    public int shrineCooldownMinutes() {
        return Math.max(SHRINE_COOLDOWN_MIN, Math.min(SHRINE_COOLDOWN_MAX, shrineCooldownMinutes));
    }

    public void setShrineCooldownMinutes(int minutes) {
        this.shrineCooldownMinutes = Math.max(SHRINE_COOLDOWN_MIN, Math.min(SHRINE_COOLDOWN_MAX, minutes));
        save();
    }

    /** Whether a kind's waypoints are drawn: its own switch and the master one both on. */
    public boolean shrineShown(ShrineKind kind) {
        return shrineWaypointsEnabled && shrineKindEnabled(kind);
    }

    public String calculatorTown() {
        return calculatorTown == null ? "" : calculatorTown;
    }

    /** Saved only when it changes: the calculator sets it every time it finds the town again. */
    public void setCalculatorTown(String calculatorTown) {
        String value = calculatorTown == null ? "" : calculatorTown.strip();
        if (!value.equals(calculatorTown())) {
            this.calculatorTown = value;
            save();
        }
    }

    public boolean assistantNoticeAccepted() {
        return assistantNoticeAccepted;
    }

    public void setAssistantNoticeAccepted(boolean assistantNoticeAccepted) {
        this.assistantNoticeAccepted = assistantNoticeAccepted;
        save();
    }

    public boolean translatorAi() {
        return translatorAi;
    }

    public void setTranslatorAi(boolean translatorAi) {
        this.translatorAi = translatorAi;
        save();
    }

    public String nativeLanguage() {
        return nativeLanguage == null || nativeLanguage.isBlank() ? "pl" : nativeLanguage;
    }

    public void setNativeLanguage(String nativeLanguage) {
        this.nativeLanguage = nativeLanguage;
        save();
    }

    public String chatLanguage() {
        return chatLanguage == null || chatLanguage.isBlank() ? "en" : chatLanguage;
    }

    public void setChatLanguage(String chatLanguage) {
        this.chatLanguage = chatLanguage;
        save();
    }

    public String mapContinent() {
        return mapContinent;
    }

    /** Where the map was left on a continent, as x, z and blocks per pixel; {@code null} if it never was. */
    public double[] mapView(String continent) {
        double[] view = mapViews == null ? null : mapViews.get(continent);
        return view == null || view.length != 3 || !(view[2] > 0) || !Double.isFinite(view[0] + view[1] + view[2]) ? null : view.clone();
    }

    /** Keeps where the map was closed; nothing is written when it was closed just as it was opened. */
    public void rememberMap(String continent, java.util.Map<String, double[]> views) {
        boolean same = continent.equals(mapContinent) && mapViews != null && mapViews.keySet().equals(views.keySet())
                && views.entrySet().stream().allMatch(entry -> java.util.Arrays.equals(entry.getValue(), mapViews.get(entry.getKey())));
        if (!same) {
            mapContinent = continent;
            mapViews = new java.util.HashMap<>(views);
            save();
        }
    }

    public boolean minimapEnabled() {
        return minimapEnabled;
    }

    public void setMinimapEnabled(boolean minimapEnabled) {
        this.minimapEnabled = minimapEnabled;
        save();
    }

    /** The closest and the furthest the minimap goes, in blocks to a pixel. */
    public static final double MINIMAP_CLOSEST = 0.5;
    public static final double MINIMAP_FURTHEST = 32;

    public double minimapZoom() {
        return minimapZoom > 0 ? Math.max(MINIMAP_CLOSEST, Math.min(MINIMAP_FURTHEST, minimapZoom)) : 4;
    }

    public void setMinimapZoom(double blocksPerPixel) {
        this.minimapZoom = Math.max(MINIMAP_CLOSEST, Math.min(MINIMAP_FURTHEST, blocksPerPixel));
        save();
    }

    /** The sizes the minimap comes in, in pixels of the interface. */
    public static final int[] MINIMAP_SIZES = {70, 100, 130, 160};

    public int minimapSize() {
        return Math.max(MINIMAP_SIZES[0], Math.min(MINIMAP_SIZES[MINIMAP_SIZES.length - 1], minimapSize));
    }

    public void setMinimapSize(int size) {
        this.minimapSize = size;
        save();
    }

    public int mapRefreshSeconds() {
        return Math.max(15, mapRefreshSeconds);
    }

    public void setMapRefreshSeconds(int seconds) {
        this.mapRefreshSeconds = Math.max(15, seconds);
    }

    /** Clamped to something a person would actually set, so a bad edit cannot make it useless. */
    public int glowstoneMinutes() {
        return Math.max(1, Math.min(720, glowstoneMinutes));
    }

    public void setGlowstoneMinutes(int minutes) {
        this.glowstoneMinutes = Math.max(1, Math.min(720, minutes));
        save();
    }

    public boolean shulkerHudEnabled() {
        return shulkerHudEnabled;
    }

    public void setShulkerHudEnabled(boolean shulkerHudEnabled) {
        this.shulkerHudEnabled = shulkerHudEnabled;
        save();
    }

    public boolean guiScaleEnabled() {
        return guiScaleEnabled;
    }

    public void setGuiScaleEnabled(boolean guiScaleEnabled) {
        this.guiScaleEnabled = guiScaleEnabled;
        save();
    }

    /** Clamped to what Minecraft's own option offers: Auto, or 1 to 4. */
    public int inventoryGuiScale() {
        return clampScale(inventoryGuiScale);
    }

    public void setInventoryGuiScale(int scale) {
        this.inventoryGuiScale = clampScale(scale);
        save();
    }

    public int hotbarGuiScale() {
        return clampScale(hotbarGuiScale);
    }

    public void setHotbarGuiScale(int scale) {
        this.hotbarGuiScale = clampScale(scale);
        save();
    }

    /** Zero is Auto; anything outside the range a hand-edited file might hold is brought back in. */
    private static int clampScale(int scale) {
        return Math.max(0, Math.min(4, scale));
    }

    public boolean glowstoneHudEnabled() {
        return glowstoneHudEnabled;
    }

    public void setGlowstoneHudEnabled(boolean glowstoneHudEnabled) {
        this.glowstoneHudEnabled = glowstoneHudEnabled;
        save();
    }
}
