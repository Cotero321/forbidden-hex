package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.rework.ReworkTriggers;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 佑 (2026-11-26) for non-player protected targets (pets). Player overrides actuallyHurt without calling super,
 * so players settle in {@link ReworkPersonalWardMixin} after their own ward instead. Runs after ALL LivingDamage
 * subscribers; the brewing mixin wraps setHealth in the same method, a different call site.
 */
@Mixin(LivingEntity.class)
public abstract class ReworkGuardLinkLivingMixin {
    @WrapOperation(method="actuallyHurt",at=@At(value="INVOKE",target="Lnet/minecraftforge/common/ForgeHooks;onLivingDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F",remap=false))
    private float forbidden_hex$guardLink(LivingEntity victim, DamageSource source, float amount, Operation<Float> livingDamage) {
        float finalDamage=livingDamage.call(victim,source,amount);
        if (victim.level().isClientSide() || !victim.isAlive() || victim.isRemoved()) return finalDamage;
        float residual=com.example.akaishi.forbidden.magic.rework.ReworkGuardLink.settle(victim,source,finalDamage);
        ReworkTriggers.effectiveHit(victim,source,residual);
        return residual;
    }
}
