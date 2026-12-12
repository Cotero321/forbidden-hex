package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ember.GateNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class EmberTravelMixin {
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$gateOnly(ServerLevel destination, double x, double y, double z, float yaw, float pitch,
                                       CallbackInfo ci) {
        if (GateNetwork.locked((ServerPlayer)(Object)this, destination)) ci.cancel();
    }
}
