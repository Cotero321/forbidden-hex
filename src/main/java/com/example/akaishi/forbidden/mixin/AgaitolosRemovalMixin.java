package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class AgaitolosRemovalMixin {
    @Inject(method = "setRemoved", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$protectQueenRemoval(Entity.RemovalReason reason, CallbackInfo callback) {
        if ((Object) this instanceof AgaitolosEntity queen && !queen.allowsRemoval(reason)) callback.cancel();
    }
}
