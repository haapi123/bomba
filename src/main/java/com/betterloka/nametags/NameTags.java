package com.betterloka.nametags;

import com.betterloka.BetterLoka;
import com.betterloka.BetterLokaClient;
import com.betterloka.gui.FinderExtras;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The K/D, the Elo and the ping over players' heads, with their three switches under Player Finder.
 *
 * <p>Everything about it is in this package, its own mixin file and its own language files, because the
 * jar meant for Loka is built without any of it: Loka's rules do not allow showing other players'
 * numbers, and count a mod that can do it even while it is switched off. See {@code build.gradle}.
 */
public final class NameTags implements FinderExtras {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** All off until the player turns one on. */
    private static final class Switches {
        boolean kd;
        boolean elo;
        boolean ping;
    }

    private static Switches switches;
    private static KdService kills;

    private static Path file() {
        return BetterLokaClient.configDir().resolve("nametags.json");
    }

    private static synchronized Switches switches() {
        if (switches == null) {
            switches = new Switches();
            if (Files.isRegularFile(file())) {
                try {
                    Switches read = GSON.fromJson(Files.readString(file()), Switches.class);
                    if (read != null) {
                        switches = read;
                    }
                } catch (IOException | JsonParseException e) {
                    BetterLoka.LOGGER.warn("Could not read which name tags are on", e);
                }
            }
        }
        return switches;
    }

    private static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(switches()));
        } catch (IOException e) {
            BetterLoka.LOGGER.warn("Could not save which name tags are on", e);
        }
    }

    public static boolean kd() {
        return switches().kd;
    }

    public static boolean elo() {
        return switches().elo && BetterLokaClient.elo() != null;
    }

    public static boolean ping() {
        return switches().ping;
    }

    /** The K/D ratios, fetched as players come into view. */
    public static synchronized KdService kills() {
        if (kills == null) {
            kills = new KdService(BetterLokaClient.transport());
        }
        return kills;
    }

    @Override
    public Component label() {
        return Component.translatable("betterloka_nametags.label");
    }

    @Override
    public void build(int x, int y, int width, int height, Consumer<AbstractWidget> add) {
        int each = (width - 8) / 3;
        add.accept(button("betterloka_nametags.kd", () -> switches().kd, () -> switches().kd = !switches().kd, x, y, each, height));
        add.accept(button("betterloka_nametags.elo", () -> switches().elo, () -> switches().elo = !switches().elo, x + each + 4, y, each, height));
        add.accept(button("betterloka_nametags.ping", () -> switches().ping, () -> switches().ping = !switches().ping,
                x + (each + 4) * 2, y, width - (each + 4) * 2, height));
    }

    private static Button button(String key, BooleanSupplier on, Runnable flip, int x, int y, int width, int height) {
        return Button.builder(label(key, on.getAsBoolean()), button -> {
            flip.run();
            save();
            button.setMessage(label(key, on.getAsBoolean()));
        }).bounds(x, y, width, height).build();
    }

    /** {@code K/D: ON}, the state in green or grey. */
    private static Component label(String key, boolean on) {
        return Component.translatable(key).append(": ").append(Component.translatable(on ? "betterloka.toggle.on" : "betterloka.toggle.off")
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY));
    }
}
