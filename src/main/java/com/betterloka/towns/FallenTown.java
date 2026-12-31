package com.betterloka.towns;

import com.betterloka.api.model.LokaTown;
import com.betterloka.api.model.Territory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One town that is gone, and the ground it stood on.
 *
 * @param at    when it fell, or when it was found already gone
 * @param dated whether {@code at} is when it was seen to fall. A town found only by the claims it left
 *              was gone before the mod first looked, and Loka publishes no date for it
 * @param tiles its territories, its seat first; empty only when Loka names none
 */
public record FallenTown(String id, String name, String world, long at, boolean dated, List<Tile> tiles) {

    /**
     * One of its territories.
     *
     * @param seat whether the town itself stood on it, rather than only claiming it
     */
    public record Tile(String world, String num, String areaName, int x, int y, int z, boolean seat) {
        public String continent() {
            return Territory.continentOf(world);
        }

        public String key() {
            return world + "/" + num;
        }

        /** Whether where its beacon stands is known, which it is not until the first sweep is in. */
        public boolean placed() {
            return x != 0 || z != 0;
        }
    }

    public String continent() {
        return Territory.continentOf(world);
    }

    /**
     * The fallen towns behind a log, one each, newest first; those with no date come after.
     *
     * <p>A town's tiles come from two places. The log holds every territory it was seen to hold when it
     * fell, or that still names it. Loka's list of deleted towns names the one it stood on, for every
     * town ever deleted, so a town whose land was cleared before anyone looked still has a place.
     *
     * @param events      the log, in the order it was written
     * @param deleted     the towns Loka has deleted, by id
     * @param territories the last sweep, by {@link Territory#key()}
     */
    public static List<FallenTown> of(List<TownLogEvent> events, Map<String, LokaTown> deleted, Map<String, Territory> territories) {
        Map<String, List<TownLogEvent>> byTown = new LinkedHashMap<>();
        for (TownLogEvent event : events) {
            byTown.computeIfAbsent(event.townId(), id -> new ArrayList<>()).add(event);
        }
        List<FallenTown> fallen = new ArrayList<>();
        for (List<TownLogEvent> seen : byTown.values()) {
            // The first sighting of the fall itself wins over any claim noticed before or after it.
            TownLogEvent first = seen.stream().min(Comparator.comparing(TownLogEvent::hasTerritory).thenComparingLong(TownLogEvent::at))
                    .orElseThrow();
            LokaTown town = deleted.get(first.townId());
            String seat = town == null ? null : town.world() + "/" + town.territoryNum();
            Map<String, Tile> tiles = new LinkedHashMap<>();
            for (TownLogEvent event : seen) {
                if (event.hasTerritory()) {
                    String key = event.world() + "/" + event.num();
                    tiles.put(key, new Tile(event.world(), event.num(), event.areaName(), event.x(), event.y(), event.z(), key.equals(seat)));
                }
            }
            if (town != null && town.territoryNum() != null && !tiles.containsKey(seat)) {
                Territory ground = territories.get(seat);
                tiles.put(seat, ground == null ? new Tile(town.world(), town.territoryNum(), null, 0, 0, 0, true)
                        : new Tile(ground.world(), ground.num(), ground.areaName(), ground.x(), ground.y(), ground.z(), true));
            }
            List<Tile> ordered = new ArrayList<>(tiles.values());
            ordered.sort(Comparator.comparing((Tile tile) -> !tile.seat()).thenComparing(Tile::world).thenComparingInt(tile -> numberOf(tile.num())));
            fallen.add(new FallenTown(first.townId(), first.townName(), first.world(), first.at(), !first.hasTerritory(), List.copyOf(ordered)));
        }
        fallen.sort(Comparator.comparing((FallenTown town) -> !town.dated())
                .thenComparing(Comparator.comparingLong(FallenTown::at).reversed())
                .thenComparing(town -> town.name() == null ? "" : town.name(), String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(fallen);
    }

    /** The events for a town gone since the last look: the fall itself, and every territory it held. */
    static List<TownLogEvent> eventsFor(LokaTown town, Collection<Territory> before) {
        List<TownLogEvent> events = new ArrayList<>();
        events.add(TownLogEvent.townDeleted(town.id(), town.name(), town.world()));
        for (Territory territory : before) {
            if (town.id().equals(territory.townId())) {
                events.add(TownLogEvent.of(territory, town.id(), town.name()));
            }
        }
        return events;
    }

    private static int numberOf(String num) {
        try {
            return Integer.parseInt(num);
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }
}
