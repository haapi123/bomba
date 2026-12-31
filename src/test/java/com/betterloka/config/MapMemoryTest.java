package com.betterloka.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Where the map was closed has to be there after a restart, and a broken value must not open it nowhere. */
class MapMemoryTest {
    @Test
    void theMapIsWhereItWasAfterARestart(@TempDir Path dir) {
        Path file = dir.resolve("config.json");
        BetterLokaConfig.load(file).rememberMap("GARAMA", Map.of("GARAMA", new double[]{4382.5, 2097.5, 3.2}));

        BetterLokaConfig again = BetterLokaConfig.load(file);
        assertEquals("GARAMA", again.mapContinent());
        assertArrayEquals(new double[]{4382.5, 2097.5, 3.2}, again.mapView("GARAMA"));
        assertNull(again.mapView("KALROS"));
    }

    @Test
    void closingItUnmovedWritesNothing(@TempDir Path dir) throws java.io.IOException {
        Path file = dir.resolve("config.json");
        BetterLokaConfig config = BetterLokaConfig.load(file);
        config.rememberMap("GARAMA", Map.of("GARAMA", new double[]{1, 2, 3}));
        Files.delete(file);
        config.rememberMap("GARAMA", Map.of("GARAMA", new double[]{1, 2, 3}));
        assertFalse(Files.exists(file));
    }

    @Test
    void aBrokenViewIsLikeNone(@TempDir Path dir) throws java.io.IOException {
        Path file = dir.resolve("config.json");
        Files.writeString(file, "{\"mapViews\":{\"GARAMA\":[1,2,0],\"KALROS\":[1]},\"minimapZoom\":0,\"minimapSize\":9}");
        BetterLokaConfig config = BetterLokaConfig.load(file);
        assertNull(config.mapView("GARAMA"));
        assertNull(config.mapView("KALROS"));
        assertEquals(4, config.minimapZoom());
        assertEquals(70, config.minimapSize());
    }
}
