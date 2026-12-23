package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.scrub.NetherScrub;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.Comparator;

/** Small flights use a bounded arc between two verified positions on loaded terrain. */
public final class EmberMothEntity extends UpperWildAnimal implements GeoEntity {
    public static final byte PERCH = 0, FLIGHT = 1, STARTLE = 2, LAND = 3;
    private static final EntityDataAccessor<Byte> POSTURE = SynchedEntityData.defineId(EmberMothEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> STAR = SynchedEntityData.defineId(EmberMothEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation[] CLIPS = {
            RawAnimation.begin().thenLoop("animation.ember_moth.perch"),
            RawAnimation.begin().thenLoop("animation.ember_moth.flight"),
            RawAnimation.begin().thenPlay("animation.ember_moth.startle"),
            RawAnimation.begin().thenPlay("animation.ember_moth.land")
    };
    private static final int[][] NEAR_LIGHT = {{1,0},{0,1},{-1,0},{0,-1},{1,1},{-1,1},{-1,-1},{1,-1}};
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private int nextSense, nextForage, startleCooldown;
    private Flight flight;
    private int elapsed;
    private boolean wakeOnHurt;

    public EmberMothEntity(EntityType<? extends EmberMothEntity> type, Level level) { super(type, level, CropKind.FRUIT); }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 3).add(Attributes.FOLLOW_RANGE, 7);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(POSTURE, PERCH);
        entityData.define(STAR, false);
    }

    void markStarMoth() { entityData.set(STAR, true); }
    public boolean isStarMoth() { return entityData.get(STAR); }

    @Override protected Component getTypeName() {
        return isStarMoth() ? Component.translatable("entity.forbidden_hex.ash_star_moth") : super.getTypeName();
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (isStarMoth()) tag.putBoolean("AshStarMoth", true);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(STAR, tag.getBoolean("AshStarMoth"));
    }

