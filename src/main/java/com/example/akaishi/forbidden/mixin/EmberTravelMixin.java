package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ember.GateNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class EmberTravelMixin {
    // Reject before POST_TELEPORT tickets, dismounting and the unconditional success return.
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",
            at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$relativeGateOnly(ServerLevel destination, double x, double y, double z,
                                               Set<RelativeMovement> relative, float yaw, float pitch,
                                               CallbackInfoReturnable<Boolean> cir) {
        if (GateNetwork.locked((ServerPlayer)(Object)this, destination)) cir.setReturnValue(false);
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$gateOnly(ServerLevel destination, double x, double y, double z, float yaw, float pitch,
                                       CallbackInfo ci) {
        if (GateNetwork.locked((ServerPlayer)(Object)this, destination)) ci.cancel();
    }
}
