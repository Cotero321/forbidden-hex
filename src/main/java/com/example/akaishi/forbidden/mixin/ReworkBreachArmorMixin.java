package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public abstract class ReworkBreachArmorMixin {
    @WrapOperation(method = "getDamageAfterArmorAbsorb", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/damagesource/CombatRules;getDamageAfterAbsorb(FFF)F"))
    private float forbidden_hex$breachArmor(float damage, float armor, float toughness, Operation<Float> original,
                                          @Local(argsOnly = true) DamageSource source) {
        float effectiveArmor = ReworkDamageTypes.armorAfterBreach((LivingEntity) (Object) this, source, armor);
        return original.call(damage, effectiveArmor, toughness);
    }
}
