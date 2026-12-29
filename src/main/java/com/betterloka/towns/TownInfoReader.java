package com.betterloka.towns;

import com.betterloka.BetterLoka;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the {@code /town info} panel while it is open, and remembers what it said.
 *
 * <p>Loka deletes a town once it has gone a month with no active members, and the active count is
 * published nowhere: it is not on the town record, not on a member entry, and not behind any search
 * endpoint — every field of both was checked. The one place it exists is the panel {@code /town
 * info} opens, as a line of item lore.
 *
 * <p>So this reads the item the player is pointing at in a container screen, as its tooltip is shown
 * to them, and nothing else: the mod never runs the command, and does not look through the slots the
 * player is not pointing at, as Loka allows inspecting only the item under the cursor.
 */
public final class TownInfoReader {
    /** {@code Members: 69 (0 active)} — the line the whole feature exists for. */
    private static final Pattern MEMBERS =
            Pattern.compile("Members:\\s*(\\d+)\\s*(?:\\(\\s*(\\d+)\\s*active\\s*\\))?",
                    Pattern.CASE_INSENSITIVE);

    /** {@code Owner: bleood123abc}, used to tell a town panel from any other lore that has members. */
    private static final Pattern OWNER = Pattern.compile("Owner:\\s*(\\S+)", Pattern.CASE_INSENSITIVE);

    private final TownActivityStore store;
    /** The item last read, so a tooltip left open is not read again every frame. */
    private ItemStack lastRead;

    public TownInfoReader(TownActivityStore store) {
        this.store = store;
    }

    public void register() {
        ItemTooltipCallback.EVENT.register((stack, tooltipContext, flag, lines) -> hovered(stack));
    }

    private void hovered(ItemStack stack) {
        Minecraft client = Minecraft.getInstance();
        Screen screen = client == null ? null : client.gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?>) || stack == lastRead) {
            return;
        }
        lastRead = stack;
        // The panel's title is the town's name; the lore lives on one of the items inside it.
        String title = screen.getTitle() == null ? null : screen.getTitle().getString();
        TownInfoReading reading = read(stack, title);
        if (reading != null && store.record(reading)) {
            BetterLoka.LOGGER.info("Read {}: {} members, {} active", reading.townName(),
                    reading.members(), reading.hasActive() ? reading.active() : "?");
        }
    }

    /**
     * @param fallbackName the screen title, used when the panel's own lore does not name the town
     * @return the reading, or {@code null} if this item is not a town info panel
     */
    static TownInfoReading read(ItemStack stack, String fallbackName) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null || lore.lines().isEmpty()) {
            return null;
        }

        List<String> lines = new ArrayList<>(lore.lines().size());
        for (Component line : lore.lines()) {
            lines.add(line.getString());
        }
        return parse(lines, name(stack, fallbackName));
    }

    private static String name(ItemStack stack, String fallbackName) {
        Component custom = stack.get(DataComponents.CUSTOM_NAME);
        String named = custom == null ? null : custom.getString();
        if (named != null && !named.isBlank()) {
            // "Duskfall — Neutral": the panel puts the town's standing after a dash.
            return named.split("[—–-]")[0].trim();
        }
        return fallbackName == null ? null : fallbackName.trim();
    }

    /**
     * Pulls the counts out of the panel's lore.
     *
     * <p>Requires an owner line as well as a members line. Loka has several panels that list members
     * — an alliance's, for one — and recording one of those under a town's name would put a number
     * in the history that Loka's deletion timer has nothing to do with.
     */
    static TownInfoReading parse(List<String> loreLines, String townName) {
        if (townName == null || townName.isBlank()) {
            return null;
        }
        boolean hasOwner = false;
        int members = -1;
        int active = -1;

        for (String line : loreLines) {
            String plain = strip(line);
            if (OWNER.matcher(plain).find()) {
                hasOwner = true;
            }
            Matcher matcher = MEMBERS.matcher(plain);
            if (matcher.find()) {
                members = Integer.parseInt(matcher.group(1));
                active = matcher.group(2) == null ? -1 : Integer.parseInt(matcher.group(2));
            }
        }

        if (!hasOwner || members < 0) {
            return null;
        }
        return new TownInfoReading(townName, members, active, System.currentTimeMillis());
    }

    /** Loka colours the panel with section signs, which survive {@code getString}. */
    private static String strip(String line) {
        return line == null ? "" : line.replaceAll("§.", "").trim();
    }
}
