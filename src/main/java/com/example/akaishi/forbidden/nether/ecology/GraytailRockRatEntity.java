package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.BlockTags;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

public final class GraytailRockRatEntity extends UpperWildAnimal implements GeoEntity {
    public static final byte IDLE = 0, FORAGE = 1, ALERT = 2, SCURRY = 3;
    private static final EntityDataAccessor<Byte> POSTURE = SynchedEntityData.defineId(GraytailRockRatEntity.class, EntityDataSerializers.BYTE);
    private static final RawAnimation[] CLIPS = {clip("idle"), clip("forage"), clip("alert"), clip("scurry")};
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private Vec3 hurtFrom;
    private int hurtUntil;

    public GraytailRockRatEntity(EntityType<? extends GraytailRockRatEntity> type, Level world) { super(type, world, CropKind.BEAN); }
    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 6).add(Attributes.MOVEMENT_SPEED, 0.24)
                .add(Attributes.FOLLOW_RANGE, 12);
    }
    private static RawAnimation clip(String name) { return RawAnimation.begin().thenLoop("animation.graytail_rock_rat." + name); }
    @Override protected void defineSynchedData() { super.defineSynchedData(); entityData.define(POSTURE, IDLE); }
    public byte posture() { return entityData.get(POSTURE); }
    private void posture(byte value) { entityData.set(POSTURE, value); }
    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new SeekCover());
        goalSelector.addGoal(3, new FeedAtRest());
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.64, 0.001F));
    }
    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source, amount)) return false;
        if (!level().isClientSide && source.getSourcePosition() != null) {
            hurtFrom = source.getSourcePosition(); hurtUntil = tickCount + 45;
        }
        return true;
    }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 2, state -> {
            int pose = posture();
            if (pose == IDLE && state.isMoving()) {
                state.getController().setAnimationSpeed(0.60);
                return state.setAndContinue(CLIPS[SCURRY]);
            }
            state.getController().setAnimationSpeed(1.0);
            return state.setAndContinue(CLIPS[pose]);
        }));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    private final class FeedAtRest extends Goal {
        private int nextTry, end;
        private GraytailRockRatEntity feedingNeighbor;
        FeedAtRest() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() {
            if (tickCount < nextTry || !onGround()) return false;
            nextTry = tickCount + 40 + random.nextInt(80);
            return level().getBlockState(blockPosition().below()).is(GraytailRockRatSpawns.GROUND);
        }
        @Override public void start() { getNavigation().stop(); end = tickCount + 32 + random.nextInt(30); posture(FORAGE);
            feedingNeighbor = level().getEntitiesOfClass(GraytailRockRatEntity.class, getBoundingBox().inflate(5, 2, 5),
                    other -> other != GraytailRockRatEntity.this && other.posture() == FORAGE && other.isAlive())
                    .stream().min(Comparator.comparingDouble(other -> distanceToSqr(other))).orElse(null);
        }
        @Override public void tick() {
            if (feedingNeighbor != null && feedingNeighbor.isAlive() && feedingNeighbor.posture() == FORAGE && distanceToSqr(feedingNeighbor) <= 25)
                getLookControl().setLookAt(feedingNeighbor, 25, 12);
        }
        @Override public boolean canContinueToUse() { return tickCount < end && onGround(); }
        @Override public void stop() { feedingNeighbor = null; posture(IDLE); nextTry = tickCount + 65 + random.nextInt(100); }
    }

    private final class SeekCover extends Goal {
        private int nextSense, previewUntil, giveUp, nextRoute;
        private Player observer;
        private Vec3 threat;
        private BlockPos destination;
        SeekCover() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public boolean canUse() {
            if (hurtFrom != null && tickCount < hurtUntil) { threat = hurtFrom; observer = null; return true; }
            if (tickCount < nextSense) return false;
            nextSense = tickCount + 14 + random.nextInt(5);
            observer = level().getNearestPlayer(getX(), getY(), getZ(), 9, e -> e instanceof Player p && p.isAlive() && !p.isCreative() && !p.isSpectator() && hasLineOfSight(p));
            if (observer == null) return false;
            threat = observer.position(); return true;
        }
        @Override public void start() {
            getNavigation().stop(); posture(ALERT);
            previewUntil = tickCount + 12; giveUp = tickCount + 60; nextRoute = previewUntil; destination = null;
            if (observer == null || distanceToSqr(observer) < 16) { previewUntil = tickCount; nextRoute = tickCount; }
        }
        @Override public boolean canContinueToUse() { return tickCount < giveUp && (observer == null || observer.isAlive() && !observer.isCreative() && !observer.isSpectator() && distanceToSqr(observer) < 144); }
        @Override public void tick() {
            if (observer != null) threat = observer.position();
            if (tickCount < previewUntil) { getLookControl().setLookAt(threat.x, threat.y + 0.7, threat.z); return; }
            if (destination != null && getNavigation().isDone() && blockPosition().closerThan(destination, 1.65)
                    && isCover(destination) && position().distanceToSqr(threat) > 25) {
                posture(ALERT); return;
            }
            if (tickCount < nextRoute || !getNavigation().isDone()) return;
            nextRoute = tickCount + 25;
            Path path = retreatPath(threat);
            if (path != null && getNavigation().moveTo(path, 1.4)) { destination = path.getTarget(); posture(SCURRY); }
            else { destination = null; posture(ALERT); }
        }
        @Override public void stop() {
            getNavigation().stop(); posture(IDLE); observer = null; destination = null;
            hurtFrom = null; nextSense = tickCount + 12;
        }
    }

    private record Retreat(BlockPos pos, boolean cover, double score) {}
    // A single scare considers 64 floor columns within 6 blocks. At most four paths are built per attempt.
    private Path retreatPath(Vec3 threat) {
        List<Retreat> choices = new ArrayList<>();
        BlockPos origin = blockPosition();
        double currentDistance = position().distanceToSqr(threat);
        for (int dx = -6; dx <= 6; dx += 2) for (int dz = -6; dz <= 6; dz += 2) {
            if (dx == 0 && dz == 0) continue;
            considerRetreat(choices, origin.offset(dx, 0, dz), origin, currentDistance, threat);
        }
        // The coarse outer grid misses a crevice one block away. Add the inner ring and odd axial columns.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (dx != 0 || dz != 0) considerRetreat(choices, origin.offset(dx, 0, dz), origin, currentDistance, threat);
        for (Direction direction : Direction.Plane.HORIZONTAL) for (int radius : new int[]{3, 5})
            considerRetreat(choices, origin.relative(direction, radius), origin, currentDistance, threat);
        choices.sort(Comparator.comparing(Retreat::cover).reversed().thenComparingDouble(Retreat::score));
        // Reserve one attempt for open-ground escape if several apparent shelters are walled off.
        var openGround = choices.stream().filter(c -> !c.cover()).findFirst().orElse(null);
        for (int i = 0; i < Math.min(4, choices.size()); i++) {
            var target = (i == 3 && openGround != null) ? openGround : choices.get(i);
            Path path = getNavigation().createPath(target.pos(), 0);
            if (path != null && path.canReach()) return path;
        }
        return null;
    }
    private void considerRetreat(List<Retreat> choices, BlockPos column, BlockPos origin, double distance, Vec3 threat) {
        for (int dy : new int[]{0, -1, 1}) {
            BlockPos position = column.offset(0, dy, 0);
            if (!safeFoot(position)) continue;
            double gain = Vec3.atBottomCenterOf(position).distanceToSqr(threat) - distance;
            if (gain > 2.5) {
                boolean covered = isCover(position);
                choices.add(new Retreat(position, covered, covered ? position.distSqr(origin) : -gain));
            }
            return;
        }
    }
    private boolean safeFoot(BlockPos pos) {
        if (!level().hasChunkAt(pos)) return false;
        var floor = level().getBlockState(pos.below()); var foot = level().getBlockState(pos);
        return floor.isFaceSturdy(level(), pos.below(), Direction.UP) && !floor.is(Blocks.MAGMA_BLOCK)
                && !floor.is(Blocks.CAMPFIRE) && !floor.is(Blocks.SOUL_CAMPFIRE) && foot.getFluidState().isEmpty()
                && !foot.is(BlockTags.FIRE) && foot.getCollisionShape(level(), pos).isEmpty();
    }
    private boolean isCover(BlockPos pos) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            var side = pos.relative(dir);
            if (!level().hasChunkAt(side)) continue;
            var state = level().getBlockState(side);
            if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.is(GraytailRockRatSpawns.GROUND)
                    && state.isFaceSturdy(level(), side, dir.getOpposite())) return true;
        }
        return false;
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 1.38F; }
    @Override protected float getSoundVolume() { return 0.46F; }
}