package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A living territorial animal: pressure nearby players, then disengage and walk home. */
public final class WitheredHoglinEntity extends UpperWildAnimal implements GeoEntity {
    public enum TerritoryPhase { CALM, WARNING, CHASE, RETURN }
    private static final TerritoryPhase[] PHASES = TerritoryPhase.values();
    public static final float WIDTH = 1.70F, HEIGHT = 2.05F;
    public static final int WARNING_TICKS = 24, CHASE_TICKS = 120, REPATH_TICKS = 15;
    public static final int ATTACK_HIT_TICK = 9, ATTACK_POSE_TICKS = 17;
    public static final double WARNING_RADIUS = 7, TERRITORY_RADIUS = 18;
    private static final double NOTICE_SQ = WARNING_RADIUS * WARNING_RADIUS, LIMIT_SQ = TERRITORY_RADIUS * TERRITORY_RADIUS;
    private static final double HIT_DISTANCE_SQ = 2.7 * 2.7;
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(WitheredHoglinEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> ATTACK = SynchedEntityData.defineId(WitheredHoglinEntity.class, EntityDataSerializers.INT);
    private static final RawAnimation IDLE = loop("idle"), WALK = loop("walk"), RUN = loop("run");
    private static final RawAnimation UPSWING = RawAnimation.begin().thenPlay("animation.withered_hoglin.attack");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private final Map<UUID, LightningBolt> activeStrikeAttempts = new HashMap<>();
    private BlockPos home;
    private Player intruder;
    private int phaseTicks, pathWait, calmWait, attackCooldown, attackElapsed, lostSight, failedPaths;
    private int attackSequence, lastRenderedAttack;

    public WitheredHoglinEntity(EntityType<? extends WitheredHoglinEntity> type, Level level) {
        super(type, level, CropKind.POTATO);
        setPathfindingMalus(BlockPathTypes.LAVA, -1.0F);
        setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 12.0F);
        setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40.0).add(Attributes.ARMOR, 4.0)
                .add(Attributes.ATTACK_DAMAGE, 6.0).add(Attributes.MOVEMENT_SPEED, 0.22)
                .add(Attributes.FOLLOW_RANGE, 24.0).add(Attributes.KNOCKBACK_RESISTANCE, 0.55);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }
    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PHASE, (byte) 0);
        entityData.define(ATTACK, 0);
    }

    public TerritoryPhase territoryPhase() { return PHASES[entityData.get(PHASE)]; }
    public BlockPos territoryHome() { return home == null ? blockPosition() : home; }
    public int attackPoseId() { return entityData.get(ATTACK); }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (occupiedWithBreeding()) return;
        if (!activeStrikeAttempts.isEmpty()) activeStrikeAttempts.values().removeIf(LightningBolt::isRemoved);
        if (home == null) home = blockPosition().immutable();
        if (pathWait > 0) pathWait--;
        if (calmWait > 0) calmWait--;
        if (attackCooldown > 0) attackCooldown--;
        phaseTicks++;
        switch (territoryPhase()) {
            case CALM -> calm();
            case WARNING -> warn();
            case CHASE -> chase();
            case RETURN -> walkHome();
        }
    }

    @Override protected boolean safeToFeed() {
        return super.safeToFeed() && territoryPhase() == TerritoryPhase.CALM;
    }

    private void calm() {
        if (!inTerritory(position())) { returnHome(); return; }
        // Scan only loaded players, staggered across animals. No repeated per-tick path query.
        if (calmWait == 0 && (tickCount + getId()) % 10 == 0) {
            Player p = level().getNearestPlayer(getX(), getY(), getZ(), WARNING_RADIUS,
                    e -> e instanceof Player player && eligible(player) && !isFood(player.getMainHandItem()) && !isFood(player.getOffhandItem()) && hasLineOfSight(player));
            if (p != null) { startWarning(p); return; }
        }
        if (pathWait == 0 && getNavigation().isDone() && !isInWater()) {
            pathWait = 45 + random.nextInt(35);
            BlockPos next = home.offset(random.nextInt(13) - 6, 0, random.nextInt(13) - 6);
            // Only look at the nearby column; test up/down a few blocks for irregular terrain.
            if (!level().hasChunkAt(next)) return;
            for (int dy : new int[]{0, 1, -1, 2, -2}) {
                BlockPos feet = next.above(dy);
                if (level().getBlockState(feet.below()).isCollisionShapeFullBlock(level(), feet.below())
                        && level().getBlockState(feet).isAir() && level().getBlockState(feet.above()).isAir()) {
                    getNavigation().moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 0.8);
                    break;
                }
            }
        }
    }

    private boolean eligible(Player p) {
        return p != null && p.isAlive() && !p.isRemoved() && p.level() == level()
                && !p.isCreative() && !p.isSpectator() && !p.getAbilities().invulnerable
                && inTerritory(p.position()) && level().hasChunkAt(p.blockPosition());
    }
    private boolean inTerritory(Vec3 pos) {
        return pos.distanceToSqr(Vec3.atBottomCenterOf(territoryHome())) <= LIMIT_SQ;
    }
    private void enter(TerritoryPhase phase) {
        entityData.set(PHASE, (byte) phase.ordinal());
        phaseTicks = 0; pathWait = 0; failedPaths = 0; lostSight = 0;
    }
    private void startWarning(Player player) {
        intruder = player;
        getNavigation().stop();
        enter(TerritoryPhase.WARNING);
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.hostileSkill(
                        SoundEvents.HOGLIN_ANGRY, position(), 1.0F, 0.85F, true));
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.ANGRY_VILLAGER, getX(), getY() + HEIGHT + 0.12, getZ(), 2, 0.35, 0.12, 0.35, 0);
        }
    }
    private void warn() {
        if (!eligible(intruder) || !inTerritory(position()) || distanceToSqr(intruder) > NOTICE_SQ
                || !hasLineOfSight(intruder)) { returnHome(); return; }
        lookAt(intruder, 30, 25);
        if (phaseTicks >= WARNING_TICKS) {
            setTarget(intruder);
            enter(TerritoryPhase.CHASE);
        }
    }

    private void chase() {
        if (!eligible(intruder) || !inTerritory(position()) || phaseTicks >= CHASE_TICKS) { returnHome(); return; }
        boolean visible = hasLineOfSight(intruder);
        if (visible) lostSight = 0;
        else if (++lostSight >= 24) { returnHome(); return; }
        lookAt(intruder, 35, 35);
        if (attackPoseId() != 0) {
            attackElapsed++;
            if (attackElapsed == ATTACK_HIT_TICK && visible && distanceToSqr(intruder) <= HIT_DISTANCE_SQ) {
                doHurtTarget(intruder);
            }
            if (attackElapsed >= ATTACK_POSE_TICKS) entityData.set(ATTACK, 0);
            return;
        }
        if (visible && distanceToSqr(intruder) <= HIT_DISTANCE_SQ) {
            getNavigation().stop();
            if (attackCooldown == 0) {
                attackElapsed = 0;
                attackCooldown = 30;
                entityData.set(ATTACK, ++attackSequence);
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                        com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.mobAttack(
                                SoundEvents.HOGLIN_ATTACK, net.minecraft.sounds.SoundSource.HOSTILE, position(), 1.0F, 0.9F));
            }
            return;
        }
        if (pathWait == 0) {
            pathWait = REPATH_TICKS;
            if (!getNavigation().moveTo(intruder, 1.30)) {
                if (++failedPaths >= 3) returnHome();
            } else failedPaths = 0;
        }
    }
    private void returnHome() {
        if (territoryPhase() == TerritoryPhase.RETURN) return;
        entityData.set(ATTACK, 0);
        setTarget(null);
        intruder = null;
        getNavigation().stop();
        enter(TerritoryPhase.RETURN);
    }
    private void walkHome() {
        if (position().distanceToSqr(Vec3.atBottomCenterOf(home)) <= 2.25 * 2.25) {
            getNavigation().stop();
            enter(TerritoryPhase.CALM);
            calmWait = 60;
            pathWait = 65;
            return;
        }
        if (pathWait == 0) {
            // Stay out of the unloaded region; leave the home fixed if a path is obstructed.
            pathWait = 20;
            if (level().hasChunkAt(home) && !getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.0)) {
                pathWait = 50;
            }
        }
    }

    @Override public void thunderHit(ServerLevel level, LightningBolt bolt) {
        if (!WitheredHoglinLightning.isReal(bolt) || !isAlive()) return;
        activeStrikeAttempts.values().removeIf(LightningBolt::isRemoved);
        if (activeStrikeAttempts.putIfAbsent(bolt.getUUID(), bolt) == null
                && WitheredHoglinLightning.convert(this, level, bolt)) return;
        super.thunderHit(level, bolt);
    }

    float equipmentDropChance(EquipmentSlot slot) {
        return getEquipmentDropChance(slot);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean didHurt = super.hurt(source, amount);
        if (!level().isClientSide && didHurt && amount > 0 && isAlive()
                && territoryPhase() == TerritoryPhase.CALM && calmWait == 0
                && source.getEntity() instanceof Player player && eligible(player)
                && distanceToSqr(player) <= NOTICE_SQ && hasLineOfSight(player)) startWarning(player);
        return didHurt;
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (home != null) tag.putLong("ForbiddenHexTerritory", home.asLong());
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        home = tag.contains("ForbiddenHexTerritory", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("ForbiddenHexTerritory")) : null;
        intruder = null;
        setTarget(null);
        entityData.set(ATTACK, 0);
        attackCooldown = 0;
        enter(TerritoryPhase.CALM);
    }

    @Override public float getWalkTargetValue(BlockPos pos, LevelReader level) {
        return level.getBlockState(pos.below()).is(WitheredPigSpawns.GROUND) ? 10.0F : super.getWalkTargetValue(pos, level);
    }
    @Override protected SoundEvent getAmbientSound() { return SoundEvents.HOGLIN_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.HOGLIN_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.HOGLIN_DEATH; }

    private static RawAnimation loop(String name) { return RawAnimation.begin().thenLoop("animation.withered_hoglin." + name); }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 0, state -> {
            int hit = attackPoseId();
            if (hit != 0) {
                if (hit != lastRenderedAttack) { state.getController().forceAnimationReset(); lastRenderedAttack = hit; }
                return state.setAndContinue(UPSWING);
            }
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(territoryPhase() == TerritoryPhase.CHASE ? RUN : WALK);
        }));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }
}
