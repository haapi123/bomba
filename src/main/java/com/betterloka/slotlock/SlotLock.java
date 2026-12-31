package com.betterloka.slotlock;

import com.betterloka.BetterLoka;
import com.betterloka.config.BetterLokaConfig;
import com.betterloka.gui.HelperUi;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Set;

/**
 * Slot Lock: keeps what is in the slots the player has locked from being thrown away or put in a chest
 * by mistake. The key and the settings page put on the same lock, through {@link #set}.
 *
 * <p>All it ever does is leave the player's own click or key press unsent. It never moves an item,
 * clicks a slot or sends anything of its own, and it looks only at the player's own inventory.
 * {@link LockRules} decides which clicks; this reads the game for it.
 */
public final class SlotLock {
    /** The offhand's place in the player's inventory, and how many places there are that can be locked. */
    public static final int OFFHAND = Inventory.SLOT_OFFHAND;
    public static final int SLOTS = OFFHAND + 1;

    private static final long TELL_EVERY_MILLIS = 400;

    private static SlotLock instance;

    private final BetterLokaConfig config;
    private long toldAt;

    public SlotLock(BetterLokaConfig config) {
        this.config = config;
    }

    public void register() {
        instance = this;
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(BetterLoka.MOD_ID, "slot_lock"),
                (context, tick) -> renderHotbar(context));
        // An item frame or an armour stand takes what is in the hand.
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && (entity instanceof ItemFrame || entity instanceof ArmorStand)
                    && player == Minecraft.getInstance().player && locked(player, hand)) {
                tell();
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
    }

    // --- what is locked ---

    /** Whether a place in the player's inventory is locked and has something in it. */
    private boolean held(Player player, int place) {
        return config.slotLocked(place) && !player.getInventory().getItem(place).isEmpty();
    }

    private boolean locked(Player player, InteractionHand hand) {
        return config.slotLockEnabled()
                && held(player, hand == InteractionHand.OFF_HAND ? OFFHAND : player.getInventory().getSelectedSlot());
    }

    /**
     * Until 0.69 the key locked an item wherever it was, apart from the slots. Those locks become slot
     * locks once, on the slots their items are in.
     */
    public void moveOldItemLocks() {
        Player player = Minecraft.getInstance().player;
        if (config.oldItemLocks().isEmpty() || player == null || player.getInventory().isEmpty()) {
            return;
        }
        Set<String> keys = new HashSet<>(config.oldItemLocks());
        for (int place = 0; place < SLOTS; place++) {
            ItemStack stack = player.getInventory().getItem(place);
            if (!stack.isEmpty() && keys.contains(ItemKey.of(stack))) {
                config.setSlotLocked(place, true);
            }
        }
        config.forgetOldItemLocks();
    }

    /** The place of a menu's slot in the player's own inventory, or -1 if it is not one of theirs. */
    private static int own(Slot slot) {
        if (slot == null || !(slot.container instanceof Inventory)) {
            return -1;
        }
        int place = slot.getContainerSlot();
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof CreativeModeInventoryScreen creative && creative.isInventoryOpen()
                && client.player != null && place >= 0 && place < client.player.inventoryMenu.slots.size()) {
            // The creative inventory numbers its slots as the survival window does, not as the inventory.
            place = client.player.inventoryMenu.slots.get(place).getContainerSlot();
        }
        return place >= 0 && place < SLOTS ? place : -1;
    }

    // --- the clicks ---

    /** Asked before a click in a container is sent. @return whether to leave it unsent */
    public static boolean stopsClick(int slotId, int button, ContainerInput input, Player player) {
        SlotLock lock = instance;
        if (lock == null || !lock.config.slotLockEnabled() || lock.config.lockedSlotCount() == 0) {
            return false;
        }
        boolean stops = LockRules.stops(LockRules.Action.valueOf(input.name()), lock.read(slotId, button, input, player));
        if (stops) {
            lock.tell();
        }
        return stops;
    }

    private LockRules.Click read(int slotId, int button, ContainerInput input, Player player) {
        AbstractContainerMenu menu = player.containerMenu;
        Slot slot = slotId >= 0 && slotId < menu.slots.size() ? menu.slots.get(slotId) : null;
        int place = own(slot);
        ItemStack in = slot == null ? ItemStack.EMPTY : slot.getItem();
        ItemStack carried = menu.getCarried();
        boolean swapHeld = input == ContainerInput.SWAP && (button >= 0 && button < 9 || button == OFFHAND)
                && held(player, button);
        boolean gathers = false;
        if (input == ContainerInput.PICKUP_ALL && !carried.isEmpty()) {
            for (Slot other : menu.slots) {
                int at = own(other);
                gathers |= at >= 0 && config.slotLocked(at) && ItemStack.isSameItemSameComponents(carried, other.getItem());
            }
        }
        return new LockRules.Click(place >= 0 && !in.isEmpty() && config.slotLocked(place), !carried.isEmpty(),
                ItemStack.isSameItemSameComponents(carried, in),
                carried.has(DataComponents.BUNDLE_CONTENTS) || in.has(DataComponents.BUNDLE_CONTENTS), swapHeld, gathers);
    }

    /** Asked before the drop key throws what is in the hand. @return whether to leave it unthrown */
    public static boolean stopsDrop(Player player) {
        SlotLock lock = instance;
        if (lock == null || !lock.locked(player, InteractionHand.MAIN_HAND)) {
            return false;
        }
        lock.tell();
        return true;
    }

    /** Asked before the offhand key swaps the two hands. @return whether to leave them as they are */
    public static boolean stopsHandSwap() {
        SlotLock lock = instance;
        Player player = Minecraft.getInstance().player;
        if (lock == null || player == null || !LockRules.stopsHandSwap(lock.locked(player, InteractionHand.MAIN_HAND),
                lock.locked(player, InteractionHand.OFF_HAND))) {
            return false;
        }
        lock.tell();
        return true;
    }

    /** Says a lock stopped something: over the hotbar, and with a dull knock. */
    private void tell() {
        long now = System.currentTimeMillis();
        if (now - toldAt < TELL_EVERY_MILLIS) {
            return;
        }
        toldAt = now;
        Minecraft client = Minecraft.getInstance();
        client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.CHEST_LOCKED, 1.3F, 0.35F));
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.translatable("betterloka.slotlock.stopped")
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    // --- locking ---

    /** The key, pressed in the world: locks the slot in the hand, or lets it go. */
    public void toggleHeld() {
        Player player = Minecraft.getInstance().player;
        if (player != null) {
            toggle(player.getInventory().getSelectedSlot());
        }
    }

    /** The key, pressed over a slot of an open window. @return whether it did anything */
    public static boolean toggleHovered(Slot slot) {
        int place = own(slot);
        if (instance == null || place < 0) {
            return false;
        }
        toggle(place);
        return true;
    }

    /** Locks a slot, or lets it go. @return whether it is locked now */
    public static boolean toggle(int place) {
        boolean locked = instance != null && !instance.config.slotLocked(place);
        set(place, locked);
        return locked;
    }

    /**
     * The one way a slot is locked or let go: the key in the world, the key over a slot and a click on
     * the settings page all come here, so all three do the same.
     */
    public static void set(int place, boolean locked) {
        SlotLock lock = instance;
        if (lock == null || lock.config.slotLocked(place) == locked) {
            return;
        }
        lock.config.setSlotLocked(place, locked);
        // Locking something says the player wants it kept, whatever the switch was left at.
        if (locked && !lock.config.slotLockEnabled()) {
            lock.config.setSlotLockEnabled(true);
        }
        Minecraft client = Minecraft.getInstance();
        client.getSoundManager().play(SimpleSoundInstance.forUI(
                locked ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_TRAPDOOR_OPEN, 1.6F, 0.4F));
        if (client.player != null) {
            ItemStack stack = client.player.getInventory().getItem(place);
            String key = locked ? "betterloka.slotlock.locked" : "betterloka.slotlock.unlocked";
            client.player.sendOverlayMessage((stack.isEmpty() ? Component.translatable(key + "_empty")
                    : Component.translatable(key, stack.getHoverName().getString()))
                    .withStyle(locked ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        }
    }

    // --- the padlocks ---

    /** Over a slot of an open container, once its item is drawn. */
    public static void drawOn(GuiGraphicsExtractor context, Slot slot) {
        SlotLock lock = instance;
        int place = own(slot);
        if (lock != null && place >= 0 && lock.config.slotLockEnabled()) {
            lock.mark(context, slot.x, slot.y, place);
        }
    }

    private void mark(GuiGraphicsExtractor context, int x, int y, int place) {
        if (config.slotLocked(place)) {
            padlock(context, x - 1, y - 1, HelperUi.GOLD);
        }
    }

    private void renderHotbar(GuiGraphicsExtractor context) {
        Minecraft client = Minecraft.getInstance();
        if (!config.slotLockEnabled() || client.player == null || client.player.isSpectator()
                || client.gui.hud.isHidden()) {
            return;
        }
        int centre = context.guiWidth() / 2;
        int y = context.guiHeight() - 19;
        for (int i = 0; i < 9; i++) {
            mark(context, centre - 88 + i * 20, y, i);
        }
        if (!client.player.getInventory().getItem(OFFHAND).isEmpty()) {
            mark(context, client.player.getMainArm() == HumanoidArm.RIGHT ? centre - 117 : centre + 101, y, OFFHAND);
        }
    }

    /** A small padlock, seven pixels by eight, dark-edged so it shows on any item. */
    public static void padlock(GuiGraphicsExtractor context, int x, int y, int color) {
        int edge = 0xE0101010;
        context.fill(x + 1, y, x + 6, y + 4, edge);
        context.fill(x, y + 3, x + 7, y + 8, edge);
        // The shackle, then the body with its keyhole.
        context.fill(x + 2, y + 1, x + 5, y + 2, color);
        context.fill(x + 2, y + 2, x + 3, y + 4, color);
        context.fill(x + 4, y + 2, x + 5, y + 4, color);
        context.fill(x + 1, y + 4, x + 6, y + 7, color);
        context.fill(x + 3, y + 5, x + 4, y + 6, edge);
    }
}
