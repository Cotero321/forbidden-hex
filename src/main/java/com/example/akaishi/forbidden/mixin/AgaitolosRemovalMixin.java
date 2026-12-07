package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.boss.guard.GuardedBoss;
import com.example.akaishi.forbidden.boss.guard.GuardedBossPart;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class AgaitolosRemovalMixin {
    @Inject(method = "setRemoved", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$protectBossRemoval(Entity.RemovalReason reason, CallbackInfo callback) {
        Object entity = this;
        if (entity instanceof GuardedBoss boss && !boss.allowsRemoval(reason)
                || entity instanceof GuardedBossPart part && !part.allowsRemoval(reason)) {
            callback.cancel();
        }
    }
}
