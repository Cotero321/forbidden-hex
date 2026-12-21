package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.UUID;

/** Living livestock defend against their own player attacker, without a player search or herd alarm. */
public abstract class DefensiveLivestockEntity extends Animal {
    public static final int DEFENSE_DURATION = 300;
    public static final double DEFENSE_DISTANCE = 24.0;
    public static final int ATTACK_INTERVAL = 20;
    public static final int ATTACK_WINDUP = 4;
    private static final int ATTACK_POSE_LENGTH = 12;

    @Nullable private Player defenderAgainst;
    @Nullable private DefenseMeleeGoal defenseMelee;
    private int defenseTicks;
    private int attackCooldown;
    private int attackPoseTicks;
    private int nonPlayerPanicTicks;

    protected DefensiveLivestockEntity(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    /** Call during the species' registerGoals, after Float/Panic and before breeding/temptation. */
    protected final void registerDefenseGoal(int priority, double speed) {
        defenseMelee = new DefenseMeleeGoal(speed);
        goalSelector.addGoal(priority, defenseMelee);
    }

    public final boolean hasActiveDefense() {
        return defenseTicks > 0 && validAttacker(defenderAgainst) && getTarget() == defenderAgainst;
    }

    public final boolean isDefenseAttackActive() {
        return attackPoseTicks > 0;
    }

    public final int defenseTicksRemaining() {
        return defenseTicks;
    }

    /** Fire/freezing and non-player damage retain a genuine escape path above the combat goal. */
    protected final boolean shouldPanicInsteadOfDefending() {
        return isOnFire() || isFreezing() || nonPlayerPanicTicks > 0 || !hasActiveDefense();
    }

    protected final boolean hasRecentNonPlayerDamage() {
        return nonPlayerPanicTicks > 0;
    }

    private boolean validAttacker(@Nullable Player player) {
        return player != null && isAlive() && player.isAlive() && !player.isRemoved()
                && player.level() == level() && !player.isCreative() && !player.isSpectator()
                && !player.getAbilities().invulnerable
                && distanceToSqr(player) <= DEFENSE_DISTANCE * DEFENSE_DISTANCE;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        float healthBefore = getHealth();
        float absorptionBefore = getAbsorptionAmount();
        boolean accepted = super.hurt(source, amount);
        if (!level().isClientSide && accepted && amount > 0 && isAlive()
                && (getHealth() < healthBefore || getAbsorptionAmount() < absorptionBefore)) {
            if (source.getEntity() instanceof Player player && validAttacker(player)) {
                if (defenderAgainst != player) clearDefense();
                defenderAgainst = player;
                defenseTicks = DEFENSE_DURATION;
                nonPlayerPanicTicks = 0;
                setTarget(player);
            } else {
                // A creative player still cannot become a combat target; the animal can escape.
                clearDefense();
                nonPlayerPanicTicks = 100;
            }
        }
        return accepted;
    }

    @Override
    public void tick() {
        if (!level().isClientSide) {
            if (attackCooldown > 0) attackCooldown--;
            if (nonPlayerPanicTicks > 0) nonPlayerPanicTicks--;
            if (defenseTicks > 0) defenseTicks--;
            if (defenderAgainst != null && !hasActiveDefense()) clearDefense();
            if (attackPoseTicks > 0 && --attackPoseTicks == 0) onDefenseAttackPose(false);
        }
        super.tick();
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Combat is deliberately local to the current encounter, not a permanent saved player grudge.
        clearDefense();
        attackCooldown = 0;
        nonPlayerPanicTicks = 0;
    }

    private void clearDefense() {
        Player previous = defenderAgainst;
        defenderAgainst = null;
        defenseTicks = 0;
        if (defenseMelee != null) defenseMelee.cancelWindup();
        if (getTarget() == previous) {
            setTarget(null);
            getNavigation().stop();
        }
        // Do not resume vanilla hurt-by panic against the very same expired player grudge.
        if (getLastHurtByMob() == previous) setLastHurtByMob(null);
    }

    /** Species sync their visual attack state only when this changes, independently of server damage. */
    protected void onDefenseAttackPose(boolean active) { }

    private void setAttackPose(boolean active) {
        boolean changed = (attackPoseTicks > 0) != active;
        attackPoseTicks = active ? ATTACK_POSE_LENGTH : 0;
        if (changed) onDefenseAttackPose(active);
    }

    private double attackReachSqr(LivingEntity target) {
        double reach = getBbWidth() + target.getBbWidth() + 0.2;
        return reach * reach;
    }

    private boolean validContact(LivingEntity target) {
        return target == defenderAgainst && target == getTarget() && hasActiveDefense()
                && !isOnFire() && !isFreezing() && !isInWaterOrBubble()
                && distanceToSqr(target) <= attackReachSqr(target) && hasLineOfSight(target);
    }

    /** No caller can bypass attacker identity, line of sight or reach when applying a livestock strike. */
    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        boolean hit = !level().isClientSide && target instanceof LivingEntity living && validContact(living)
                && super.doHurtTarget(target);
        if (hit) {
            var sound = getAmbientSound();
            if (sound != null) {
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                        com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.mobAttack(
                                sound, net.minecraft.sounds.SoundSource.NEUTRAL, position(), 0.8F, 1.0F));
            }
        }
        return hit;
    }

    private final class DefenseMeleeGoal extends MeleeAttackGoal {
        @Nullable private UUID pendingTarget;
        private int windupTicks;

        DefenseMeleeGoal(double speed) {
            super(DefensiveLivestockEntity.this, speed, true);
        }

        private boolean canDefendNow() {
            return hasActiveDefense() && !isOnFire() && !isFreezing() && !isInWaterOrBubble();
        }

        @Override public boolean canUse() {
            return canDefendNow() && super.canUse();
        }

        @Override public boolean canContinueToUse() {
            return canDefendNow() && super.canContinueToUse();
        }

        @Override public void stop() {
            cancelWindup();
            super.stop();
        }

        void cancelWindup() {
            pendingTarget = null;
            windupTicks = 0;
            setAttackPose(false);
        }

        @Override protected double getAttackReachSqr(LivingEntity target) {
            return attackReachSqr(target);
        }

        @Override protected void checkAndPerformAttack(LivingEntity target, double distanceSqr) {
            if (!canDefendNow()) {
                cancelWindup();
                return;
            }
            if (windupTicks > 0) {
                getNavigation().stop();
                if (!target.getUUID().equals(pendingTarget)) {
                    cancelWindup();
                } else if (--windupTicks == 0) {
                    pendingTarget = null;
                    // Recheck the live target at contact; cancelled swings never become delayed damage.
                    if (validContact(target)) doHurtTarget(target);
                }
            } else if (attackCooldown == 0 && validContact(target)) {
                pendingTarget = target.getUUID();
                windupTicks = ATTACK_WINDUP;
                attackCooldown = ATTACK_INTERVAL;
                getNavigation().stop();
                setAttackPose(true);
            }
        }
    }
}
