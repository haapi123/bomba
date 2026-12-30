package com.betterloka.mixin;

import com.betterloka.slotlock.SlotLock;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Slot Lock: a click or a drop that would lose something locked is never made, nor sent. */
@Mixin(MultiPlayerGameMode.class)
abstract class SlotLockClickMixin {
    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void betterloka$keepLocked(int containerId, int slotId, int button, ContainerInput input, Player player,
                                       CallbackInfo ci) {
        if (SlotLock.stopsClick(slotId, button, input, player)) {
            ci.cancel();
        }
    }

    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
    private void betterloka$keepHeld(LocalPlayer player, boolean all, CallbackInfo ci) {
        if (SlotLock.stopsDrop(player)) {
            ci.cancel();
        }
    }
}
