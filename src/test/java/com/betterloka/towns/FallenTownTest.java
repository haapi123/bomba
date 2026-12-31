package com.betterloka.towns;

import com.betterloka.api.model.LokaTown;
import com.betterloka.api.model.Territory;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which towns the Town Logger lists, in what order, and the ground it gives each of them. */
class FallenTownTest {
    private static TownLogEvent fell(String name, long at) {
        return new TownLogEvent(at, TownLogEvent.Kind.TOWN_FELL, "id-" + name, name, "south", null, null, 0, 0, 0);
    }

    private static TownLogEvent held(String name, long at, String num, int x) {
        return new TownLogEvent(at, TownLogEvent.Kind.TOWN_FELL, "id-" + name, name, "south", num, "Region", x, 64, 9);
    }

    private static Map<String, LokaTown> deleted(String name, String seat) {
        return Map.of("id-" + name, LokaTown.deleted("id-" + name, name, "south", seat));
    }

    private static Territory ground(String num, String townId, int x) {
        return new Territory("t" + num, "south", num, "Dunes", townId, x, 70, 3289, 0);
    }

    private static List<String> names(List<FallenTown> towns) {
        return towns.stream().map(FallenTown::name).toList();
    }

    @Test
    void theNewestComesFirstAndTheUndatedLast() {
        List<TownLogEvent> log = List.of(fell("Aqronso", 300), fell("New Verdanthia", 100), fell("Drovath", 500), held("Exodus", 900, "150", 1));
        List<FallenTown> towns = FallenTown.of(log, Map.of(), Map.of());

        assertEquals(List.of("Drovath", "Aqronso", "New Verdanthia", "Exodus"), names(towns));
        assertTrue(towns.get(0).dated());
        assertFalse(towns.get(3).dated(), "found by its claims, so nobody knows when it fell");
    }

    /** Loka clears a dead town's claims, but its list of deleted towns still names where it stood. */
    @Test
    void aTownWhoseLandWasClearedStillHasItsSeat() {
        FallenTown aperture = FallenTown.of(List.of(fell("Aperture", 5)), deleted("Aperture", "78"),
                Map.of("south/78", ground("78", null, 1200))).get(0);

        assertEquals(1, aperture.tiles().size());
        FallenTown.Tile tile = aperture.tiles().get(0);
        assertEquals("78", tile.num());
        assertEquals("Garama", tile.continent());
        assertEquals(1200, tile.x());
        assertEquals(3289, tile.z());
        assertTrue(tile.seat());
        assertTrue(tile.placed());
    }

    @Test
    void theSeatIsKnownBeforeWhereItIs() {
        FallenTown.Tile tile = FallenTown.of(List.of(fell("Aperture", 5)), deleted("Aperture", "78"), Map.of()).get(0).tiles().get(0);

        assertEquals("78", tile.num());
        assertFalse(tile.placed());
    }

    @Test
    void everyTileItHeldIsListedOnceWithTheSeatFirst() {
        List<TownLogEvent> log = List.of(fell("Exodus", 50), held("Exodus", 51, "150", 1), held("Exodus", 51, "9", 2), held("Exodus", 60, "165", 3));
        FallenTown exodus = FallenTown.of(log, deleted("Exodus", "165"), Map.of()).get(0);

        assertEquals(List.of("165", "9", "150"), exodus.tiles().stream().map(FallenTown.Tile::num).toList());
        assertEquals(50, exodus.at(), "dated when it was seen to fall, not by a claim noticed later");
        assertTrue(exodus.dated());
    }

    @Test
    void aFallIsWrittenDownWithTheLandHeldAtTheLastLook() {
        List<TownLogEvent> events = FallenTown.eventsFor(LokaTown.deleted("id-Aperture", "Aperture", "south"),
                List.of(ground("78", "id-Aperture", 1), ground("79", "someone-else", 2), ground("80", "id-Aperture", 3)));

        assertFalse(events.get(0).hasTerritory());
        assertEquals(List.of("78", "80"), events.stream().filter(TownLogEvent::hasTerritory).map(TownLogEvent::num).toList());
        assertEquals(3, events.stream().map(TownLogEvent::identity).distinct().count());
    }

    @Test
    void anEmptyLogIsHarmless() {
        assertTrue(FallenTown.of(List.of(), Map.of(), Map.of()).isEmpty());
    }
}
