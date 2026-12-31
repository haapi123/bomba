package com.betterloka.towns;

import com.betterloka.api.model.Territory;

/**
 * One sighting of a town being gone: either the fall itself, which names no territory, or one of the
 * territories it held.
 *
 * <p>A territory taken in a fight moves from one living town to another and is not written down; a
 * territory still recorded to a town that Loka no longer has means that town fell.
 */
public record TownLogEvent(long at, Kind kind, String townId, String townName, String world,
                           String num, String areaName, int x, int y, int z) {

    /**
     * The one kind there is. A log written before 0.70 also holds territories changing hands; those read
     * back with no kind at all and are dropped, see {@link TownLogStore#load()}.
     */
    public enum Kind {
        TOWN_FELL
    }

    public static TownLogEvent of(Territory territory, String townId, String townName) {
        return new TownLogEvent(System.currentTimeMillis(), Kind.TOWN_FELL, townId, townName, territory.world(),
                territory.num(), territory.areaName(), territory.x(), territory.y(), territory.z());
    }

    /** A town that has left the map since the last look, with no territory attached. */
    public static TownLogEvent townDeleted(String townId, String townName, String world) {
        return new TownLogEvent(System.currentTimeMillis(), Kind.TOWN_FELL, townId, townName,
                world, null, null, 0, 0, 0);
    }

    /** Whether this names a particular territory, or only the town. */
    public boolean hasTerritory() {
        return num != null && !num.isBlank();
    }

    public String continent() {
        return Territory.continentOf(world);
    }

    /** The same town and the same ground, used to keep the log from repeating itself. */
    public String identity() {
        // The "null" at the end is where the other town of a handover stood; without it every town in
        // a log written before 0.70 would be reported a second time.
        return kind + "|" + world + "/" + num + "|" + townId + "|null";
    }
}
