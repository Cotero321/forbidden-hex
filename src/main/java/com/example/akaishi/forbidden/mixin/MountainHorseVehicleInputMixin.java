package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.ecology.WitheredMountainHorseEntity;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MountainHorseVehicleInputMixin {
    @Shadow public ServerPlayer player;

    // This species accepts vanilla rider input, but never accepts a client vehicle position.
    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V"),
            cancellable = true)
    private void forbiddenHex$rejectMountainHorsePosition(ServerboundMoveVehiclePacket packet, CallbackInfo callback) {
        if (player.getVehicle() instanceof WitheredMountainHorseEntity) callback.cancel();
    }
}