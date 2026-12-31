package com.betterloka.gui;

import com.betterloka.helper.ImportantPlaces;
import com.betterloka.helper.ImportantWaypointsHud;
import com.betterloka.map.Continent;
import net.minecraft.client.Minecraft;

/** Which of the map's continents the player stands on. */
final class Whereabouts {
    private Whereabouts() {
    }

    /** {@code null} on Aladra, in the Nether, or anywhere that is not one of Loka's continents. */
    static Continent continent() {
        ImportantPlaces.Region region = ImportantWaypointsHud.currentRegion(Minecraft.getInstance());
        return region == null || region == ImportantPlaces.Region.ALADRA ? null : Continent.valueOf(region.name());
    }
}