    public byte posture() { return entityData.get(POSTURE); }
    private void posture(byte posture) { entityData.set(POSTURE, posture); }
    @Override public int getMaxSpawnClusterSize() { return 2; }
    @Override public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source, amount)) return false;
        if (!level().isClientSide && isAlive()) wakeOnHurt = true;
        return true;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (occupiedWithBreeding()) return;
        if (flight != null) return;
        if (isNoGravity()) setNoGravity(false); // Saved in mid-flight: resume from the saved position by falling safely.
        if (!onGround()) return;
        if (nextForage == 0) nextForage = tickCount + 40 + random.nextInt(35);
        if (wakeOnHurt || (tickCount >= nextSense && tickCount >= startleCooldown)) {
            boolean startled = wakeOnHurt;
            wakeOnHurt = false;
            nextSense = tickCount + 12 + random.nextInt(7);
            Player player = level().getNearestPlayer(getX(), getY(), getZ(), 2.8,
                    entity -> entity instanceof Player p && p.isAlive() && !p.isCreative() && !p.isSpectator()
                            && !(isStarMoth() && p.isShiftKeyDown()) && hasLineOfSight(p));
            if (startled || player != null) {
                startleCooldown = tickCount + 82;
                if (escape(player)) return;
            }
        }
        if (tickCount < nextForage) return;
        nextForage = tickCount + 95 + random.nextInt(85);
        forage();
    }

    private boolean escape(Player player) {
        int awayX = player == null ? 0 : (int)Math.signum(getX() - player.getX());
        int awayZ = player == null ? 0 : (int)Math.signum(getZ() - player.getZ());
        if (awayX == 0 && awayZ == 0) awayX = random.nextBoolean() ? 1 : -1;
        BlockPos origin = blockPosition();
        BlockPos[] choices = {
                origin.offset(awayX * 4, 0, awayZ * 4),
                origin.offset(awayX * 3 - awayZ * 2, 0, awayZ * 3 + awayX * 2),
                origin.offset(awayX * 3 + awayZ * 2, 0, awayZ * 3 - awayX * 2)
        };
        for (BlockPos choice : choices) {
            for (int dy : new int[]{0, 1, -1}) {
                if (tryFlight(choice.above(dy), 0.98, true)) return true;
            }
        }
        // In a cramped place, a brief in-place lift is preferable to forcing a route through a hazard.
        return tryFlight(origin, 0.68, true);
    }

    private int preference(BlockPos pos) {
        var state = level().getBlockState(pos);
        if (isStarMoth() && state.is(NetherScrub.ASH_STAR_FLOWER.get())) return 3;
        return EmberMothSpawns.interest(state);
    }

    private void forage() {
        var interests = new ArrayList<BlockPos>();
        BlockPos origin = blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-4, -1, -4), origin.offset(4, 2, 4))) {
            if (level().hasChunkAt(pos) && preference(pos) > 0) interests.add(pos.immutable());
        }
        interests.sort(Comparator.comparingInt(this::preference).reversed()
                .thenComparingDouble(pos -> distanceToSqr(Vec3.atBottomCenterOf(pos))));
        int routeBudget = 8;
        for (BlockPos interest : interests) {
            for (int[] offset : NEAR_LIGHT) {
                BlockPos dest = interest.offset(offset[0], 0, offset[1]);
                // Two possible heights allow wall-mounted lights and flowers on one-block steps.
                for (int dy : new int[]{0, -1}) {
                    BlockPos perch = dest.above(dy);
                    double distance = distanceToSqr(Vec3.atBottomCenterOf(perch));
                    if (distance < 1.20 || distance > 36.0 || !EmberMothSpawns.safePerch(this, perch)) continue;
                    if (tryFlight(perch, 0.67, false)) return;
                    if (--routeBudget == 0) return;
                }
            }
        }
        // Occasional short hops keep open habitat alive when the nearest interest is out of reach.
        for (int i = 0; i < 3; i++) {
            BlockPos dest = origin.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3);
            if (dest.distSqr(origin) > 1.2 && tryFlight(dest, 0.54, false)) return;
        }
    }

    private boolean tryFlight(BlockPos perch, double lift, boolean startled) {
        if (!EmberMothSpawns.safePerch(this, perch)) return false;
        Vec3 start = position();
        Vec3 destination = Vec3.atBottomCenterOf(perch);
        double distance = start.distanceTo(destination);
        Flight proposed = new Flight(start, destination, lift, Mth.clamp(19 + (int)(distance * 5), 24, 46), startled);
        int samples = 8 + (int)Math.ceil(distance * 3);
        for (int i = 1; i <= samples; i++) {
            if (!EmberMothSpawns.clearFlightCell(this, proposed.position((double)i / samples))) return false;
        }
        flight = proposed;
        elapsed = 0;
        setNoGravity(true);
        posture(startled ? STARTLE : FLIGHT);
        return true;
    }

    @Override public void travel(Vec3 input) {
        if (level().isClientSide || flight == null) {
            super.travel(input);
            return;
        }
        Flight current = flight;
        Vec3 next = current.position((double)++elapsed / current.duration());
        if (!EmberMothSpawns.clearFlightCell(this, next)
                || (elapsed == current.duration() && !EmberMothSpawns.safePerch(this, BlockPos.containing(current.destination())))) {
            endFlight();
            return;
        }
        Vec3 motion = next.subtract(position());
        if (motion.horizontalDistanceSqr() > 0.0002) {
            float yaw = (float)(Mth.atan2(motion.z, motion.x) * 180 / Math.PI) - 90f;
            setYRot(Mth.rotLerp(0.24F, getYRot(), yaw));
            setYBodyRot(getYRot());
            setYHeadRot(getYRot());
        }
        move(MoverType.SELF, motion);
        // Delta is used for server-side interpolation and knockback only in the normal travel path.
        setDeltaMovement(Vec3.ZERO);
        if (elapsed >= current.duration() || position().distanceToSqr(next) > 0.08) endFlight();
        else if (elapsed >= current.duration() - 9) posture(LAND);
        else if (!current.startled() || elapsed >= 8) posture(FLIGHT);
    }

    private void endFlight() {
        flight = null;
        posture(PERCH);
        setDeltaMovement(Vec3.ZERO);
        setNoGravity(false);
        nextForage = tickCount + 90 + random.nextInt(85);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 2, state -> state.setAndContinue(CLIPS[posture()])));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_INSECT_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * (isStarMoth() ? 1.30F : 1.24F); }
    @Override protected float getSoundVolume() { return 0.42F; }

    private record Flight(Vec3 start, Vec3 destination, double lift, int duration, boolean startled) {
        Vec3 position(double time) {
            double eased = time * time * (3.0 - 2.0 * time);
            return start.lerp(destination, eased).add(0, lift * Math.sin(Math.PI * time), 0);
        }
    }
}
