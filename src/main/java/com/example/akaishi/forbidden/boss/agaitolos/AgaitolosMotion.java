package com.example.akaishi.forbidden.boss.agaitolos;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class AgaitolosMotion {
    private AgaitolosMotion() { }
    static PathNavigation createNavigation(AgaitolosEntity boss, Level level) {
        FlyingPathNavigation path = new FlyingPathNavigation(boss, level);
        path.setCanOpenDoors(false);
        path.setCanFloat(true);
        return path;
    }
    static boolean causeFallDamage(AgaitolosEntity boss, float distance, float multiplier, DamageSource source) {
        return false;
    }
    static void travel(AgaitolosEntity boss, Vec3 input) {
        if (boss.isControlledByLocalInstance()) {
            boss.moveRelative(.02F, input);
            boss.move(MoverType.SELF, boss.getDeltaMovement());
            boss.setDeltaMovement(boss.getDeltaMovement().scale(boss.isInWater() ? .8 : boss.isInLava() ? .5 : .91));
        }
        boss.calculateEntityAnimation(false);
    }
    /** Vanilla compares 3D squared distance. Cancel only the measured height difference, not horizontal range. */
    static double meleeAttackRangeSqr(AgaitolosEntity boss, LivingEntity other) {
        double dy = other.getY() - boss.getY();
        return Math.abs(dy) <= 1.75 && boss.hasLineOfSight(other) ? 9 + dy * dy : -1;
    }
}
