package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.UUID;

public final class GrayManeHunterEntity extends UpperWildAnimal implements GeoEntity {
    public static final String KEPT_PREY = "ForbiddenHexKeptLivestock";
    private static final int PREY_FLOOR = 4;
    private static final double HOME_RADIUS_SQ = 32 * 32;
    private static final double BITING_RANGE_SQ = 2.65 * 2.65;
    private static final int BITE_HIT_TICK = 7;
    private static final int BITE_DURATION = 17;
    private static final int FEINT_DURATION = 15;
    private static final byte REST = 0, RUNNING = 1, FEINT = 2, BITE = 3;
    private static final EntityDataAccessor<Byte> POSE = SynchedEntityData.defineId(GrayManeHunterEntity.class, EntityDataSerializers.BYTE);
    private static final RawAnimation IDLE_CLIP = loop("idle"), WALK_CLIP = loop("walk"), RUN_CLIP = loop("run");
    private static final RawAnimation FEINT_CLIP = once("feint"), BITE_CLIP = once("bite");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private UUID pack;
    private BlockPos home;
    private int searchWait, pathWait, poseTicks, nextBite, retreatTicks;
    private boolean hasTestedPrey;
    private LivingEntity defendedAgainst;

    public GrayManeHunterEntity(EntityType<? extends GrayManeHunterEntity> type, Level level) {
        super(type, level, CropKind.PEPPER);
        setPathfindingMalus(BlockPathTypes.LAVA, -1);
        setPathfindingMalus(BlockPathTypes.DANGER_FIRE, -1);
        setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1);
        setPathfindingMalus(BlockPathTypes.WATER, -1);
        pack = getUUID();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.ARMOR, 2)
                .add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.MOVEMENT_SPEED, 0.29)
                .add(Attributes.FOLLOW_RANGE, 36);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(POSE, REST);
    }

    private record PackSpawn(UUID pack, BlockPos home) implements SpawnGroupData { }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                                   MobSpawnType reason, @Nullable SpawnGroupData data,
                                                   @Nullable CompoundTag tag) {
        super.finalizeSpawn(level, difficulty, reason, null, tag);
        PackSpawn group = data instanceof PackSpawn existing ? existing : new PackSpawn(getUUID(), blockPosition());
        pack = group.pack;
        home = group.home;
        return group;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (occupiedWithBreeding()) return;
        if (!(level() instanceof ServerLevel level) || !isAlive()) return;
        if (home == null) home = blockPosition();
        if (pathWait > 0) pathWait--;
        if (searchWait > 0) searchWait--;
        if (nextBite > 0) nextBite--;
        if (retreatTicks > 0) retreatTicks--;
        if (poseTicks > 0) poseTicks--;
        boolean routeBecameUnsafe = stopUnsafeRoute(level);
        if (!GrayManeHunterSpawns.upper(level, blockPosition()) || isInLava() || isOnFire()) {
            stopBehavior();
            return;
        }
        GrayManeHunts hunts = GrayManeHunts.get(level);
        if (retreatTicks > 0 && defend(level)) return;
        defendedAgainst = null;
        GrayManeHunts.Hunt hunt = hunts.current(level, pack);
        if (hunt != null && level.getEntity(hunt.prey()) instanceof LivingEntity target) {
            if (hunt.leader().equals(getUUID())) {
                if (routeBecameUnsafe) abandon(hunts);
                else lead(level, hunts, hunt, target);
            }
            else flank(level, target, hunt.home());
            return;
        }
        if (pose() == BITE && poseTicks > 0) return;
        if (pose() != REST) stopBehavior();
        if (searchWait == 0) {
            searchWait = 66 + random.nextInt(41);
            if (!hunts.isFed(pack, level.getGameTime()) && huntFromHere(level)) beginHunt(level, hunts);
        }
        patrol(level);
    }


    @Override protected boolean safeToFeed() {
        return super.safeToFeed() && retreatTicks == 0 && pose() != BITE && pose() != FEINT
                && (!(level() instanceof ServerLevel level) || GrayManeHunts.get(level).current(level, pack) == null);
    }

    private boolean huntFromHere(ServerLevel level) {
        return inHome(position(), home) && GrayManeHunterSpawns.inHabitat(level, blockPosition())
                && !NetherEcologySites.isNearBuiltArea(level, blockPosition());
    }

    private void beginHunt(ServerLevel level, GrayManeHunts hunts) {
        if (hunts.isAreaBusy(level, home) || level.getEntitiesOfClass(GrayManeHunterEntity.class, getBoundingBox().inflate(22, 8, 22),
                other -> other != this && other.isAlive() && !other.isNoAi() && other.pack.equals(pack)).isEmpty()) return;
        var prey = level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(48, 12, 48),
                        mob -> isPrey(mob) && distanceToSqr(mob) <= 48 * 48)
                .stream().sorted(Comparator.comparingDouble(this::distanceToSqr)).limit(16)
                .filter(mob -> GrayManeHunterSpawns.inHabitat(level, mob.blockPosition()) && !protectedGround(level, mob))
                .toList();
        if (prey.size() < PREY_FLOOR) return;
        int rats = 0;
        for (Mob mob : prey) if (mob instanceof GraytailRockRatEntity) rats++;
        final boolean allowLivestock = prey.size() >= 8 && rats >= PREY_FLOOR;
        var targets = prey.stream().filter(mob -> (mob instanceof GraytailRockRatEntity || allowLivestock)
                        && inHome(mob.position(), home) && Math.abs(mob.getY() - getY()) <= 6)
                .sorted(Comparator.<Mob>comparingInt(mob -> mob instanceof GraytailRockRatEntity ? 0 : 1)
                        .thenComparingDouble(this::distanceToSqr)).limit(2).toList();
        Mob target = null;
        for (Mob candidate : targets) {
            if (seek(level, candidate.blockPosition(), 1.22, home)) {
                target = candidate;
                break;
            }
        }
        if (target == null) return;
        if (!hunts.reserve(level, pack, this, target, home)) {
            getNavigation().stop();
            return;
        }
        hasTestedPrey = false;
        pathWait = 18;
        setPose(RUNNING, 0);
    }

    private void lead(ServerLevel level, GrayManeHunts hunts, GrayManeHunts.Hunt hunt, LivingEntity target) {
        if (!validPursuit(level, target, hunt.home()) || !isPrey(target)) {
            abandon(hunts);
            return;
        }
        getLookControl().setLookAt(target, 40, 30);
        boolean inReach = distanceToSqr(target) <= BITING_RANGE_SQ && hasLineOfSight(target);
        if (pose() == BITE) {
            if (poseTicks == BITE_DURATION - BITE_HIT_TICK && inReach
                    && !protectedGround(level, target)) {
                if (doHurtTarget(target) && !target.isAlive()) {
                    hunts.finish(pack, hunt, level.getGameTime());
                    searchWait = 80;
                }
            }
            if (poseTicks == 0) setPose(RUNNING, 0);
            return;
        }
        if (pose() == FEINT) {
            if (poseTicks != 0) return;
            setPose(RUNNING, 0);
        }
        if (!hasTestedPrey && distanceToSqr(target) <= 5.25 * 5.25 && hasLineOfSight(target)) {
            hasTestedPrey = true;
            getNavigation().stop();
            setPose(FEINT, FEINT_DURATION);
        } else if (inReach) {
            getNavigation().stop();
            if (nextBite == 0) startBite();
        } else if (pathWait == 0) {
            pathWait = 18;
            if (protectedGround(level, target)
                    || !seek(level, target.blockPosition(), 1.24, hunt.home())) abandon(hunts);
        }
    }

    private void flank(ServerLevel level, LivingEntity prey, BlockPos anchor) {
        if (!validPursuit(level, prey, anchor) || !isPrey(prey)) { stopBehavior(); return; }
        setPose(RUNNING, 0);
        if (pathWait != 0) return;
        pathWait = 23;
        Vec3 toward = prey.position().subtract(Vec3.atBottomCenterOf(anchor));
        Vec3 lateral = new Vec3(-toward.z, 0, toward.x).normalize();
        if (lateral.lengthSqr() < 0.1) lateral = new Vec3(1, 0, 0);
        var point = BlockPos.containing(prey.position().add(lateral.scale((getUUID().getLeastSignificantBits() & 1) == 0 ? 4 : -4)));
        if (distanceToSqr(Vec3.atBottomCenterOf(point)) > 3.0 && inHome(Vec3.atBottomCenterOf(point), anchor)) {
            seek(level, point, 1.1, anchor);
        }
    }

    public static boolean isPrey(LivingEntity target) {
        if (!(target instanceof Mob mob) || !mob.isAlive() || mob.hasCustomName() || mob.isLeashed()
                || mob.isPersistenceRequired() || mob.isVehicle() || mob.isPassenger()
                || mob.getPersistentData().getBoolean(KEPT_PREY)) return false;
        if (mob instanceof GraytailRockRatEntity) return true;
        return (mob instanceof WitheredPigEntity || mob instanceof WitheredSheepEntity)
                && !mob.isBaby() && mob.getSpawnType() == MobSpawnType.NATURAL
                && mob instanceof Animal animal && !animal.isInLove();
    }

    static boolean protectedGround(ServerLevel level, LivingEntity prey) {
        BlockPos feet = prey.blockPosition();
        if (NetherEcologySites.isNearBuiltArea(level, feet)) return true;
        if (!(prey instanceof Animal)) return false;
        // Treat an enclosure conservatively as a pen. A loose fence or a single wall does not qualify.
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            boolean enclosedOnThisSide = false;
            for (int distance = 1; distance <= 8; distance++) {
                BlockPos boundary = feet.relative(direction, distance);
                if (!level.hasChunkAt(boundary)) return true;
                var block = level.getBlockState(boundary);
                if (block.is(BlockTags.FENCES) || block.is(BlockTags.WALLS) || block.getBlock() instanceof FenceGateBlock) {
                    enclosedOnThisSide = true;
                    break;
                }
            }
            if (!enclosedOnThisSide) return false;
        }
        return true;
    }

    private boolean validPursuit(ServerLevel level, LivingEntity target, BlockPos anchor) {
        return target.isAlive() && target.level() == level && inHome(position(), anchor) && inHome(target.position(), anchor)
                && GrayManeHunterSpawns.inHabitat(level, target.blockPosition());
    }

    private static boolean inHome(Vec3 pos, BlockPos anchor) { return pos.distanceToSqr(Vec3.atBottomCenterOf(anchor)) <= HOME_RADIUS_SQ; }

    private boolean stopUnsafeRoute(ServerLevel level) {
        var path = getNavigation().getPath();
        if (path == null || path.isDone() || (tickCount & 3) != 0
                || GrayManeHunterSpawns.safeStep(level, getType(), path.getNextEntityPos(this))) return false;
        getNavigation().stop();
        pathWait = 32;
        return true;
    }

    private boolean seek(ServerLevel level, BlockPos target, double speed, BlockPos anchor) {
        if (!GrayManeHunterSpawns.inHabitat(level, target) || !inHome(Vec3.atBottomCenterOf(target), anchor)) return false;
        var path = getNavigation().createPath(target, 1);
        if (path == null || !path.canReach() || path.getNodeCount() > 48) return false;
        for (int i = 0; i < path.getNodeCount(); i++) {
            Vec3 step = path.getEntityPosAtNode(this, i);
            if (!inHome(step, anchor) || !GrayManeHunterSpawns.safeStep(level, getType(), step)) return false;
        }
        return getNavigation().moveTo(path, speed);
    }

    private void patrol(ServerLevel level) {
        if (pathWait != 0 || !getNavigation().isDone()) return;
        pathWait = 78 + random.nextInt(82);
        if (!inHome(position(), home) && !GrayManeHunterSpawns.inHabitat(level, home)) return;
        var next = distanceToSqr(Vec3.atBottomCenterOf(home)) > 16 * 16 ? home
                : home.offset(random.nextInt(19) - 9, 0, random.nextInt(19) - 9);
        for (int dy : new int[] {0, 1, -1, 2, -2}) {
            BlockPos candidate = next.above(dy);
            if (GrayManeHunterSpawns.safeStep(level, getType(), Vec3.atBottomCenterOf(candidate))) {
                seek(level, candidate, 0.73, home);
                break;
            }
        }
    }

    private void abandon(GrayManeHunts hunts) {
        hunts.cancel(pack, getUUID());
        searchWait = 130;
        stopBehavior();
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && amount > 0 && isAlive() && level() instanceof ServerLevel level
                && source.getEntity() instanceof Player player && !player.isCreative() && !player.isSpectator()
                && GrayManeHunterSpawns.inHabitat(level, blockPosition())) {
            GrayManeHunts.get(level).cancel(pack, getUUID());
            defendedAgainst = player;
            retreatTicks = 160;
            getNavigation().stop();
            setPose(FEINT, FEINT_DURATION);
        }
        return hurt;
    }

    private boolean defend(ServerLevel level) {
        var attacker = defendedAgainst;
        if (!(attacker instanceof Player player) || player.isCreative() || player.isSpectator()
                || !validPursuit(level, attacker, home) || distanceToSqr(attacker) > 16 * 16) return false;
        getLookControl().setLookAt(attacker, 45, 35);
        boolean inReach = distanceToSqr(attacker) <= BITING_RANGE_SQ && hasLineOfSight(attacker);
        if (pose() == BITE && poseTicks == BITE_DURATION - BITE_HIT_TICK && inReach) doHurtTarget(attacker);
        if ((pose() == BITE || pose() == FEINT) && poseTicks > 0) return true;
        setPose(RUNNING, 0);
        if (inReach) {
            getNavigation().stop();
            if (nextBite == 0) startBite();
        } else if (pathWait == 0) {
            pathWait = 22;
            if (!seek(level, attacker.blockPosition(), 1.13, home)) return false;
        }
        return true;
    }

    private void startBite() {
        setPose(BITE, BITE_DURATION);
        nextBite = 25;
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.hostileSkill(
                        SoundEvents.WOLF_GROWL, position(), 0.65F, 0.76F, false));
    }

    private void stopBehavior() {
        getNavigation().stop();
        setPose(REST, 0);
    }

    private byte pose() { return entityData.get(POSE); }
    private void setPose(byte pose, int ticks) { entityData.set(POSE, pose); poseTicks = ticks; }
    public UUID packId() { return pack; }
    public boolean isPackFed(ServerLevel level) { return GrayManeHunts.get(level).isFed(pack, level.getGameTime()); }
    public boolean isPackHunting(ServerLevel level) { return GrayManeHunts.get(level).current(level, pack) != null; }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putUUID("GrayManePack", pack);
        if (home != null) tag.putLong("GrayManeHome", home.asLong());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        pack = tag.hasUUID("GrayManePack") ? tag.getUUID("GrayManePack") : getUUID();
        home = tag.contains("GrayManeHome") ? BlockPos.of(tag.getLong("GrayManeHome")) : null;
    }

    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.WOLF_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.WOLF_DEATH; }

    private static RawAnimation loop(String name) { return RawAnimation.begin().thenLoop("animation.gray_mane_hunter." + name); }
    private static RawAnimation once(String name) { return RawAnimation.begin().thenPlay("animation.gray_mane_hunter." + name); }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "posture", 2, state -> {
            return switch (pose()) {
                case FEINT -> state.setAndContinue(FEINT_CLIP);
                case BITE -> state.setAndContinue(BITE_CLIP);
                default -> state.setAndContinue(!state.isMoving() ? IDLE_CLIP : pose() == RUNNING ? RUN_CLIP : WALK_CLIP);
            };
        }));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }
}
