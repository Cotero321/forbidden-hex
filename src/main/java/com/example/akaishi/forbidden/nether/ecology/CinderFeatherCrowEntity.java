package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;

import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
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

/** Short flights between checked perches, with fixed budgets for sensing and route selection. */
public final class CinderFeatherCrowEntity extends UpperWildAnimal implements GeoEntity {
    public static final byte PERCH = 0, FLIGHT = 1, STARTLE = 2, LAND = 3, PECK = 4;
    private static final EntityDataAccessor<Byte> POSTURE = SynchedEntityData.defineId(CinderFeatherCrowEntity.class, EntityDataSerializers.BYTE);
    private static final RawAnimation[] CLIPS = {
            RawAnimation.begin().thenLoop("animation.cinder_feather_crow.perch"),
            RawAnimation.begin().thenLoop("animation.cinder_feather_crow.flight"),
            RawAnimation.begin().thenPlay("animation.cinder_feather_crow.startle"),
            RawAnimation.begin().thenPlay("animation.cinder_feather_crow.land"),
            RawAnimation.begin().thenPlay("animation.cinder_feather_crow.peck")
    };
    private static final int[][] DIRECTIONS = {{1,0},{1,1},{0,1},{-1,1},{-1,0},{-1,-1},{0,-1},{1,-1}};
    private static final int[] HEIGHTS = {1, 0, 2, -1, 3, -2};
    private static final int[] ESCAPE_HEIGHTS = {1, 0, 2, -1, -2};
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private int nextSense, nextActivity, nextStartle, peckUntil;
    private Flight flight;
    private int elapsed;
    private boolean wakeOnHurt;

