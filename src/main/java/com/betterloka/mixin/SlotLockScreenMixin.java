package com.betterloka.mixin;

import com.betterloka.BetterLokaClient;
import com.betterloka.slotlock.SlotLock;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Slot Lock in an open container: the padlocks on the player's own slots, and its key over one. */
@Mixin(AbstractContainerScreen.class)
abstract class SlotLockScreenMixin {
    @Shadow
    protected Slot hoveredSlot;

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void betterloka$padlock(GuiGraphicsExtractor context, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        SlotLock.drawOn(context, slot);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void betterloka$lockHovered(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (BetterLokaClient.slotLockKey() != null && BetterLokaClient.slotLockKey().matches(event)
                && SlotLock.toggleHovered(hoveredSlot)) {
            cir.setReturnValue(true);
        }
    }
}
