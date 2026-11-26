package com.example.akaishi.forbidden.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.ForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 佑 (2026-11-26) for non-player protected targets (pets). Player overrides actuallyHurt without calling super,
 * so players settle in {@link ReworkPersonalWardMixin} after their own ward instead. Runs after ALL LivingDamage
 * subscribers; the brewing mixin redirects setHealth in the same method, a different call site.
 */
@Mixin(LivingEntity.class)
public abstract class ReworkGuardLinkLivingMixin {
    @Redirect(method="actuallyHurt",at=@At(value="INVOKE",target="Lnet/minecraftforge/common/ForgeHooks;onLivingDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F",remap=false))
    private float forbidden_hex$guardLink(LivingEntity victim, DamageSource source, float amount) {
        float finalDamage=ForgeHooks.onLivingDamage(victim,source,amount);
        if (victim.level().isClientSide() || !victim.isAlive() || victim.isRemoved()) return finalDamage;
        return com.example.akaishi.forbidden.magic.rework.ReworkGuardLink.settle(victim,source,finalDamage);
    }
}