    public CinderFeatherCrowEntity(EntityType<? extends CinderFeatherCrowEntity> type, Level level) {
        super(type, level, CropKind.FRUIT);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 6).add(Attributes.FOLLOW_RANGE, 8);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(POSTURE, PERCH);
    }

    public byte posture() { return entityData.get(POSTURE); }
    public boolean gray() { return getType() == AkaishiForbiddenEntities.GRAY_CROW.get(); }
    private void posture(byte pose) { entityData.set(POSTURE, pose); }
    @Override public int getMaxSpawnClusterSize() { return 1; }
    @Override public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source, amount)) return false;
        if (!level().isClientSide && isAlive()) wakeOnHurt = true;
        return true;
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (occupiedWithBreeding()) return;
        if (!(level() instanceof ServerLevel level) || flight != null) return;
        // Flight is transient. From an unloaded mid-air position, use normal gravity and settle again.
        if (isNoGravity()) setNoGravity(false);
        if (!onGround() || !CinderFeatherCrowSpawns.inHabitat(level, blockPosition())) {
            posture(PERCH);
            return;
        }
        if (nextActivity == 0) nextActivity = tickCount + 37 + random.nextInt(29);
        if (wakeOnHurt || (tickCount >= nextSense && tickCount >= nextStartle)) {
            boolean startled = wakeOnHurt;
            wakeOnHurt = false;
            nextSense = tickCount + 14 + random.nextInt(9);
            Player player = level.getNearestPlayer(getX(), getY(), getZ(), 4.4,
                    entity -> entity instanceof Player p && p.isAlive() && !p.isCreative() && !p.isSpectator()
                            && (!p.isShiftKeyDown() || distanceToSqr(p) <= 2.25) && hasLineOfSight(p));
            if (startled || player != null) {
                nextStartle = tickCount + 87;
                if (escape(level, player)) return;
            }
        }
        if (posture() == PECK && tickCount >= peckUntil) posture(PERCH);
        if (tickCount < nextActivity) return;
        nextActivity = tickCount + 95 + random.nextInt(90);
        BlockPos point = CinderFeatherCrowFood.nearest(level, blockPosition());
        if (point != null && tryForage(level, point)) return;
        if (!gray() || !circleRemains(level)) patrol(level);
    }

    private boolean circleRemains(ServerLevel level) {
        var origin = blockPosition();
        int start = random.nextInt(8);
        int attempts = 2;
        for (int turn = 0; turn < 8; turn++) {
            int[] dir = DIRECTIONS[(start + turn) % 8];
            for (int distance = 5; distance >= 2; distance--) {
                var column = origin.offset(dir[0] * distance, 0, dir[1] * distance);
                for (int dy : HEIGHTS) {
                    var feet = column.above(dy);
                    if (!CinderFeatherCrowSpawns.remains(level, feet)
                            || !CinderFeatherCrowSpawns.safePerch(level, getType(), feet)) continue;
                    if (orbit(level, feet)) return true;
                    if (--attempts == 0) return false;
                }
            }
        }
        return CinderFeatherCrowSpawns.remains(level, origin)
                && CinderFeatherCrowSpawns.safePerch(level, getType(), origin) && orbit(level, origin);
    }

    private boolean orbit(ServerLevel level, BlockPos feet) {
        var dest = Vec3.atBottomCenterOf(feet);
        double angle = position().distanceToSqr(dest) < 1 ? random.nextDouble() * 2 * Math.PI
                : Math.atan2(getZ() - dest.z, getX() - dest.x);
        return launchChecked(level, new Flight(position(), dest, 3.5, 128, false, null,
                angle, random.nextBoolean() ? 1 : -1), 128);
    }

    private boolean tryForage(ServerLevel level, BlockPos point) {
        var origin = blockPosition();
        if (point.distSqr(origin) <= 2.0) return peck(level, point);
        if (tryFlight(level, point, 1.12, false, point)) return true;
        for (int index = 0; index < DIRECTIONS.length; index += 2) {
            int[] direction = DIRECTIONS[index];
            if (tryFlight(level, point.offset(direction[0], 0, direction[1]), 1.25, false, point)) return true;
        }
        return false;
    }

    private boolean peck(ServerLevel level, BlockPos point) {
        if (!CinderFeatherCrowFood.take(level, point)) return false;
        turnToward(Vec3.atBottomCenterOf(point).subtract(position()), 1f);
        posture(PECK);
        peckUntil = tickCount + 25;
        return true;
    }

    private void patrol(ServerLevel level) {
        BlockPos origin = blockPosition();
        int start = random.nextInt(DIRECTIONS.length);
        int routes = 4;
        for (int turn = 0; turn < DIRECTIONS.length; turn++) {
            int[] direction = DIRECTIONS[(start + turn) % DIRECTIONS.length];
            int distance = 3 + random.nextInt(4);
            BlockPos column = origin.offset(direction[0] * distance, 0, direction[1] * distance);
            for (int dy : HEIGHTS) {
                BlockPos dest = column.above(dy);
                if (!CinderFeatherCrowSpawns.preferredPerch(level, dest)) continue;
                if (tryFlight(level, dest, 1.18, false, null) || --routes == 0) return;
            }
        }
    }

    private boolean escape(ServerLevel level, Player player) {
        int awayX = player == null ? 0 : (int)Math.signum(getX() - player.getX());
        int awayZ = player == null ? 0 : (int)Math.signum(getZ() - player.getZ());
        if (awayX == 0 && awayZ == 0) awayX = random.nextBoolean() ? 1 : -1;
        BlockPos origin = blockPosition();
        BlockPos[] columns = {
                origin.offset(awayX * 6, 0, awayZ * 6),
                origin.offset(awayX * 4 - awayZ * 2, 0, awayZ * 4 + awayX * 2),
                origin.offset(awayX * 4 + awayZ * 2, 0, awayZ * 4 - awayX * 2)
        };
        int routes = 4;
        for (BlockPos column : columns) {
            for (int dy : ESCAPE_HEIGHTS) {
                BlockPos dest = column.above(dy);
                if (!CinderFeatherCrowSpawns.safePerch(level, getType(), dest)) continue;
                if (launch(level, dest, 1.6, true, null)) return true;
                if (--routes == 0) break;
            }
            if (routes == 0) break;
        }
        return tryFlight(level, origin, 1.1, true, null);
    }

    private boolean tryFlight(ServerLevel level, BlockPos land, double lift, boolean scared, BlockPos food) {
        return CinderFeatherCrowSpawns.safePerch(level, getType(), land) && launch(level, land, lift, scared, food);
    }

    private boolean launch(ServerLevel level, BlockPos land, double lift, boolean scared, BlockPos food) {
        Vec3 dest = Vec3.atBottomCenterOf(land);
        double distance = position().distanceTo(dest);
        if (distance > 12) return false;
        int duration = Mth.clamp(19 + (int)(distance * (scared ? 2.1 : 3.3)), 24, 54);
        Flight proposed = new Flight(position(), dest, lift, duration, scared, food, 0, 0);
        return launchChecked(level, proposed, 9 + (int)Math.ceil(distance * 5));
    }

    private boolean launchChecked(ServerLevel level, Flight proposed, int samples) {
        for (int sample = 1; sample <= samples; sample++) {
            if (!CinderFeatherCrowSpawns.clearFlightCell(level, getType(), proposed.position((double)sample / samples))) return false;
        }
        flight = proposed;
        elapsed = 0;
        setNoGravity(true);
        turnToward(proposed.position(.1).subtract(position()), 1f);
        posture(proposed.scared() ? STARTLE : FLIGHT);
        return true;
    }

    @Override public void travel(Vec3 input) {
        if (!(level() instanceof ServerLevel level) || flight == null) {
            super.travel(input);
            return;
        }
        var current = flight;
        Vec3 next = current.position((double)++elapsed / current.duration());
        boolean atDestination = elapsed == current.duration();
        if (isNoAi() || !isAlive() || !CinderFeatherCrowSpawns.clearFlightCell(level, getType(), next)
                || (atDestination && !CinderFeatherCrowSpawns.safePerch(level, getType(), BlockPos.containing(current.destination())))) {
            endFlight(null);
            return;
        }
        Vec3 move = next.subtract(position());
        turnToward(move, 0.38f);
        move(MoverType.SELF, move);
        setDeltaMovement(Vec3.ZERO);
        if (position().distanceToSqr(next) > 0.07) endFlight(null);
        else if (atDestination) endFlight(current.food());
        else if (elapsed >= current.duration() - 10) posture(LAND);
        else if (!current.scared() || elapsed >= 8) posture(FLIGHT);
    }

    private void turnToward(Vec3 direction, float blend) {
        if (direction.horizontalDistanceSqr() <= 0.0002) return;
        float yaw = (float)(Mth.atan2(direction.z, direction.x) * 180 / Math.PI) - 90f;
        setYRot(Mth.rotLerp(blend, getYRot(), yaw));
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
    }

    private void endFlight(BlockPos food) {
        flight = null;
        posture(PERCH);
        setNoGravity(false);
        setDeltaMovement(Vec3.ZERO);
        nextActivity = tickCount + 90 + random.nextInt(80);
        if (food != null && level() instanceof ServerLevel level) peck(level, food);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 2, state -> state.setAndContinue(CLIPS[posture()])));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }

    private record Flight(Vec3 start, Vec3 destination, double lift, int duration, boolean scared, BlockPos food,
                          double bearing, int spin) {
        Vec3 position(double time) {
            if (spin != 0) {
                // Rise first, make one full turn around the rib, then fold in towards its crest.
                double phase = Mth.clamp((time - .25) / .55, 0, 1);
                double angle = bearing + spin * Math.PI * 2 * phase;
                double height = Math.max(start.y, destination.y) + lift;
                Vec3 ring = new Vec3(destination.x + 2.6 * Math.cos(angle), height,
                        destination.z + 2.6 * Math.sin(angle));
                if (time < .25) {
                    double t = time / .25;
                    return start.lerp(ring, t*t).add(0, (height - start.y) * 2*t*(1-t), 0);
                }
                if (time <= .8) return ring;
                double t = (time - .8) / .2;
                return ring.lerp(destination, t*(2-t)).add(0, (height - destination.y) * 2*t*(1-t), 0);
            }
            double eased = time * time * (3.0 - 2.0 * time);
            return start.lerp(destination, eased).add(0, lift * Math.sin(Math.PI * time), 0);
        }
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CROW_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CROW_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CROW_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * (gray() ? 0.90F : 1.00F); }
    @Override protected float getSoundVolume() { return gray() ? 0.65F : 0.68F; }
}
