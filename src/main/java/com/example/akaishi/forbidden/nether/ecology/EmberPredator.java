package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class EmberPredator extends Monster implements GeoEntity {
    private static final TagKey<Block> SOFT = ground("moltspine_burrow");
    private static final TagKey<Block> SLOPE = ground("ember_hound_ground");
    private static final EntityDataAccessor<Boolean> BURROWED =
            SynchedEntityData.defineId(EmberPredator.class, EntityDataSerializers.BOOLEAN);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private BlockPos den;
    private int recovery;
    private int digCooldown;

    private static TagKey<Block> ground(String id) {
        return TagKey.create(Registries.BLOCK, new ResourceLocation("forbidden_hex", id));
    }

    public EmberPredator(EntityType<? extends EmberPredator> type, Level level) {
        super(type, level);
        xpReward = 8;
        setMaxUpStep(1.1F);
    }

    public boolean worm() {
        return getType() == AkaishiForbiddenEntities.MOLTSPINE.get();
    }

    public static AttributeSupplier attributes(boolean worm) {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, worm ? 46 : 32)
                .add(Attributes.ATTACK_DAMAGE, worm ? 8 : 6).add(Attributes.ARMOR, worm ? 5 : 3)
                .add(Attributes.MOVEMENT_SPEED, worm ? .245 : .32).add(Attributes.FOLLOW_RANGE, 24).build();
    }

    public static boolean spawn(EntityType<EmberPredator> type, ServerLevelAccessor world,
                                MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (reason == MobSpawnType.SPAWNER) return world.getDifficulty() != Difficulty.PEACEFUL;
        if (!(world instanceof ServerLevel level) || level.dimension() != EmberGate.EMBER
                || level.getDifficulty() == Difficulty.PEACEFUL) return false;
        boolean worm = type == AkaishiForbiddenEntities.MOLTSPINE.get();
        if (worm ? !WitheredPigSpawns.isSafeBurrow(type, level, pos, SOFT)
                : !WitheredPigSpawns.isSafeSurface(type, level, pos, SLOPE) || !slope(level, pos)) return false;
        return !NetherEcologySites.isNearBuiltArea(level, pos)
                && level.getEntitiesOfClass(EmberPredator.class, type.getDimensions().makeBoundingBox(
                pos.getX(), pos.getY(), pos.getZ()).inflate(32, 10, 32), e -> e.getType() == type).isEmpty();
    }

    private static boolean slope(ServerLevel level, BlockPos pos) {
        int low = pos.getY(), high = low;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos p = pos.relative(dir, 6);
            if (!level.hasChunkAt(p)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
            low = Math.min(y, low);
            high = Math.max(y, high);
        }
        return high - low >= 3 && high - low <= 14;
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(BURROWED, false);
    }

    public boolean burrowed() { return entityData.get(BURROWED); }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Hunt());
        goalSelector.addGoal(2, new MoveTowardsRestrictionGoal(this, 1));
        goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, .8));
        goalSelector.addGoal(4, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (den == null) den = blockPosition().immutable();
        if (recovery > 0) recovery--;
        if (digCooldown > 0) digCooldown--;
        if (!worm()) {
            if (getTarget() != null && !den.closerToCenterThan(position(), 32)) setTarget(null);
            restrictTo(den, getTarget() == null ? 7 : 32);
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (den != null) tag.putLong("EmberDen", den.asLong());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("EmberDen")) den = BlockPos.of(tag.getLong("EmberDen"));
    }

    private boolean soft(BlockPos floor) {
        return level().hasChunkAt(floor) && level().getBlockState(floor).is(SOFT)
                && level().getFluidState(floor.above()).isEmpty();
    }

    private final class Hunt extends Goal {
        private int windup;
        private int turn;
        private int bite;
        private LivingEntity prey;

        Hunt() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public boolean canUse() {
            LivingEntity target = getTarget();
            return target != null && canAttack(target) && (worm() || den == null
                    || den.closerToCenterThan(target.position(), 32));
        }
        @Override public boolean canContinueToUse() { return getTarget() == prey && canUse(); }

        @Override public void start() {
            prey = getTarget();
            windup = worm() ? 0 : 16;
            turn = 0;
            bite = 0;
            if (!worm()) triggerAnim("motion", "alert");
        }

        @Override public void stop() {
            getNavigation().stop();
            entityData.set(BURROWED, false);
            prey = null;
        }

        @Override public void tick() {
            getLookControl().setLookAt(prey, 30, 30);
            double distance = distanceToSqr(prey);
            boolean inReach = distance <= (worm() ? 8 : 5);
            if (bite > 0) {
                if (--bite == 0 && inReach && hasLineOfSight(prey)) doHurtTarget(prey);
                return;
            }
            if (windup > 0) {
                getNavigation().stop();
                windup--;
                return;
            }
            if (turn > 0 && soft(blockPosition().below()) && distance > 16) {
                turn--;
                return;
            }
            turn = 0;
            if (worm()) {
                BlockPos floor = blockPosition().below();
                boolean dig = distance > 16 && digCooldown == 0 && recovery == 0 && onGround() && soft(floor);
                if (burrowed() && !dig) {
                    entityData.set(BURROWED, false);
                    triggerAnim("motion", "emerge");
                    windup = 24;
                    digCooldown = 65;
                    getNavigation().stop();
                    return;
                }
                if (dig) {
                    var direction = prey.position().subtract(position()).multiply(1, 0, 1).normalize();
                    BlockPos next = BlockPos.containing(position().add(direction.scale(1.4))).below();
                    if (!soft(next) || !level().getBlockState(next.above()).getCollisionShape(level(), next.above()).isEmpty()) {
                        getNavigation().stop();
                        for (int side : new int[]{1, -1}) {
                            var offset = position().add(-direction.z * side * 3, 0, direction.x * side * 3);
                            if (soft(BlockPos.containing(offset).below())
                                    && getNavigation().moveTo(offset.x, offset.y, offset.z, 1)) {
                                turn = 12;
                                return;
                            }
                        }
                        digCooldown = 45;
                        return;
                    }
                    entityData.set(BURROWED, true);
                    if (tickCount % 5 == 0) ((ServerLevel) level()).sendParticles(
                            new BlockParticleOption(ParticleTypes.BLOCK, level().getBlockState(floor)),
                            getX(), getY() + .08, getZ(), 4, .28, .08, .28, .06);
                }
            }
            if (inReach && hasLineOfSight(prey)) {
                getNavigation().stop();
                if (recovery == 0) {
                    triggerAnim("motion", "bite");
                    // At jaw closure, recheck the same target, reach and line of sight.
                    bite = 9;
                    recovery = 28;
                }
            } else if (tickCount % 6 == 0) {
                getNavigation().moveTo(prey, 1.1);
            }
        }
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = worm() ? "animation.moltspine." : "animation.ember_hound.";
        var idle = RawAnimation.begin().thenLoop(prefix + "idle");
        var moving = RawAnimation.begin().thenLoop(prefix + (worm() ? "crawl" : "walk"));
        String warning = worm() ? "emerge" : "alert";
        controllers.add(new AnimationController<EmberPredator>(this, "motion", 2,
                state -> state.setAndContinue(state.isMoving() ? moving : idle))
                .triggerableAnim(warning, RawAnimation.begin().thenPlay(prefix + warning))
                .triggerableAnim("bite", RawAnimation.begin().thenPlay(prefix + "bite")));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
