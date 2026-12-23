package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class LostTowner extends PathfinderMob implements GeoEntity {
    private static final EntityDataAccessor<Boolean> RECALLING =
            SynchedEntityData.defineId(LostTowner.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.lost_towner.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.lost_towner.walk");
    private static final RawAnimation RECALL = RawAnimation.begin().thenLoop("animation.lost_towner.recall");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    // Same local coordinates as EmberDeepLayout. Positive d points north.
    private record Stop(int x, int d, int pause, float yaw) {
        Stop(int x, int d) { this(x, d, 0, 0); }
    }

    public enum Route {
        SCHOOL(-221, new Stop(-22,101,192,0), new Stop(-22,109), new Stop(-22,115,64,-90),
                new Stop(-34,115), new Stop(-46,115), new Stop(-46,108,128,0)),
        ARCHIVE(-213, new Stop(-44,152,192,180), new Stop(-50,152,128,180),
                new Stop(-52,150), new Stop(-52,146,128,0), new Stop(-42,146),
                new Stop(-38,152,128,180), new Stop(-30,150), new Stop(-20,150,64,-90)),
        WATCH(-213, new Stop(44,150,192,0), new Stop(34,150), new Stop(22,150),
                new Stop(10,150), new Stop(0,150,64,180), new Stop(0,139), new Stop(0,128),
                new Stop(0,117), new Stop(0,106), new Stop(0,94,192,0));

        private final int y;
        private final Stop[] stops;
        Route(int y, Stop... stops) { this.y = y; this.stops = stops; }

        public BlockPos start(BlockPos origin) { return point(origin, 0); }
        private BlockPos point(BlockPos origin, int index) {
            Stop stop = stops[index];
            return origin.offset(stop.x, 0, -stop.d).atY(y);
        }
    }

    private Route route;
    private BlockPos origin;
    private int index, pause, travelTicks, retry;
    private int direction = 1;

    public LostTowner(EntityType<? extends LostTowner> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, .22);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(RECALLING, false);
    }

    public void bind(Route route, BlockPos origin) {
        this.route = route;
        this.origin = origin.immutable();
        setPersistenceRequired();
    }

    private void advance() {
        if (index == 0) direction = 1;
        if (index == route.stops.length - 1) direction = -1;
        index += direction;
        travelTicks = retry = 0;
        entityData.set(RECALLING, false);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (route == null || !(level() instanceof ServerLevel world)) return;
        BlockPos dest = route.point(origin, index);
        if (isLeashed() || isPassenger() || !world.hasChunkAt(dest)) {
            getNavigation().stop();
            entityData.set(RECALLING, false);
            return;
        }
        Stop stop = route.stops[index];
        Vec3 target = Vec3.atBottomCenterOf(dest);
        if (position().distanceToSqr(target) < .81) {
            getNavigation().stop();
            if (pause == 0) pause = stop.pause;
            if (pause > 0) {
                setYRot(stop.yaw);
                setYHeadRot(stop.yaw);
                setYBodyRot(stop.yaw);
                entityData.set(RECALLING, true);
                if (--pause > 0) return;
            }
            advance();
            return;
        }
        entityData.set(RECALLING, false);
        pause = 0;
        if (++travelTicks > 260) {
            // Abandon a blocked leg and walk back rather than tunnelling or teleporting.
            getNavigation().stop();
            direction = -direction;
            advance();
            return;
        }
        if (retry > 0) retry--;
        if (retry == 0 && getNavigation().isDone() && position().distanceToSqr(target) < 24*24) {
            retry = 40;
            getNavigation().moveTo(target.x, target.y, target.z, .64);
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (route == null) return;
        tag.putString("Route", route.name());
        tag.putLong("Origin", origin.asLong());
        tag.putInt("Stop", index);
        tag.putBoolean("Returning", direction < 0);
        tag.putInt("Pause", pause);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (!tag.contains("Origin")) return;
        for (Route candidate : Route.values()) {
            if (!candidate.name().equals(tag.getString("Route"))) continue;
            bind(candidate, BlockPos.of(tag.getLong("Origin")));
            index = Mth.clamp(tag.getInt("Stop"), 0, route.stops.length-1);
            direction = tag.getBoolean("Returning") ? -1 : 1;
            pause = Mth.clamp(tag.getInt("Pause"), 0, route.stops[index].pause);
            break;
        }
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 5, state -> state.setAndContinue(
                entityData.get(RECALLING) ? RECALL : state.isMoving() ? WALK : IDLE)));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_DEATH.get(); }
    @Override public int getAmbientSoundInterval() { return 160; }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 0.96F; }
    @Override protected float getSoundVolume() { return 0.58F; }
}
