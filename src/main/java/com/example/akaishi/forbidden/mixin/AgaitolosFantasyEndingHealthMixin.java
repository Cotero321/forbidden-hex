package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.boss.guard.GuardedBoss;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional compatibility with FantasyEnding 2.7.20h's transformed health accessors. */
@Pseudo
@Mixin(targets = "com.mega.uom.util.entity.EntityASMUtil", remap = false)
abstract class AgaitolosFantasyEndingHealthMixin {
    @Inject(method = "special_getHealth(FLjava/lang/Object;)F", at = @At("HEAD"), cancellable = true, remap = false)
    private static void forbiddenHex$preserveBossHealth(float health, Object entity,
                                                         CallbackInfoReturnable<Float> callback) {
        if (entity instanceof GuardedBoss) {
            // This is the original getter result. Calling getHealth here would re-enter this hook.
            callback.setReturnValue(health);
        }
    }

    @Inject(method = {"special_isAlive(ZLjava/lang/Object;)Z", "special_isDeadOrDying(ZLjava/lang/Object;)Z"},
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void forbiddenHex$preserveBossLifeState(boolean original, Object entity,
                                                            CallbackInfoReturnable<Boolean> callback) {
        if (entity instanceof GuardedBoss) {
            callback.setReturnValue(original);
        }
    }

    @Inject(method = "getHealthDelta(Lnet/minecraft/world/entity/LivingEntity;)F",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void forbiddenHex$ignoreBossHealthDelta(LivingEntity entity,
                                                            CallbackInfoReturnable<Float> callback) {
        if (entity instanceof GuardedBoss) {
            // Also neutralizes delta values loaded from older saves or written directly to entity data.
            callback.setReturnValue(0.0F);
        }
    }

    @Inject(method = "setHealthDelta(Lnet/minecraft/world/entity/LivingEntity;F)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void forbiddenHex$blockBossHealthDelta(LivingEntity entity, float value, CallbackInfo callback) {
        if (entity instanceof GuardedBoss) {
            callback.cancel();
        }
    }
}
