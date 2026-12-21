package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Large undead biped. One server-controlled overhead swing with a single hit tick. */
public final class WitheredZoglinEntity extends Monster implements GeoEntity {
    public static final float WIDTH = 1.95F;
    public static final float HEIGHT = 3.25F;
    public static final int HIT_TICK = 12;
    public static final int ATTACK_TICKS = 22;
    private static final int ATTACK_COOLDOWN = 46;
    private static final int SCAN_INTERVAL = 10;
    private static final int REPATH_INTERVAL = 20;
    private static final int SIGHT_TIMEOUT = 100;
    private static final double ACQUIRE_RANGE = 16.0;
    private static final double MAX_CHASE_RANGE = 28.0;
    private static final double ATTACK_DISTANCE_SQ = 3.15 * 3.15;
    private static final EntityDataAccessor<Integer> ATTACK = SynchedEntityData.defineId(WitheredZoglinEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> PURSUING = SynchedEntityData.defineId(WitheredZoglinEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE = loop("idle"), WALK = loop("walk"), RUN = loop("run");
    private static final RawAnimation SLAM = RawAnimation.begin().thenPlay("animation.withered_zoglin.attack");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private int attackElapsed, attackCooldown, sequence, renderedAttack, pathWait, lostSight, failedPaths;
    private int handledHurtAt = -1;
    private int wanderWait = 45;
    private java.util.UUID birthBolt;

    public WitheredZoglinEntity(EntityType<? extends WitheredZoglinEntity> type, Level level) {
        super(type, level);
        setPathfindingMalus(BlockPathTypes.LAVA, -1.0F);
        setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 8.0F);
        setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 100.0).add(Attributes.ARMOR, 8.0)
                .add(Attributes.ATTACK_DAMAGE, 12.0).add(Attributes.MOVEMENT_SPEED, 0.19)
                .add(Attributes.FOLLOW_RANGE, MAX_CHASE_RANGE).add(Attributes.KNOCKBACK_RESISTANCE, 0.75);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }
    @Override public MobType getMobType() { return MobType.UNDEAD; }
    @Override public int getMaxSpawnClusterSize() { return 1; }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ATTACK, 0);
        entityData.define(PURSUING, false);
    }

    public int attackPoseId() { return entityData.get(ATTACK); }

    void ignoreBirthBolt(java.util.UUID id) { birthBolt = id; }

    @Override public void thunderHit(ServerLevel level, LightningBolt bolt) {
        if (!bolt.getUUID().equals(birthBolt)) super.thunderHit(level, bolt);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (attackCooldown > 0) attackCooldown--;
        if (pathWait > 0) pathWait--;
        var target = getTarget();
        if (target != null && !eligible(target, MAX_CHASE_RANGE)) {
            changeTarget(null);
            target = null;
        }
        if (attackPoseId() == 0 && handledHurtAt != getLastHurtByMobTimestamp()) {
            handledHurtAt = getLastHurtByMobTimestamp();
            var attacker = getLastHurtByMob();
            if (attacker != target && eligible(attacker, ACQUIRE_RANGE) && hasLineOfSight(attacker)) {
                changeTarget(attacker);
                target = getTarget();
            }
        }
        if (target == null) {
            if ((tickCount + getId()) % SCAN_INTERVAL == 0) acquireTarget();
            if (getTarget() == null && --wanderWait <= 0 && getNavigation().isDone()) {
                wanderWait = 70 + random.nextInt(60);
                var toward = LandRandomPos.getPos(this, 7, 3);
                if (toward != null && level().hasChunkAt(net.minecraft.core.BlockPos.containing(toward))) {
                    getNavigation().moveTo(toward.x, toward.y, toward.z, 0.75);
                }
            }
            return;
        }
        boolean visible = hasLineOfSight(target);
        if (visible) lostSight = 0;
        else if (++lostSight >= SIGHT_TIMEOUT) {
            changeTarget(null);
            return;
        }

        if (attackPoseId() != 0) {
            attackElapsed++;
            if (attackElapsed == HIT_TICK && visible && inReach(target)) doHurtTarget(target);
            if (attackElapsed >= ATTACK_TICKS) entityData.set(ATTACK, 0);
            return;
        }
        lookAt(target, 30, 25);
        if (visible && inReach(target)) {
            getNavigation().stop();
            if (attackCooldown == 0) {
                attackElapsed = 0;
                attackCooldown = ATTACK_COOLDOWN;
                entityData.set(ATTACK, ++sequence);
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                        com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.mobAttack(
                                SoundEvents.ZOGLIN_ATTACK, net.minecraft.sounds.SoundSource.HOSTILE, position(), 1.2F, 0.8F));
            }
        } else if (pathWait == 0) {
            pathWait = REPATH_INTERVAL;
            if (getNavigation().moveTo(target, 1.12)) failedPaths = 0;
            else if (++failedPaths >= 5) changeTarget(null);
        }
    }

    private void acquireTarget() {
        LivingEntity best = null;
        double distance = ACQUIRE_RANGE * ACQUIRE_RANGE;
        for (var candidate : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(ACQUIRE_RANGE, 6.0, ACQUIRE_RANGE),
                other -> eligible(other, ACQUIRE_RANGE))) {
            double next = distanceToSqr(candidate);
            if (next <= distance && hasLineOfSight(candidate)) {
                distance = next;
                best = candidate;
            }
        }
        if (best != null) changeTarget(best);
    }

    private boolean eligible(LivingEntity other, double range) {
        return other != null && other != this && other.isAlive() && !other.isSpectator() && other.isAttackable()
                && other.level() == level() && level().hasChunkAt(other.blockPosition()) && canAttack(other)
                && !(other instanceof Player player && (player.isCreative() || player.getAbilities().invulnerable))
                && distanceToSqr(other) <= range * range;
    }

    private boolean inReach(LivingEntity other) {
        return distanceToSqr(other) <= ATTACK_DISTANCE_SQ && Math.abs(other.getY() - getY()) <= 1.6;
    }

    private void changeTarget(LivingEntity next) {
        setTarget(next);
        // Respect the final Forge target event result.
        entityData.set(PURSUING, getTarget() != null);
        entityData.set(ATTACK, 0);
        lostSight = failedPaths = pathWait = 0;
        getNavigation().stop();
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        changeTarget(null);
        attackCooldown = attackElapsed = 0;
    }

    @Override public boolean checkSpawnRules(LevelAccessor world, MobSpawnType reason) {
        // Forge's second entity-side check is intentionally deterministic. Do not re-roll rarity here.
        return reason != MobSpawnType.NATURAL || world instanceof ServerLevel level
                && WitheredZoglinSpawns.isHabitat(level, blockPosition());
    }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.ZOGLIN_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.ZOGLIN_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.ZOGLIN_DEATH; }

    private static RawAnimation loop(String name) { return RawAnimation.begin().thenLoop("animation.withered_zoglin." + name); }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 0, state -> {
            int attack = attackPoseId();
            if (attack != 0) {
                if (attack != renderedAttack) {
                    state.getController().forceAnimationReset();
                    renderedAttack = attack;
                }
                return state.setAndContinue(SLAM);
            }
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(entityData.get(PURSUING) ? RUN : WALK);
        }));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }
}
