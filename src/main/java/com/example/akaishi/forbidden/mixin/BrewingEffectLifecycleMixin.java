package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosScaling;
import com.example.akaishi.forbidden.boss.guard.GuardedBoss;
import com.example.akaishi.forbidden.brewing.BrewingFumePharmacology;
import com.example.akaishi.forbidden.boss.chimera.ChimeraSkillDirector;
import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class BrewingEffectLifecycleMixin {
    @Shadow protected float lastHurt;

    @Inject(method = "getMaxHealth", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$keepQueenMaxHealth(CallbackInfoReturnable<Float> callback) {
        // Before a saved Queen joins the world, the original value is needed for health migration.
        if ((Object) this instanceof AgaitolosEntity queen && (queen.hasHealthMirror() || queen.isAddedToWorld())) {
            callback.setReturnValue((float) AgaitolosScaling.BASE_HEALTH);
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void forbiddenHex$chimeraBleedingTick(CallbackInfo callback) {
        ChimeraSkillDirector.tickBleeding((LivingEntity) (Object) this);
    }

    @Inject(method = "hurt", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/LivingEntity;lastHurt:F", opcode = Opcodes.PUTFIELD))
    private void forbiddenHex$captureChimeraBleedGate(DamageSource source, float amount, CallbackInfoReturnable<Boolean> callback) {
        ChimeraSkillDirector.captureBleedGate((LivingEntity) (Object) this, source, lastHurt);
    }

    @Inject(method = "hurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V"))
    private void forbiddenHex$restoreChimeraBleedGate(DamageSource source, float amount, CallbackInfoReturnable<Boolean> callback) {
        Float previous = ChimeraSkillDirector.restoreBleedGate((LivingEntity) (Object) this, source);
        if (previous != null) lastHurt = previous;
    }

    @Inject(method = "onEffectRemoved", at = @At("TAIL"))
    private void forbiddenHex$effectRemoved(MobEffectInstance effect, CallbackInfo callback) {
        BrewingFumePharmacology.removed((LivingEntity) (Object) this,
                BrewingFumePharmacology.typeOf(effect.getEffect()));
    }

    @WrapOperation(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void forbiddenHex$settleFinalDamage(LivingEntity victim, float health, Operation<Void> setHealth,
            @Local(argsOnly = true) DamageSource source) {
        float previousHealth = victim.getHealth();
        if (victim instanceof GuardedBoss boss && !victim.level().isClientSide()) {
            boss.applyFinalDamage(source, health);
        } else {
            setHealth.call(victim, health);
        }
        float loss = previousHealth - victim.getHealth();
        ChimeraEntity.settleGreedHealthDamage(victim, source, previousHealth);
        com.example.akaishi.forbidden.armor.ArmorTraitCombat.afterHealthLoss(victim, source, loss);
    }
}
