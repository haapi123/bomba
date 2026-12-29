package com.betterloka.mixin;

import com.betterloka.duel.DuelTracker;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What the server says of the player's own fight, handed to their duel statistics: hits (damage
 * events), crits (the crit animation on whoever they hit), sweeps (the sweep sound where they
 * stand) and the splash potions they throw. {@link DuelTracker} drops whatever is not the player's
 * own. Read only — nothing is changed or cancelled.
 *
 * <p>Each hook runs right after the handler has moved itself onto the game thread: a handler first
 * runs on the network thread, where that call throws to reschedule it, so this sees each packet once.
 */
@Mixin(ClientPacketListener.class)
abstract class DuelPacketsMixin {
    private static final String ON_GAME_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;"
            + "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;"
            + "Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

    @Inject(method = "handleAnimate", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void betterloka$animate(ClientboundAnimatePacket packet, CallbackInfo ci) {
        DuelTracker.onAnimate(packet.getId(), packet.getAction());
    }

    @Inject(method = "handleDamageEvent", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void betterloka$damage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        DuelTracker.onDamage(packet.entityId(), packet.sourceCauseId(), packet.sourceDirectId());
    }

    @Inject(method = "handleSoundEvent", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void betterloka$sound(ClientboundSoundPacket packet, CallbackInfo ci) {
        DuelTracker.onSound(packet.getSound().value().location(), packet.getX(), packet.getY(), packet.getZ());
    }

    /** A thrown splash potion: the spawn names its thrower, which is how the player's own are told apart. */
    @Inject(method = "handleAddEntity", at = @At("RETURN"))
    private void betterloka$addEntity(net.minecraft.network.protocol.game.ClientboundAddEntityPacket packet, CallbackInfo ci) {
        if (packet.getType() == net.minecraft.world.entity.EntityTypes.SPLASH_POTION
                && net.minecraft.client.Minecraft.getInstance().isSameThread()) {
            DuelTracker.onSplashPotion(packet.getId(), packet.getData());
        }
    }

    @Inject(method = "handleSetEntityData", at = @At("RETURN"))
    private void betterloka$entityData(net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
        if (net.minecraft.client.Minecraft.getInstance().isSameThread()) {
            DuelTracker.onEntityData(packet.id());
        }
    }

    // Titles, subtitles and the action bar: where the server says how a duel went.

    @Inject(method = "setTitleText", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void betterloka$title(ClientboundSetTitleTextPacket packet, CallbackInfo ci) {
        DuelTracker.onTitle(packet.text());
    }

    @Inject(method = "setSubtitleText", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void betterloka$subtitle(ClientboundSetSubtitleTextPacket packet, CallbackInfo ci) {
        DuelTracker.onTitle(packet.text());
    }

    @Inject(method = "setActionBarText", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void betterloka$actionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
        DuelTracker.onTitle(packet.text());
    }
}
