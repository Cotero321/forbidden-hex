package com.example.akaishi.forbidden.boss.agaitolos;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class AgaitolosCombatHooks {
    private AgaitolosCombatHooks() { }

    static boolean hurt(AgaitolosEntity boss, DamageSource source, float amount) {
        if (boss.isIntroPlaying() || boss.isRespawning()) return false;
        boolean applied = boss.doSuperHurt(source, amount);
        if (applied) {
            ++boss.appliedHurtSequence;
            // The mark or orb may tick later in this same world tick. Revoke it before hurt() returns.
            if (!boss.level().isClientSide) AgaitolosPhaseMachine.checkPhaseAdvance(boss);
            if (source.getEntity() instanceof Player player && boss.canAttack(player)
                    && (boss.getTarget() == null || !boss.getTarget().isAlive())) boss.setTarget(player);
        }
        return applied;
    }

    static boolean canBeAffected(AgaitolosEntity boss, MobEffectInstance effect) {
        return effect.getEffect() == MobEffects.GLOWING;
    }

    static boolean doHurtTarget(AgaitolosEntity boss, Entity target) {
        return false;
    }

    static void performRangedAttack(AgaitolosEntity boss, LivingEntity target, float velocity) { }
}
