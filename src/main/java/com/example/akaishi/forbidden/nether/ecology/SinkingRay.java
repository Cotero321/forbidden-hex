package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.fluids.FluidType;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Optional;
import java.util.UUID;

public final class SinkingRay extends PathfinderMob implements GeoEntity {
    private static final ResourceLocation SEA = new ResourceLocation("forbidden_hex", "ember/sea");
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(SinkingRay.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final RawAnimation GLIDE = RawAnimation.begin().thenLoop("animation.sinking_ray.glide");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.sinking_ray.swim");
    private static final RawAnimation REST = RawAnimation.begin().thenLoop("animation.sinking_ray.rest");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private float heading;
    private double rise;
    private int turn;

    public SinkingRay(EntityType<? extends SinkingRay> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 28).add(Attributes.MOVEMENT_SPEED, .22);
    }

    public static void placements(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.SINKING_RAY.get(), SpawnPlacements.Type.NO_RESTRICTIONS,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (type, world, reason, p, random) -> {
                    if (!(world instanceof ServerLevel level) || level.dimension() != EmberGate.EMBER
                            || p.getY() < -211 || p.getY() > -195 || !level.hasChunksAt(p.offset(-1,-1,-1), p.offset(1,1,1))
                            || !level.getBiome(p).is(SEA)) return false;
                    for (BlockPos cell : BlockPos.betweenClosed(p.offset(-1,0,-1), p.offset(1,1,1)))
                        if (!UpperFluidContent.isSinkingWater(level.getFluidState(cell))) return false;
                    AABB box = type.getDimensions().makeBoundingBox(p.getX()+.5, p.getY(), p.getZ()+.5);
                    return level.getWorldBorder().isWithinBounds(box) && level.noCollision(box)
                            && level.getEntitiesOfClass(SinkingRay.class, box.inflate(24,12,24), SinkingRay::isAlive).size() < 4;
                }, SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    @Override public boolean checkSpawnObstruction(LevelReader world) { return world.isUnobstructed(this); }
    @Override public boolean canDrownInFluidType(FluidType type) { return type != UpperFluidContent.TYPE.get() && super.canDrownInFluidType(type); }
    @Override public boolean canBeRiddenUnderFluidType(FluidType type, Entity rider) {
        return type == UpperFluidContent.TYPE.get() && owns(rider);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OWNER, Optional.empty());
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        entityData.get(OWNER).ifPresent(id -> tag.putUUID("Owner", id));
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(OWNER, tag.hasUUID("Owner") ? Optional.of(tag.getUUID("Owner")) : Optional.empty());
    }

    private boolean owns(Entity rider) {
        return rider instanceof Player && entityData.get(OWNER).filter(rider.getUUID()::equals).isPresent();
    }

    private boolean submerged(Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        if (!level().hasChunkAt(pos)) return false;
        var fluid = level().getFluidState(pos);
        return UpperFluidContent.isSinkingWater(fluid) && point.y < pos.getY() + fluid.getHeight(level(), pos);
    }

    private Vec3 center() { return getBoundingBox().getCenter(); }

    @Override protected boolean canAddPassenger(Entity rider) {
        return !isVehicle() && owns(rider) && submerged(center()) && fits(rider, Vec3.ZERO);
    }

    @Override public double getPassengersRidingOffset() { return .56; }

    private boolean fits(Entity rider, Vec3 step) {
        AABB seat = rider.getDimensions(Pose.STANDING).makeBoundingBox(getX(),
                getY() + getPassengersRidingOffset() + rider.getMyRidingOffset(), getZ());
        return clear(rider, seat.expandTowards(step));
    }

    private boolean clear(Entity entity, AABB path) {
        return level().hasChunksAt(BlockPos.containing(path.minX, path.minY, path.minZ),
                BlockPos.containing(path.maxX, path.maxY, path.maxZ))
                && level().getWorldBorder().isWithinBounds(path) && level().noCollision(entity, path);
    }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        var food = player.getItemInHand(hand);
        boolean wild = entityData.get(OWNER).isEmpty();
        if (!isAlive() || !submerged(center()) || (!wild && !owns(player))) return InteractionResult.PASS;
        if ((food.is(Items.COD) || food.is(Items.SALMON)) && (wild || getHealth() < getMaxHealth())) {
            if (level() instanceof ServerLevel server) {
                if (!player.getAbilities().instabuild) food.shrink(1);
                boolean success = !wild || random.nextInt(3) == 0;
                if (wild && success) {
                    entityData.set(OWNER, Optional.of(player.getUUID()));
                    setPersistenceRequired();
                }
                if (!wild) heal(5);
                server.sendParticles(success ? ParticleTypes.HEART : ParticleTypes.SMOKE,
                        getX(), getY()+.65, getZ(), 6, .4, .16, .4, .02);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (food.isEmpty() && !player.isSecondaryUseActive() && canAddPassenger(player)) {
            if (!level().isClientSide && !player.startRiding(this)) return InteractionResult.FAIL;
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override public void tick() {
        if (!level().isClientSide && isVehicle() && (!owns(getFirstPassenger()) || !submerged(center()))) ejectPassengers();
        super.tick();
    }

    @Override public void travel(Vec3 input) {
        if (!isEffectiveAi() || !submerged(center())) {
            super.travel(input);
            return;
        }
        // Keep movement on the server. Passenger input arrives via vanilla player input packets.
        Vec3 step = Vec3.ZERO;
        if (getFirstPassenger() instanceof Player rider && owns(rider)) {
            setYRot(rider.getYRot());
            Vec3 ahead = rider.getLookAngle();
            Vec3 side = Vec3.directionFromRotation(0, getYRot()-90);
            Vec3 direction = ahead.scale(rider.zza).add(side.scale(rider.xxa));
            if (direction.lengthSqr() > 1) direction = direction.normalize();
            step = direction.scale(.32);
            if (!fits(rider, step)) step = Vec3.ZERO;
        } else if (entityData.get(OWNER).isEmpty()) {
            if (--turn <= 0) {
                heading = getYRot() + random.nextFloat()*110 - 55;
                rise = (random.nextDouble()-.5)*.07;
                turn = 60 + random.nextInt(80);
            }
            setYRot(Mth.approachDegrees(getYRot(), heading, 6));
            step = Vec3.directionFromRotation(0, getYRot()).scale(.09).add(0, rise, 0);
        }
        AABB path = getBoundingBox().expandTowards(step);
        if (!submerged(center().add(step)) || !clear(this, path)) {
            if (turn > 30) {
                turn = 30;
                heading = getYRot() + 120;
                rise = -rise;
            }
            step = Vec3.ZERO;
        }
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        setDeltaMovement(step);
        move(MoverType.SELF, step);
        resetFallDistance();
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 4,
                state -> state.setAndContinue(!state.isMoving() ? REST : isVehicle() ? SWIM : GLIDE)));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_ABYSSAL_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_ABYSSAL_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_ABYSSAL_DEATH.get(); }
    @Override public int getAmbientSoundInterval() { return 180; }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 1.22F; }
    @Override protected float getSoundVolume() { return 0.62F; }
}
