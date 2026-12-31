package com.betterloka.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BetterLokaConfigTest {
    @Test
    void aFreshConfigStartsTheShrineTimerAtTwentyMinutes(@TempDir Path dir) {
        assertEquals(20, BetterLokaConfig.load(dir.resolve("config.json")).shrineCooldownMinutes());
    }

    @Test
    void theOldFifteenMinuteDefaultIsMovedToTwentyOnce(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("config.json");
        // What 0.35 wrote: the old default, and no record of having been moved.
        Files.writeString(file, "{\"shrineCooldownMinutes\": 15}");
        assertEquals(20, BetterLokaConfig.load(file).shrineCooldownMinutes());
        assertEquals(20, BetterLokaConfig.load(file).shrineCooldownMinutes(), "and the move is saved");

        // Set back to fifteen afterwards, it is the player's own choice and stays.
        BetterLokaConfig config = BetterLokaConfig.load(file);
        config.setShrineCooldownMinutes(15);
        assertEquals(15, BetterLokaConfig.load(file).shrineCooldownMinutes());
    }

    @Test
    void aTimerThePlayerChoseIsLeftAlone(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("config.json");
        Files.writeString(file, "{\"shrineCooldownMinutes\": 25}");
        assertEquals(25, BetterLokaConfig.load(file).shrineCooldownMinutes());
    }

    @Test
    void coordinatesStartOff(@TempDir Path dir) {
        BetterLokaConfig config = BetterLokaConfig.load(dir.resolve("config.json"));
        assertEquals(false, config.coordsHudEnabled());
        assertEquals(100, config.coordsHudScale());
    }

    @Test
    void theOldCoordinatesOnDefaultIsTurnedOffOnce(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("config.json");
        // What 0.39 wrote: coordinates on, as they started, and no size.
        Files.writeString(file, "{\"coordsHudEnabled\": true, \"shrineCooldownMigrated\": true}");
        BetterLokaConfig config = BetterLokaConfig.load(file);
        assertEquals(false, config.coordsHudEnabled());
        assertEquals(100, config.coordsHudScale(), "a config without a size reads as normal size");

        // Turned on afterwards, it is the player's own choice and stays on.
        config.setCoordsHudEnabled(true);
        assertEquals(true, BetterLokaConfig.load(file).coordsHudEnabled());
    }

    @Test
    void theCoordinatesSizeStaysInRange(@TempDir Path dir) {
        BetterLokaConfig config = BetterLokaConfig.load(dir.resolve("config.json"));
        config.setCoordsHudScale(20);
        assertEquals(BetterLokaConfig.COORDS_SCALE_MIN, config.coordsHudScale());
        config.setCoordsHudScale(400);
        assertEquals(BetterLokaConfig.COORDS_SCALE_MAX, config.coordsHudScale());
        config.setCoordsHudScale(70);
        assertEquals(70, BetterLokaConfig.load(dir.resolve("config.json")).coordsHudScale());
    }

    @Test
    void locksColoursAndTheDuelSoundAreKept(@TempDir Path dir) {
        Path file = dir.resolve("config.json");
        BetterLokaConfig config = BetterLokaConfig.load(file);
        assertEquals(0, config.lockedSlotCount(), "nothing is locked until the player locks it");
        assertEquals(com.betterloka.gui.Theme.Preset.NAVY.palette(), config.theme());
        assertEquals("default", config.duelBindSound());

        config.setSlotLocked(4, true);
        config.setSlotLocked(40, true);
        config.setSlotLocked(4, true);
        config.setSlotLocked(40, false);
        config.setDuelBindSound("faceit");
        config.setTheme(com.betterloka.gui.Theme.Preset.OCEAN.palette());

        BetterLokaConfig again = BetterLokaConfig.load(file);
        assertEquals(1, again.lockedSlotCount());
        assertEquals(true, again.slotLocked(4));
        assertEquals("faceit", again.duelBindSound());
        assertEquals(com.betterloka.gui.Theme.Preset.OCEAN.palette(), again.theme());
        again.clearLocks();
        assertEquals(0, BetterLokaConfig.load(file).lockedSlotCount());
        com.betterloka.gui.Theme.set(com.betterloka.gui.Theme.Preset.NAVY.palette());
    }

    /** Locks from 0.67 and 0.68, when the key locked items: read, and gone once they are on their slots. */
    @Test
    void oldItemLocksAreReadOnce(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        java.nio.file.Files.writeString(file, """
                {"lockedSlots": [3], "lockedItems": [
                  {"key": "minecraft:bow|x", "item": "minecraft:bow", "name": "Bow"}, null, {"item": "minecraft:dirt"}]}""");
        BetterLokaConfig config = BetterLokaConfig.load(file);
        assertEquals(java.util.List.of("minecraft:bow|x"), config.oldItemLocks());
        assertEquals(true, config.slotLocked(3), "slots locked on the page stay locked");
        config.forgetOldItemLocks();
        BetterLokaConfig again = BetterLokaConfig.load(file);
        assertEquals(java.util.List.of(), again.oldItemLocks());
        assertEquals(1, again.lockedSlotCount());
    }
}
