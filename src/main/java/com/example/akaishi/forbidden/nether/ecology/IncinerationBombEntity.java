package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class IncinerationBombEntity extends ThrowableProjectile implements GeoEntity {
    public static final int BURST_TICKS = 13;
    public static final double RADIUS = 2.25;
    private static final EntityDataAccessor<Integer> IMPACT = SynchedEntityData.defineId(IncinerationBombEntity.class, EntityDataSerializers.INT);
    private static final RawAnimation FLIGHT = RawAnimation.begin().thenLoop("animation.incineration_spirit.bomb_flight");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);

    public IncinerationBombEntity(EntityType<? extends IncinerationBombEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override protected void defineSynchedData() { entityData.define(IMPACT, -1); }
    @Override protected float getGravity() { return 0; }

    @Override public void tick() {
        if (impacting()) {
            if (!level().isClientSide && impactAge() >= BURST_TICKS) discard();
            return;
        }
        if (!level().isClientSide && (tickCount > 45 || getOwner() == null || !getOwner().isAlive()
                || getOwner() instanceof IncinerationSpiritEntity boss && (boss.isReturning() || !boss.insideArena(position())))) {
            discard();
            return;
        }
        super.tick();
    }

    @Override protected boolean canHitEntity(Entity candidate) {
        return super.canHitEntity(candidate) && candidate instanceof LivingEntity victim && canAffect(victim);
    }

    @Override protected void onHit(HitResult hit) {
        if (level().isClientSide || impacting()) return;
        Vec3 direction = getDeltaMovement().normalize();
        Vec3 origin = hit.getLocation().subtract(direction.scale(0.09));
        setPos(origin);
        setDeltaMovement(Vec3.ZERO);
        entityData.set(IMPACT, (int) level().getGameTime());
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                com.example.akaishi.forbidden.sound.composer.BossAudioComposer.compose(
                        SoundEvents.GENERIC_EXPLODE, origin, 0.85F, 1.24F));
        for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(RADIUS), this::canAffect)) {
            Vec3 point = victim.getBoundingBox().getCenter();
            double distance = point.distanceTo(origin);
            if (distance >= RADIUS || level().clip(new ClipContext(origin, point, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            double strength = 1 - distance / RADIUS;
            if (victim.hurt(damageSources().indirectMagic(this, getOwner()), (float) (3 + 8 * strength))) {
                victim.knockback(0.7 * strength, origin.x - victim.getX(), origin.z - victim.getZ());
            }
        }
    }

    private boolean canAffect(LivingEntity victim) {
        Entity owner = getOwner();
        return victim.isAlive() && victim != owner
                && (!(owner instanceof IncinerationSpiritEntity boss) || boss.insideArena(victim.position())) && !(victim instanceof IncinerationSpiritEntity)
                && (owner == null || !owner.isAlliedTo(victim))
                && (!(victim instanceof Player player) || !player.isCreative() && !player.isSpectator());
    }

    public boolean impacting() { return entityData.get(IMPACT) >= 0; }
    public int impactAge() { return Math.max(0, (int) level().getGameTime() - entityData.get(IMPACT)); }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "flight", 0, state -> state.setAndContinue(FLIGHT)));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }
}