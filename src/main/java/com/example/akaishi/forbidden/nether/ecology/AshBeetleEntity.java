package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.ArrayList;

public final class AshBeetleEntity extends UpperWildAnimal implements GeoEntity {
    public static final byte IDLE = 0, CRAWL = 1, GNAW = 2, TUCK = 3;
    private static final EntityDataAccessor<Byte> POSTURE = SynchedEntityData.defineId(AshBeetleEntity.class, EntityDataSerializers.BYTE);
    private static final RawAnimation[] CLIPS = {clip("idle"), clip("crawl"), clip("gnaw"), clip("tuck")};
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int tuckedUntil;

    public AshBeetleEntity(EntityType<? extends AshBeetleEntity> type, Level level) { super(type, level, CropKind.BEAN); }
    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 4).add(Attributes.MOVEMENT_SPEED, 0.16)
                .add(Attributes.FOLLOW_RANGE, 9);
    }
    private static RawAnimation clip(String name) { return RawAnimation.begin().thenLoop("animation.ash_beetle." + name); }
    @Override protected void defineSynchedData() { super.defineSynchedData(); entityData.define(POSTURE, IDLE); }
    public byte posture() { return entityData.get(POSTURE); }
    private void posture(byte value) { entityData.set(POSTURE, value); }
    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new FoldLegs());
        goalSelector.addGoal(2, new Browse());
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.60, 0.001F));
    }
    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source, amount)) return false;
        if (!level().isClientSide && isAlive()) tuckedUntil = tickCount + 60;
        return true;
    }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 2, state -> {
            int value = posture();
            return state.setAndContinue(CLIPS[value == IDLE && state.isMoving() ? CRAWL : value]);
        }));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    private final class FoldLegs extends Goal {
        private int nextScan;
        FoldLegs() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        private void sense(double distance) {
            if (tickCount < nextScan) return;
            nextScan = tickCount + 12 + random.nextInt(6);
            Player near = level().getNearestPlayer(getX(), getY(), getZ(), distance,
                    e -> e instanceof Player p && p.isAlive() && !p.isCreative() && !p.isSpectator() && hasLineOfSight(p));
            if (near != null) tuckedUntil = tickCount + 35;
        }
        @Override public boolean canUse() { sense(3.0); return tickCount < tuckedUntil; }
        @Override public boolean canContinueToUse() { sense(4.5); return tickCount < tuckedUntil; }
        @Override public void start() { getNavigation().stop(); posture(TUCK); }
        @Override public void stop() { posture(IDLE); }
    }

    private final class Browse extends Goal {
        private BlockPos food;
        private Path path;
        private int nextScan, stopAt, finishMeal;
        Browse() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        private boolean withinReach() {
            return position().distanceToSqr(Vec3.atBottomCenterOf(food)) <= 1.15 * 1.15;
        }
        @Override public boolean canUse() {
            if (tickCount < nextScan) return false;
            nextScan = tickCount + 100 + random.nextInt(70);
            BlockPos origin = blockPosition();
            var edible = new ArrayList<BlockPos>();
            for (BlockPos probe : BlockPos.betweenClosed(origin.offset(-3,-1,-3), origin.offset(3,1,3))) {
                if (level().hasChunkAt(probe) && level().getBlockState(probe).is(AshBeetleSpawns.FOOD)) edible.add(probe.immutable());
            }
            edible.sort(Comparator.comparingDouble(p -> position().distanceToSqr(Vec3.atBottomCenterOf(p))));
            int attempts = 0;
            for (BlockPos candidate : edible) {
                food = candidate;
                if (withinReach()) { path = null; return true; }
                var approach = new ArrayList<BlockPos>();
                for (Direction side : Direction.Plane.HORIZONTAL) approach.add(food.relative(side));
                approach.sort(Comparator.comparingDouble(p -> position().distanceToSqr(Vec3.atBottomCenterOf(p))));
                // Head directly to passable food so a short path does not stop outside feeding reach.
                approach.add(0, food);
                for (BlockPos destination : approach) {
                    if (!level().hasChunkAt(destination) || !level().getFluidState(destination).isEmpty()
                            || !level().getBlockState(destination.below()).isFaceSturdy(level(), destination.below(), Direction.UP)
                            || level().getBlockCollisions(AshBeetleEntity.this, getType().getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(destination))).iterator().hasNext()) continue;
                    path = getNavigation().createPath(destination, 0);
                    if (path != null && path.canReach() && path.getEndNode() != null
                            && path.getEndNode().asBlockPos().equals(destination)) return true;
                    if (++attempts >= 2) return false;
                }
            }
            return false;
        }
        @Override public void start() {
            finishMeal = 0; stopAt = tickCount + 110;
            if (path != null) { getNavigation().moveTo(path, 0.75); posture(CRAWL); }
        }
        @Override public boolean canContinueToUse() {
            return tickCount < stopAt && level().hasChunkAt(food) && level().getBlockState(food).is(AshBeetleSpawns.FOOD)
                    && (finishMeal > 0 ? tickCount < finishMeal : withinReach() || !getNavigation().isDone());
        }
        @Override public void tick() {
            if (finishMeal == 0 && withinReach()) {
                getNavigation().stop(); posture(GNAW);
                finishMeal = tickCount + 30 + random.nextInt(18);
            }
            if (finishMeal > 0) getLookControl().setLookAt(food.getX()+0.5, food.getY()+0.24, food.getZ()+0.5);
        }
        @Override public void stop() { getNavigation().stop(); posture(IDLE); food = null; path = null; }
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 0.86F; }
    @Override protected float getSoundVolume() { return 0.50F; }
}