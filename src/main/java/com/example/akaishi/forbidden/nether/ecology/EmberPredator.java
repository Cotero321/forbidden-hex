package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberConstruction;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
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
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class EmberPredator extends Monster implements GeoEntity {
    private static final int MOTION_BLEND_TICKS = 2;
    // Both bite clips close at 0.45 s, after the controller has blended into the clip.
    private static final int BITE_CONTACT_TICKS = MOTION_BLEND_TICKS + 9;
    private static final TagKey<Block> SOFT = ground("moltspine_burrow");
    private static final TagKey<Block> SLOPE = ground("ember_hound_ground");
    private static final TagKey<Block> NATURAL_SLOPE = ground("ember_hound_spawnable_on");
    private static final EntityDataAccessor<Boolean> BURROWED =
            SynchedEntityData.defineId(EmberPredator.class, EntityDataSerializers.BOOLEAN);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private BlockPos den;
    private boolean moonHound;
    private int recovery;
    private int digCooldown;
    private int nextExitCheck;
    // The emerge clip lasts 1.2 seconds even when the target changes or Hunt stops.
    private int emergingUntil;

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

    @Override
    public float getWalkTargetValue(BlockPos pos, LevelReader world) {
        // PathfinderMob also uses this score for spawning. Both species hunt on sunlit terrain.
        return level().dimension() == EmberGate.EMBER ? 0.0F : super.getWalkTargetValue(pos, world);
    }

    public static boolean spawn(EntityType<EmberPredator> type, ServerLevelAccessor world,
                                MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (reason == MobSpawnType.SPAWNER) return world.getDifficulty() != Difficulty.PEACEFUL;
        if (!(world instanceof ServerLevel level) || level.dimension() != EmberGate.EMBER
                || level.getDifficulty() == Difficulty.PEACEFUL) return false;
        boolean worm = type == AkaishiForbiddenEntities.MOLTSPINE.get();
        if (worm ? !WitheredPigSpawns.isSafeBurrow(type, level, pos, SOFT)
                : !WitheredPigSpawns.isSafeSurface(type, level, pos,
                        reason == MobSpawnType.NATURAL ? NATURAL_SLOPE : SLOPE) || !slope(level, pos)) return false;
        return !EmberConstruction.nearby(level, pos.below())
                && !EmberConstruction.nearby(level, pos)
                && !NetherEcologySites.isNearBuiltArea(level, pos)
                && level.getEntitiesOfClass(EmberPredator.class, type.getDimensions().makeBoundingBox(
                pos.getX(), pos.getY(), pos.getZ()).inflate(32, 10, 32), e -> e.getType() == type).isEmpty();
    }

    public static boolean spawnMoonHound(ServerLevel level, BlockPos center) {
        var type = AkaishiForbiddenEntities.EMBER_HOUND.get();
        for (int i = 0; i < 12; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            int radius = 26 + level.random.nextInt(5);
            var column = center.offset((int)(Math.cos(angle)*radius), 0, (int)(Math.sin(angle)*radius));
            if (!level.hasChunkAt(column)) continue;
            var pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (!level.getWorldBorder().isWithinBounds(pos) || Math.abs(center.getY() - pos.getY()) > 8
                    || level.hasNearbyAlivePlayer(pos.getX()+.5, pos.getY(), pos.getZ()+.5, 24)
                    || !spawn(type, level, MobSpawnType.EVENT, pos, level.random)) continue;
            var hound = type.create(level);
            if (hound == null) return false;
            hound.moveTo(pos, level.random.nextFloat()*360F, 0);
            if (!level.noCollision(hound)) continue;
            hound.moonHound = true;
            hound.setCustomName(Component.translatable("entity.forbidden_hex.moon_hound"));
            hound.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.36);
            hound.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(32);
            hound.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
            hound.setHealth(40);
            return level.addFreshEntity(hound);
        }
        return false;
    }

    @Override protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        if (moonHound && !worm() && source.getEntity() instanceof Player)
            spawnAtLocation(ForbiddenOres.MAGIC_STONE.get());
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

    @Override public EntityDimensions getDimensions(Pose pose) {
        EntityDimensions normal = super.getDimensions(pose);
        return burrowed() ? EntityDimensions.scalable(normal.width, .86F) : normal;
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BURROWED.equals(key)) refreshDimensions();
    }

    @Override public boolean isInWall() {
        return !burrowed() && super.isInWall();
    }

    @Override public void travel(Vec3 input) {
        // Underground steps are validated and applied by Hunt, never by free flight.
        if (burrowed()) setDeltaMovement(Vec3.ZERO);
        else super.travel(input);
    }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && burrowed() && (getTarget() == null || isNoAi() || !isAlive())) {
            emerge();
        }
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Hunt());
        goalSelector.addGoal(2, new ReturnToPass());
        goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, .8) {
            @Override protected Vec3 getPosition() {
                if (burrowed() || tickCount < emergingUntil) return null;
                if (worm() || den == null || !(level() instanceof ServerLevel server)) return super.getPosition();
                // Follow a contour near the pass instead of wandering onto a flat or over a cliff.
                for (int i = 0; i < 8; i++) {
                    BlockPos sample = den.offset(random.nextInt(13) - 6, 0, random.nextInt(13) - 6);
                    if (!server.hasChunkAt(sample)) continue;
                    BlockPos p = server.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sample);
                    if (Math.abs(p.getY() - getBlockY()) > 2 || p.distSqr(den) > 49
                            || p.distSqr(blockPosition()) < 9 || !server.getBlockState(p.below()).is(SLOPE)
                            || !slope(server, p) || EmberConstruction.nearby(server, p.below())) continue;
                    Vec3 at = Vec3.atBottomCenterOf(p);
                    if (clearExit(at)) return at;
                }
                return null;
            }
        });
        goalSelector.addGoal(4, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        var huntPlayer = new NearestAttackableTargetGoal<>(this, Player.class, true,
                target -> worm() || den == null || (den.closerToCenterThan(position(), 32)
                        && den.closerToCenterThan(target.position(), 32)));
        // Entering solid ground breaks sight. Allow the full 80-step tunnel and emergence.
        if (worm()) huntPlayer.setUnseenMemoryTicks(106);
        targetSelector.addGoal(2, huntPlayer);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (den == null) den = blockPosition().immutable();
        if (recovery > 0) recovery--;
        if (digCooldown > 0) digCooldown--;
        if (!worm()) {
            if (getTarget() != null && (!den.closerToCenterThan(position(), 32)
                    || !den.closerToCenterThan(getTarget().position(), 32))) setTarget(null);
            // TargetGoal also consults this radius before a chase starts.
            restrictTo(den, 32);
        }
    }

    private final class ReturnToPass extends Goal {
        private int retryAt;

        ReturnToPass() { setFlags(java.util.EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse() {
            return !worm() && den != null && getTarget() == null && tickCount >= retryAt
                    && !den.closerToCenterThan(position(), 7);
        }

        @Override public boolean canContinueToUse() {
            return getTarget() == null && !getNavigation().isDone() && !den.closerToCenterThan(position(), 4);
        }

        @Override public void start() {
            retryAt = tickCount + 30;
            var home = Vec3.atBottomCenterOf(den);
            if (level().hasChunkAt(den) && getNavigation().moveTo(home.x, home.y, home.z, 1)) return;
            var step = DefaultRandomPos.getPosTowards(EmberPredator.this, 10, 6, home, Math.PI / 2);
            if (step != null) getNavigation().moveTo(step.x, step.y, step.z, 1);
        }

        @Override public void stop() { getNavigation().stop(); }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (moonHound) tag.putBoolean("EmberMoonHound", true);
        if (den != null) tag.putLong("EmberDen", den.asLong());
        if (burrowed()) tag.putBoolean("EmberBurrowed", true);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        moonHound = !worm() && tag.getBoolean("EmberMoonHound");
        if (tag.contains("EmberDen")) den = BlockPos.of(tag.getLong("EmberDen"));
        if (worm()) entityData.set(BURROWED, tag.getBoolean("EmberBurrowed"));
    }

    private boolean clearExit(Vec3 surface) {
        var box = getType().getDimensions().makeBoundingBox(surface);
        return level().hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                && level().getWorldBorder().isWithinBounds(box)
                && !level().containsAnyLiquid(box)
                && !level().getBlockCollisions(this, box).iterator().hasNext();
    }

    // The entire width must stay inside a continuous, dry, single layer of diggable rock.
    private boolean tunnel(Vec3 surface) {
        // Keep escape checks independent so building above a moving worm cannot trap it.
        return level() instanceof ServerLevel server
                && !EmberConstruction.nearby(server, BlockPos.containing(surface).below())
                && clearExit(surface) && softLayer(surface);
    }

    private boolean softLayer(Vec3 surface) {
        var box = getType().getDimensions().makeBoundingBox(surface).deflate(.001);
        int y = (int) surface.y - 1;
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, y, box.minZ),
                BlockPos.containing(box.maxX, y, box.maxZ))) {
            if (!level().hasChunkAt(p)) return false;
            var state = level().getBlockState(p);
            if (!state.is(SOFT) || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    private Vec3 surface() {
        return new Vec3(getX(), getBlockY() + (burrowed() ? 1 : 0), getZ());
    }

    private boolean emerge() {
        if (!burrowed()) return true;
        if (tickCount < nextExitCheck) return false;
        Vec3 exit = surface();
        if (!clearExit(exit)) {
            // A player can close the opening between ticks. Search along the same seam only.
            boolean found = false;
            search: for (Direction dir : Direction.Plane.HORIZONTAL) {
                for (int distance = 1; distance <= 4; distance++) {
                    Vec3 side = exit.relative(dir, distance);
                    if (!softLayer(side)) break;
                    if (clearExit(side)) {
                        exit = side;
                        found = true;
                        break search;
                    }
                }
            }
            if (!found) {
                nextExitCheck = tickCount + 10;
                return false;
            }
        }
        setPos(exit);
        entityData.set(BURROWED, false);
        getNavigation().stop();
        digCooldown = 65;
        if (isAlive()) {
            emergingUntil = tickCount + 24;
            triggerAnim("motion", "emerge");
        }
        return true;
    }

    private final class Hunt extends Goal {
        private int windup;
        private int flank;
        private int bite;
        private int tunnelSteps;
        private int sidewaysSteps;
        private LivingEntity prey;

        Hunt() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public boolean canUse() {
            LivingEntity target = getTarget();
            return target != null && canAttack(target) && (worm() || den == null
                    || (den.closerToCenterThan(position(), 32) && den.closerToCenterThan(target.position(), 32)));
        }
        @Override public boolean canContinueToUse() { return getTarget() == prey && canUse(); }

        @Override public void start() {
            prey = getTarget();
            windup = worm() ? 0 : 16;
            flank = random.nextBoolean() ? 1 : -1;
            bite = 0;
            tunnelSteps = sidewaysSteps = 0;
            if (!worm()) triggerAnim("motion", "alert");
        }

        @Override public void stop() {
            getNavigation().stop();
            emerge();
            prey = null;
        }

        private boolean advance(Vec3 origin) {
            if (tunnelSteps >= 80) return false;
            Vec3 forward = prey.position().subtract(origin).multiply(1, 0, 1).normalize();
            if (forward.lengthSqr() < .9) return false;
            for (int angle : new int[]{0, 45, -45, 90, -90}) {
                boolean sideways = Math.abs(angle) == 90;
                if (sideways && sidewaysSteps >= 12) break;
                Vec3 next = origin.add(forward.yRot((float) Math.toRadians(angle * flank)).scale(.26));
                if (!tunnel(next)) continue;
                tunnelSteps++;
                sidewaysSteps = sideways ? sidewaysSteps + 1 : 0;
                getNavigation().stop();
                entityData.set(BURROWED, true);
                setPos(next.add(0, -.95, 0));
                fallDistance = 0;
                if (tickCount % 5 == 0) ((ServerLevel) level()).sendParticles(
                        new BlockParticleOption(ParticleTypes.BLOCK, level().getBlockState(blockPosition())),
                        getX(), next.y + .08, getZ(), 4, .28, .08, .28, .06);
                return true;
            }
            return false;
        }

        @Override public void tick() {
            getLookControl().setLookAt(prey, 30, 30);
            if (tickCount < emergingUntil) {
                getNavigation().stop();
                return;
            }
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
            if (worm()) {
                if (burrowed() && tickCount < nextExitCheck) return;
                Vec3 origin = surface();
                boolean ready = burrowed() || (onGround() && Math.abs(getY() - origin.y) < .01
                        && digCooldown == 0 && recovery == 0);
                if (ready && origin.distanceToSqr(prey.position()) > 16 && tunnel(origin)
                        && advance(origin)) return;
                if (burrowed()) {
                    if (emerge()) {
                        tunnelSteps = sidewaysSteps = 0;
                    }
                    return;
                }
            }
            if (inReach && hasLineOfSight(prey)) {
                getNavigation().stop();
                if (recovery == 0) {
                    triggerAnim("motion", "bite");
                    // At jaw closure, recheck the same target, reach and line of sight.
                    bite = BITE_CONTACT_TICKS;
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
        controllers.add(new AnimationController<EmberPredator>(this, "motion", MOTION_BLEND_TICKS,
                state -> state.setAndContinue(state.isMoving() ? moving : idle))
                .triggerableAnim(warning, RawAnimation.begin().thenPlay(prefix + warning))
                .triggerableAnim("bite", RawAnimation.begin().thenPlay(prefix + "bite")));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_PREDATOR_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_PREDATOR_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_PREDATOR_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * (worm() ? 0.76F : 1.06F); }
    @Override protected float getSoundVolume() { return worm() ? 0.88F : 0.82F; }
}
