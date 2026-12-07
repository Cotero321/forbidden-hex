package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class ReworkBreachArmorMixin {
    @Redirect(method = "getDamageAfterArmorAbsorb", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/damagesource/CombatRules;getDamageAfterAbsorb(FFF)F"))
    private float forbidden_hex$breachArmor(float damage, float armor, float toughness, DamageSource source, float incoming) {
        float effectiveArmor = ReworkDamageTypes.armorAfterBreach((LivingEntity) (Object) this, source, armor);
        return CombatRules.getDamageAfterAbsorb(damage, effectiveArmor, toughness);
    }
}
