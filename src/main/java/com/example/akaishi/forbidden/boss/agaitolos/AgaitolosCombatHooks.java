package com.example.akaishi.forbidden.boss.agaitolos;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class AgaitolosCombatHooks {
    static final int HURT_COOLDOWN_TICKS = 10;
    static final float MAX_HIT_DAMAGE = 12.0F;

    private AgaitolosCombatHooks() { }

    static boolean hurt(AgaitolosEntity boss, DamageSource source, float amount) {
        if (!(boss.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || boss.isRestingAtThrone() || boss.isIntroPlaying() || boss.isRespawning() || boss.isDeadOrDying()
                || !(amount > 0.0F) || source.is(DamageTypes.GENERIC_KILL)) return false;
        long now = level.getGameTime();
        if (now - boss.lastHurtGameTime < HURT_COOLDOWN_TICKS) {
            if (source.getEntity() instanceof ServerPlayer player) {
                boss.blockedHitFeedback.values().removeIf(tick -> now - tick >= HURT_COOLDOWN_TICKS);
                if (boss.blockedHitFeedback.putIfAbsent(player.getUUID(), now) == null) {
                    player.displayClientMessage(Component.translatable("boss.forbidden_hex.agaitolos.hit_cooldown")
                            .withStyle(ChatFormatting.GRAY), true);
                }
            }
            return false;
        }
        float before = boss.getHealth();
        boss.finalHitCapped = false;
        boolean applied = boss.doSuperHurt(source, Math.min(amount, MAX_HIT_DAMAGE));
        if (applied) {
            ++boss.appliedHurtSequence;
            float lost = before - boss.getHealth();
            if (lost > 0) {
                AgaitolosActionFx.hurtFeedback(boss);
                if (source.getEntity() instanceof ServerPlayer player) {
                    String key = amount > MAX_HIT_DAMAGE || boss.finalHitCapped
                            ? "boss.forbidden_hex.agaitolos.hit_capped" : "boss.forbidden_hex.agaitolos.hit";
                    player.displayClientMessage(Component.translatable(key,
                            String.format(java.util.Locale.ROOT, "%.1f", lost)).withStyle(ChatFormatting.AQUA), true);
                }
            }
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
