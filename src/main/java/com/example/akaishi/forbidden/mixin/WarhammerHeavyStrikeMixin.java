package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.weapon.ForgedWeaponCombat;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class WarhammerHeavyStrikeMixin {
    @ModifyExpressionValue(method = "attack(Lnet/minecraft/world/entity/Entity;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getAttackStrengthScale(F)F"))
    private float forbiddenHex$captureAttackStrength(float strength,
            @Share("attackStrength") LocalFloatRef attackStrength) {
        attackStrength.set(strength);
        return strength;
    }

    // This invocation is the primary melee hit. Sweep targets use LivingEntity.hurt.
    @WrapOperation(method = "attack(Lnet/minecraft/world/entity/Entity;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean forbiddenHex$warhammerStrike(Entity target, DamageSource source, float damage,
            Operation<Boolean> hurt, @Share("attackStrength") LocalFloatRef attackStrength) {
        return ForgedWeaponCombat.primaryHit(target, source, damage, hurt, attackStrength.get());
    }
}
