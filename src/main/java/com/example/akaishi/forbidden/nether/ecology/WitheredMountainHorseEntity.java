package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Uses vanilla horse taming, saddle inventory, breeding, jumping and dismounting. */
public final class WitheredMountainHorseEntity extends AbstractHorse implements GeoEntity {
    public static final float WIDTH = 1.40F, HEIGHT = 1.70F;
    public static final int DASH_DURATION = 20, DASH_COOLDOWN = 160;
    static final double DASH_STEP = 0.595;
    private static final String SAVED_COOLDOWN = "MountainHorseDashCooldown";
    private static final EntityDataAccessor<Boolean> DASH = SynchedEntityData.defineId(WitheredMountainHorseEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE = loop("idle"), WALK = loop("walk"), RUN = loop("run"),
            SPRINT = loop("dash"), JUMP = loop("jump");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private int dashTicks, dashCooldown;
    private float dashYaw;

    public WitheredMountainHorseEntity(EntityType<? extends WitheredMountainHorseEntity> type, Level level) { super(type, level); }

    public static AttributeSupplier.Builder createAttributes() {
        return createBaseHorseAttributes().add(Attributes.MAX_HEALTH, 32).add(Attributes.ARMOR, 2)
                .add(Attributes.MOVEMENT_SPEED, 0.245).add(Attributes.JUMP_STRENGTH, 0.66);
    }

    @Override protected void randomizeAttributes(RandomSource random) { /* Keep tested base gait and jump values. */ }
    @Override public int getMaxSpawnClusterSize() { return 2; }
    @Override public boolean canEatGrass() { return false; }
    @Override public boolean canWearArmor() { return false; }

    @Override public boolean isFood(ItemStack stack) { return stack.is(UpperFarmContent.ASH_WHEAT.get()); }
    @Override protected boolean handleEating(Player player, ItemStack stack) {
        if (!isFood(stack)) return false;
        boolean healed = getHealth() < getMaxHealth();
        if (healed) heal(2.0F);
        if (isBaby()) { if (!level().isClientSide) ageUp(20); return true; }
        if (isTamed() && getAge() == 0 && !isInLove()) {
            if (!level().isClientSide) setInLove(player);
            return true;
        }
        if (!isTamed() && getTemper() < getMaxTemper()) {
            if (!level().isClientSide) modifyTemper(3);
            return true;
        }
        return healed;
    }

    @Override public boolean canMate(Animal mate) {
        return mate instanceof WitheredMountainHorseEntity other && other != this && canParent() && other.canParent();
    }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob mate) {
        return mate instanceof WitheredMountainHorseEntity ? AkaishiForbiddenEntities.WITHERED_MOUNTAIN_HORSE.get().create(level) : null;
    }
    @Override public double getPassengersRidingOffset() { return 1.36 * getScale(); }

