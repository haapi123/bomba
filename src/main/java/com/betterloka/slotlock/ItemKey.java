package com.betterloka.slotlock;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.TreeSet;

/**
 * What an item locked with the key was recognised by until 0.69, to find the slots such old locks
 * belong on ({@link SlotLock#moveOldItemLocks}): its kind, the name it was given, its enchantments and, for a
 * potion, what is in it. Not its wear or its count, which change as it is used, nor what a shulker
 * box holds, which the mod does not look into.
 */
public final class ItemKey {
    private ItemKey() {
    }

    /** The item's id, which every key starts with. */
    public static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    public static String of(ItemStack stack) {
        StringBuilder key = new StringBuilder(id(stack));
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        if (name != null) {
            key.append("|name=").append(name.getString());
        }
        enchantments(key, stack.get(DataComponents.ENCHANTMENTS));
        enchantments(key, stack.get(DataComponents.STORED_ENCHANTMENTS));
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null) {
            potion.potion().ifPresent(held -> key.append("|potion=").append(held.getRegisteredName()));
        }
        return key.toString();
    }

    private static void enchantments(StringBuilder key, ItemEnchantments enchantments) {
        if (enchantments == null || enchantments.isEmpty()) {
            return;
        }
        TreeSet<String> sorted = new TreeSet<>();
        for (var entry : enchantments.entrySet()) {
            sorted.add(entry.getKey().getRegisteredName() + ":" + entry.getIntValue());
        }
        key.append("|ench=").append(String.join(",", sorted));
    }
}
