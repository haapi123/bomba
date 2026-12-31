package com.betterloka.gui;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/**
 * Something that adds a row of switches under Player Finder, found through the
 * {@code betterloka:finder_extras} entrypoint. The jar meant for Loka has none, and Player Finder then
 * has no such row.
 */
public interface FinderExtras {
    String ENTRYPOINT = "betterloka:finder_extras";

    /** What the row is about, written before its switches. */
    Component label();

    /** Adds the row's widgets into the given room. */
    void build(int x, int y, int width, int height, Consumer<AbstractWidget> add);

    static List<FinderExtras> all() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getEntrypoints(ENTRYPOINT, FinderExtras.class);
    }
}
