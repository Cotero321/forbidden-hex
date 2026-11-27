package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.rework.ReworkSeal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 封补全 (2026-11-27, Q3=B). Blaze shot (1 point): only the small-fireball spawn in BlazeAttackGoal.tick is cut
 * (its single addFreshEntity call, 1.20.1 bytecode offset 433). The same goal's melee, chase movement, charge state
 * and attack timer keep running, so the AI is never switched off. The unspawned fireball is never added to the level.
 */
@Mixin(targets = "net.minecraft.world.entity.monster.Blaze$BlazeAttackGoal")
public abstract class ReworkSealBlazeMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean forbidden_hex$sealShot(Level level, Entity entity) {
        if (entity instanceof SmallFireball ball && ball.getOwner() instanceof LivingEntity blaze
                && ReworkSeal.sealed(blaze, ReworkSeal.Ability.BLAZE_SHOOT)) return false;
        return level.addFreshEntity(entity);
    }
}
