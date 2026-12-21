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

/** Upper Nether feral undead; short lunge, with the hit resolved once on the server. */
public final class WitheredZombifiedPiglinEntity extends Monster implements GeoEntity {
    public static final float WIDTH = 0.82F;
    public static final float HEIGHT = 2.12F;
    public static final int HIT_TICK = 6;
    public static final int ATTACK_TICKS = 15;
    private static final int ATTACK_COOLDOWN = 26;
    private static final int SCAN_INTERVAL = 10;
    private static final int REPATH_INTERVAL = 20;
    private static final int SIGHT_TIMEOUT = 200;
    private static final double ACQUIRE_RANGE = 16.0;
    private static final double MAX_CHASE_RANGE = 30.0;
    private static final double ATTACK_DISTANCE_SQ = 1.78 * 1.78;
    private static final EntityDataAccessor<Integer> ATTACK = SynchedEntityData.defineId(WitheredZombifiedPiglinEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> PURSUING = SynchedEntityData.defineId(WitheredZombifiedPiglinEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> BABY = SynchedEntityData.defineId(WitheredZombifiedPiglinEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE = loop("idle"), WALK = loop("walk"), RUN = loop("run");
    private static final RawAnimation LUNGE = RawAnimation.begin().thenPlay("animation.withered_zombified_piglin.attack");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private int attackElapsed, attackCooldown, sequence, renderedAttack, pathWait, lostSight, failedPaths;
    private LivingEntity lungeTarget;
    private int handledHurtAt = -1;
    private int wanderWait = 45;
    private java.util.UUID birthBolt;

    public WitheredZombifiedPiglinEntity(EntityType<? extends WitheredZombifiedPiglinEntity> type, Level level) {
        super(type, level);
        setPathfindingMalus(BlockPathTypes.LAVA, -1.0F);
        setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 8.0F);
        setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 36.0).add(Attributes.ARMOR, 4.0)
                .add(Attributes.ATTACK_DAMAGE, 7.0).add(Attributes.MOVEMENT_SPEED, 0.26)
                .add(Attributes.FOLLOW_RANGE, MAX_CHASE_RANGE).add(Attributes.KNOCKBACK_RESISTANCE, 0.12);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }
    @Override public MobType getMobType() { return MobType.UNDEAD; }
    @Override public int getMaxSpawnClusterSize() { return 1; }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ATTACK, 0);
        entityData.define(PURSUING, false);
        entityData.define(BABY, false);
    }

    @Override public boolean isBaby() { return entityData.get(BABY); }
    @Override public void setBaby(boolean baby) { entityData.set(BABY, baby); }
    @Override public float getScale() { return isBaby() ? 0.62F : 1.0F; }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BABY.equals(key)) refreshDimensions();
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("IsBaby", isBaby());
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
        boolean visible = getSensing().hasLineOfSight(target);
        if (visible) lostSight = 0;
        else if (++lostSight >= SIGHT_TIMEOUT) {
            changeTarget(null);
            return;
        }

        if (attackPoseId() != 0) {
            attackElapsed++;
            if (attackElapsed == HIT_TICK && target == lungeTarget && visible && inReach(target)) doHurtTarget(target);
            if (attackElapsed >= ATTACK_TICKS) {
                entityData.set(ATTACK, 0);
                lungeTarget = null;
            }
            return;
        }
        lookAt(target, 30, 25);
        if (visible && inReach(target)) {
            getNavigation().stop();
            if (attackCooldown == 0) {
                attackElapsed = 0;
                lungeTarget = target;
                attackCooldown = ATTACK_COOLDOWN;
                entityData.set(ATTACK, ++sequence);
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                        com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.mobAttack(
                                SoundEvents.ZOMBIFIED_PIGLIN_ANGRY, net.minecraft.sounds.SoundSource.HOSTILE, position(), 0.72F, 1.05F));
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
            if (next <= distance && getSensing().hasLineOfSight(candidate)) {
                distance = next;
                best = candidate;
            }
        }
        if (best != null) changeTarget(best);
    }

    private boolean eligible(LivingEntity other, double range) {
        return other != null && other != this && other.isAlive() && !other.isSpectator() && other.isAttackable()
                && other.level() == level() && level().hasChunkAt(other.blockPosition()) && canAttack(other) && !other.isInvulnerable()
                && !(other instanceof Player player && (player.isCreative() || player.getAbilities().invulnerable))
                && distanceToSqr(other) <= range * range;
    }

    private boolean inReach(LivingEntity other) {
        return distanceToSqr(other) <= ATTACK_DISTANCE_SQ && Math.abs(other.getY() - getY()) <= 1.05;
    }

    private void changeTarget(LivingEntity next) {
        setTarget(next);
        // Respect the final Forge target event result.
        entityData.set(PURSUING, getTarget() != null);
        entityData.set(ATTACK, 0);
        lungeTarget = null;
        lostSight = failedPaths = pathWait = 0;
        getNavigation().stop();
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setBaby(tag.getBoolean("IsBaby"));
        changeTarget(null);
        attackCooldown = attackElapsed = 0;
    }

    @Override public boolean checkSpawnRules(LevelAccessor world, MobSpawnType reason) {
        // Forge's second entity-side check is intentionally deterministic. Do not re-roll rarity here.
        return reason != MobSpawnType.NATURAL || world instanceof ServerLevel level
                && WitheredZombifiedPiglinSpawns.isHabitat(level, blockPosition());
    }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.ZOMBIFIED_PIGLIN_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.ZOMBIFIED_PIGLIN_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.ZOMBIFIED_PIGLIN_DEATH; }

    private static RawAnimation loop(String name) { return RawAnimation.begin().thenLoop("animation.withered_zombified_piglin." + name); }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 0, state -> {
            int attack = attackPoseId();
            if (attack != 0) {
                if (attack != renderedAttack) {
                    state.getController().forceAnimationReset();
                    renderedAttack = attack;
                }
                return state.setAndContinue(LUNGE);
            }
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(entityData.get(PURSUING) ? RUN : WALK);
        }));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }
}