    // Vanilla still sends directional input and rider rotation; the server simulates this mount's travel.
    @Override public boolean isControlledByLocalInstance() { return !level().isClientSide; }
    @Override public boolean canJump() { return !isDashing() && super.canJump(); }
    @Override public void onPlayerJump(int charge) { if (!isDashing()) super.onPlayerJump(charge); }
    @Override public void handleStartJump(int charge) {
        if (!isDashing() && onGround() && isSaddled()) {
            super.handleStartJump(charge);
            // The vanilla packet calls handleStartJump; its normal local horse supplies the impulse separately.
            if (!level().isClientSide) super.onPlayerJump(Mth.clamp(charge, 0, 100));
        }
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DASH, false);
    }
    public boolean isDashing() { return entityData.get(DASH); }
    public int dashCooldown() { return dashCooldown; }

    public boolean requestDash(ServerPlayer rider) {
        if (level().isClientSide || !isAlive() || !rider.isAlive() || rider.hasDisconnected() || rider.isSpectator() || rider.getVehicle() != this
                || rider != getControllingPassenger() || !isTamed() || !isSaddled() || isBaby()
                || !onGround() || isJumping() || playerJumpPendingScale > 0 || isInWaterOrBubble() || isInLava()
                || isDashing() || dashCooldown != 0 || rider.zza < 0.15F) return false;
        dashYaw = getYRot();
        if (MountainHorseDashRoute.probe(this, forward(dashYaw)) == null) return false;
        dashTicks = DASH_DURATION;
        dashCooldown = DASH_COOLDOWN;
        entityData.set(DASH, true);
        getNavigation().stop();
        return true;
    }

    @Override public void tick() {
        if (!level().isClientSide) {
            if (dashCooldown > 0) dashCooldown--;
            if (isDashing() && (!isTamed() || !isSaddled() || !(getControllingPassenger() instanceof ServerPlayer rider)
                    || !rider.isAlive() || rider.hasDisconnected() || rider.isSpectator())) finishDash();
        }
        super.tick();
    }

    @Override protected Vec2 getRiddenRotation(LivingEntity rider) {
        if (!isDashing()) return super.getRiddenRotation(rider);
        if (level().isClientSide) return new Vec2(0, getYRot());
        dashYaw = Mth.approachDegrees(dashYaw, rider.getYRot(), 7.0F);
        return new Vec2(0, dashYaw);
    }

    @Override public void travel(Vec3 input) {
        if (level().isClientSide || !isDashing()) { super.travel(input); return; }
        if (getControllingPassenger() == null || input.z < 0.15 || !onGround() || isInWaterOrBubble() || isInLava()) {
            finishDash();
            return;
        }
        var step = forward(dashYaw);
        var rise = MountainHorseDashRoute.probe(this, step);
        if (rise == null) { finishDash(); return; }
        var before = position();
        if (rise > 0.001) move(MoverType.SELF, new Vec3(0, rise, 0));
        move(MoverType.SELF, step);
        if (rise < -0.001) move(MoverType.SELF, new Vec3(0, rise, 0));
        if (position().subtract(before).horizontalDistanceSqr() >= step.horizontalDistanceSqr() * 0.95
                && getControllingPassenger() instanceof ServerPlayer rider) {
            com.example.akaishi.forbidden.forge.CodexExperienceNotes.horseDashed(rider);
        }
        setDeltaMovement(Vec3.ZERO);
        calculateEntityAnimation(false);
        if (position().subtract(before).horizontalDistanceSqr() < step.horizontalDistanceSqr() * 0.95 || --dashTicks == 0) {
            finishDash();
        }
        setOnGroundWithKnownMovement(true, step);
    }

    private static Vec3 forward(float yaw) {
        float radians = yaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(radians) * DASH_STEP, 0, Mth.cos(radians) * DASH_STEP);
    }

    @Override protected void removePassenger(Entity rider) {
        super.removePassenger(rider);
        if (!level().isClientSide && isDashing()) finishDash();
    }

    private void finishDash() {
        dashTicks = 0;
        entityData.set(DASH, false);
        setDeltaMovement(new Vec3(0, getDeltaMovement().y, 0));
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt(SAVED_COOLDOWN, dashCooldown);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        dashCooldown = Mth.clamp(tag.getInt(SAVED_COOLDOWN), 0, DASH_COOLDOWN);
        finishDash();
    }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.HORSE_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource damage) { return SoundEvents.HORSE_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.HORSE_DEATH; }
    @Override protected SoundEvent getAngrySound() { return SoundEvents.HORSE_ANGRY; }

    private static RawAnimation loop(String clip) { return RawAnimation.begin().thenLoop("animation.withered_mountain_horse." + clip); }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "gait", 3, state -> {
            if (isDashing()) return state.setAndContinue(SPRINT);
            if (isJumping() || !onGround() && Math.abs(getY() - yo) > 0.10) return state.setAndContinue(JUMP);
            float speed = walkAnimation.speed();
            if (!state.isMoving() && speed < 0.025F) return state.setAndContinue(IDLE);
            return state.setAndContinue(speed > 0.31F ? RUN : WALK);
        }));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }
}
