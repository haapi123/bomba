package com.betterloka.slotlock;

import com.betterloka.BetterLoka;
import com.betterloka.config.BetterLokaConfig;
import com.betterloka.gui.HelperUi;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Slot Lock: keeps what the player has locked from being thrown away or put in a chest by mistake.
 *
 * <p>All it ever does is leave the player's own click or key press unsent. It never moves an item,
 * clicks a slot or sends anything of its own, and it looks only at the player's own inventory.
 * {@link LockRules} decides which clicks; this reads the game for it.
 */
public final class SlotLock {
    /** The offhand's place in the player's inventory, and how many places there are that can be locked. */
    public static final int OFFHAND = Inventory.SLOT_OFFHAND;
    public static final int SLOTS = OFFHAND + 1;

    public static final int ITEM_COLOR = 0xFF7FD8FF;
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

    public boolean itemLocked(ItemStack stack) {
        if (stack.isEmpty() || config.lockedItems().isEmpty()) {
            return false;
        }
        String id = ItemKey.id(stack);
        String key = null;
        for (BetterLokaConfig.LockedItem item : config.lockedItems()) {
            if (item == null || !id.equals(item.item())) {
                continue;
            }
            if (key == null) {
                key = ItemKey.of(stack);
            }
            if (key.equals(item.key())) {
                return true;
            }
        }
        return false;
    }

    /** For the settings page: whether an item is one of those locked with the key. */
    public static boolean isItemLocked(ItemStack stack) {
        return instance != null && instance.itemLocked(stack);
    }

    /** A picture for a locked item. */
    public static ItemStack icon(BetterLokaConfig.LockedItem item) {
        Identifier id = item.item() == null ? null : Identifier.tryParse(item.item());
        return id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(id));
    }

    private boolean locked(Player player, InteractionHand hand) {
        int slot = hand == InteractionHand.OFF_HAND ? OFFHAND : player.getInventory().getSelectedSlot();
        ItemStack stack = player.getItemInHand(hand);
        return config.slotLockEnabled() && !stack.isEmpty() && (config.slotLocked(slot) || itemLocked(stack));
    }

    /** The place of a menu's slot in the player's own inventory, or -1 if it is not one of theirs. */
    private static int own(Slot slot) {
        return slot != null && slot.container instanceof Inventory && slot.getContainerSlot() >= 0
                && slot.getContainerSlot() < SLOTS ? slot.getContainerSlot() : -1;
    }

    // --- the clicks ---

    /** Asked before a click in a container is sent. @return whether to leave it unsent */
    public static boolean stopsClick(int slotId, int button, ContainerInput input, Player player) {
        SlotLock lock = instance;
        if (lock == null || !lock.config.slotLockEnabled()
                || lock.config.lockedSlotCount() == 0 && lock.config.lockedItems().isEmpty()) {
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
        ItemStack swapped = input == ContainerInput.SWAP && (button >= 0 && button < 9 || button == OFFHAND)
                ? player.getInventory().getItem(button) : ItemStack.EMPTY;
        boolean gathers = false;
        if (input == ContainerInput.PICKUP_ALL && !carried.isEmpty()) {
            for (Slot other : menu.slots) {
                int at = own(other);
                gathers |= at >= 0 && config.slotLocked(at) && ItemStack.isSameItemSameComponents(carried, other.getItem());
            }
        }
        // What is picked up goes back to an empty slot when the window closes. Taken from the hotbar or
        // the rows it leaves one behind; taken off as armour, it needs one there already.
        boolean room = place < 36 || player.getInventory().getFreeSlot() >= 0;
        return new LockRules.Click(slot == null, place >= 0, place >= 0 && !in.isEmpty() && config.slotLocked(place),
                itemLocked(in), !carried.isEmpty(), itemLocked(carried), ItemStack.isSameItemSameComponents(carried, in),
                carried.has(DataComponents.BUNDLE_CONTENTS) || in.has(DataComponents.BUNDLE_CONTENTS),
                !swapped.isEmpty() && config.slotLocked(button), itemLocked(swapped), gathers,
                menu instanceof InventoryMenu, room);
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

    /** The key, pressed in the world: locks what is in the hand, or lets it go. */
    public void toggleHeld() {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            toggle(client.player.getMainHandItem());
        }
    }

    /** The key, pressed over a slot of an open window. @return whether it did anything */
    public static boolean toggleHovered(Slot slot) {
        SlotLock lock = instance;
        if (lock == null || own(slot) < 0 || !slot.hasItem()) {
            return false;
        }
        lock.toggle(slot.getItem());
        return true;
    }

    private void toggle(ItemStack stack) {
        Minecraft client = Minecraft.getInstance();
        Component said;
        if (stack.isEmpty()) {
            said = Component.translatable("betterloka.slotlock.empty_hand").withStyle(ChatFormatting.GRAY);
        } else {
            String name = stack.getHoverName().getString();
            String key = ItemKey.of(stack);
            boolean unlocked = config.unlockItem(key);
            if (!unlocked) {
                config.lockItem(new BetterLokaConfig.LockedItem(key, ItemKey.id(stack), name));
                // Locking something says the player wants it kept, whatever the switch was left at.
                if (!config.slotLockEnabled()) {
                    config.setSlotLockEnabled(true);
                }
            }
            said = Component.translatable(unlocked ? "betterloka.slotlock.item_unlocked" : "betterloka.slotlock.item_locked",
                    name).withStyle(unlocked ? ChatFormatting.GRAY : ChatFormatting.AQUA);
            client.getSoundManager().play(SimpleSoundInstance.forUI(
                    unlocked ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE, 1.6F, 0.4F));
        }
        client.player.sendOverlayMessage(said);
    }

    // --- the padlocks ---

    /** Over a slot of an open container, once its item is drawn. */
    public static void drawOn(GuiGraphicsExtractor context, Slot slot) {
        SlotLock lock = instance;
        int place = own(slot);
        if (lock != null && place >= 0 && lock.config.slotLockEnabled()) {
            lock.mark(context, slot.x, slot.y, place, slot.getItem());
        }
    }

    private void mark(GuiGraphicsExtractor context, int x, int y, int place, ItemStack stack) {
        if (config.slotLocked(place)) {
            padlock(context, x - 1, y - 1, HelperUi.GOLD);
        } else if (itemLocked(stack)) {
            padlock(context, x - 1, y - 1, ITEM_COLOR);
        }
    }

    private void renderHotbar(GuiGraphicsExtractor context) {
        Minecraft client = Minecraft.getInstance();
        if (!config.slotLockEnabled() || client.player == null || client.player.isSpectator()
                || client.gui.hud.isHidden()) {
            return;
        }
        Inventory inventory = client.player.getInventory();
        int centre = context.guiWidth() / 2;
        int y = context.guiHeight() - 19;
        for (int i = 0; i < 9; i++) {
            mark(context, centre - 88 + i * 20, y, i, inventory.getItem(i));
        }
        ItemStack off = inventory.getItem(OFFHAND);
        if (!off.isEmpty()) {
            mark(context, client.player.getMainArm() == HumanoidArm.RIGHT ? centre - 117 : centre + 101, y, OFFHAND, off);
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
