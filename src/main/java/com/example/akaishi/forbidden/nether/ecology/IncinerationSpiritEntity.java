package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Mob;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Server-owned arena and combat state; existing GeckoLib clips use the original hit cues. */
public final class IncinerationSpiritEntity extends PathfinderMob implements GeoEntity {
    public static final byte IDLE = 0, SWEEP = 1, BOMB = 2;
    public static final int SWEEP_HIT = 16, SWEEP_END = 35, BOMB_AIM = 20, BOMB_RELEASE = 23, BOMB_END = 45;
    public static final byte COOL = 0, IGNITING = 1, OVERHEATED = 2;
    public static final float OVERHEAT_RATIO = .40F;
    public static final int IGNITION_TICKS = 24, RETREAT_TICKS = 100;
    public static final double AGGRO_RANGE = 16, LEASH_RANGE = 26;
    private static final double LEASH_HEIGHT = 7;
    private static final EntityDataAccessor<Byte> HEAT = SynchedEntityData.defineId(IncinerationSpiritEntity.class, EntityDataSerializers.BYTE);
    public static final double SWEEP_RANGE = 2.45D, BOMB_RANGE = 18.0D;
    private static final EntityDataAccessor<Byte> ATTACK = SynchedEntityData.defineId(IncinerationSpiritEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> START = SynchedEntityData.defineId(IncinerationSpiritEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> ATTACK_YAW = SynchedEntityData.defineId(IncinerationSpiritEntity.class, EntityDataSerializers.FLOAT);
    private static final String CLIP = "animation.incineration_spirit.";
    private static final TagKey<EntityType<?>> REMNANT_TARGETS = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation("forbidden_hex", "incineration_remnant_targets"));
    private static final RawAnimation IDLE_CLIP = RawAnimation.begin().thenLoop(CLIP + "idle");
    private static final RawAnimation SWEEP_CLIP = RawAnimation.begin().thenPlay(CLIP + "flame_sweep");
    private static final RawAnimation BOMB_CLIP = RawAnimation.begin().thenPlay(CLIP + "blast_bomb");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossBar = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
    private int cooldown;
    private Vec3 aim;
    private BlockPos arena;
    private int heatTicks;
    private int timeWithoutTarget;
    private int returnTicks;
    private boolean engaged, returning;
    private LivingEntity castTarget;
    private java.util.UUID activeBomb;
    private final Set<ServerPlayer> observers = new HashSet<>();

    public IncinerationSpiritEntity(EntityType<? extends IncinerationSpiritEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        xpReward = 20;
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 120).add(Attributes.ARMOR, 8)
                .add(Attributes.FOLLOW_RANGE, 24).add(Attributes.ATTACK_DAMAGE, 10).add(Attributes.KNOCKBACK_RESISTANCE, 0.75);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ATTACK, IDLE);
        entityData.define(START, 0);
        entityData.define(ATTACK_YAW, 0F);
        entityData.define(HEAT, COOL);
    }

    @Override protected void registerGoals() {
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true, false,
                mob -> mob.getType().is(REMNANT_TARGETS) && canAcquire(mob)));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, WitherSkeleton.class, 10, true, false, this::canAcquire));
        targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, this::canAcquire));
    }

    public void bindArena(BlockPos home) {
        arena = home.immutable();
        restrictTo(arena, (int) LEASH_RANGE);
        setPersistenceRequired();
    }

    public boolean insideArena(Vec3 point) {
        if (arena == null) return true;
        Vec3 relative = point.subtract(Vec3.atBottomCenterOf(arena));
        return Math.abs(relative.y) <= LEASH_HEIGHT && relative.horizontalDistanceSqr() <= LEASH_RANGE * LEASH_RANGE;
    }

    @Override public boolean isAlliedTo(Entity entity) {
        return entity instanceof IncinerationThrallEntity || super.isAlliedTo(entity);
    }

    private boolean canAcquire(LivingEntity entity) {
        return !returning && canKeepTarget(entity) && (engaged || arena == null ||
                entity.position().distanceToSqr(Vec3.atBottomCenterOf(arena)) <= AGGRO_RANGE * AGGRO_RANGE);
    }

    private boolean canKeepTarget(LivingEntity entity) {
        return entity != null && entity.level() == level() && insideArena(entity.position()) && canHit(entity);
    }

    @Override public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        observers.add(player);
    }

    @Override public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        observers.remove(player);
        bossBar.removePlayer(player);
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        if (arena != null && source.getEntity() instanceof LivingEntity attacker && !insideArena(attacker.position())) return false;
        return super.hurt(source, damage);
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        cancelCombat();
        bossBar.removeAllPlayers();
    }

    private void syncBar() {
        bossBar.setProgress(getHealth() / getMaxHealth());
        if (tickCount % 5 != 0) return;
        boolean hot = heatPhase() != COOL;
        bossBar.setColor(hot ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.RED);
        bossBar.setName(hot ? Component.translatable("boss.forbidden_hex.incineration_spirit.overheated", getDisplayName()) : getDisplayName());
        for (ServerPlayer player : observers) {
            if (engaged && !returning && isAlive() && !player.isSpectator() && insideArena(player.position()) && distanceToSqr(player) <= 26 * 26)
                bossBar.addPlayer(player);
            else bossBar.removePlayer(player);
        }
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        syncBar();
        LivingEntity target = getTarget();
        if (target != null && !canAcquire(target)) { setTarget(null); target = null; }
        if (arena != null) {
            if (!insideArena(position()) || (engaged && target == null && ++timeWithoutTarget >= RETREAT_TICKS)) startReturn();
            if (returning) { returnHome(); return; }
        }
        if (target != null) { engaged = true; timeWithoutTarget = 0; }
        if (attack() != IDLE) {
            if (castTarget != null && !canKeepTarget(castTarget)) { finishAttack(12); return; }
            updateAttack();
            return;
        }
        if (target != null && heatPhase() == COOL && getHealth() <= getMaxHealth() * OVERHEAT_RATIO) {
            entityData.set(HEAT, IGNITING);
            heatTicks = IGNITION_TICKS;
            com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                    com.example.akaishi.forbidden.sound.composer.BossAudioComposer.compose(
                            SoundEvents.BLAZE_AMBIENT, position(), 1.1F, .48F));
        }
        if (heatPhase() == IGNITING) {
            setDeltaMovement(Vec3.ZERO);
            if (heatTicks == IGNITION_TICKS || heatTicks % 8 == 0) {
                ((ServerLevel) level()).sendParticles(ParticleTypes.FLAME, getX(), getY() + 1.3, getZ(), 9, .42, .47, .42, .025);
            }
            if (--heatTicks <= 0) {
                entityData.set(HEAT, OVERHEATED);
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                        com.example.akaishi.forbidden.sound.composer.BossAudioComposer.compose(
                                SoundEvents.BLAZE_SHOOT, position(), .7F, .54F));
            }
            return;
        }
        if (cooldown > 0) { cooldown--; setDeltaMovement(Vec3.ZERO); return; }
        if (target == null) { setDeltaMovement(Vec3.ZERO); return; }
        face(yawToward(target.position()));
        double rangeSquared = distanceToSqr(target);
        if (rangeSquared > BOMB_RANGE * BOMB_RANGE || !hasLineOfSight(target)) {
            moveToward(target.position(), .15, true);
            return;
        }
        if (begin(rangeSquared <= SWEEP_RANGE * SWEEP_RANGE ? SWEEP : BOMB, target.getEyePosition())) castTarget = target;
    }

    private void moveToward(Vec3 point, double speed, boolean keepInside) {
        Vec3 offset = point.subtract(position());
        Vec3 desired = offset.lengthSqr() <= speed * speed ? offset : offset.normalize().scale(speed);
        for (Vec3 step : new Vec3[]{desired, new Vec3(desired.x * .7, .14, desired.z * .7),
                new Vec3(-desired.z, 0, desired.x), new Vec3(desired.z, 0, -desired.x)}) {
            if ((!keepInside || insideArena(position().add(step))) && level().noCollision(this, getBoundingBox().move(step))) {
                setDeltaMovement(step); return;
            }
        }
        setDeltaMovement(Vec3.ZERO);
    }

    private void startReturn() {
        if (returning) return;
        returning = true;
        returnTicks = 0;
        setTarget(null);
        cancelCombat();
        bossBar.removeAllPlayers();
    }

    private void cancelCombat() {
        finishAttack(0);
        if (activeBomb != null && level() instanceof ServerLevel server && server.getEntity(activeBomb) instanceof IncinerationBombEntity bomb)
            bomb.discard();
        activeBomb = null;
    }

    private void returnHome() {
        Vec3 home = Vec3.atBottomCenterOf(arena);
        if (++returnTicks > 100 && level().hasChunkAt(arena) && level().noCollision(this, getBoundingBox().move(home.subtract(position())))) {
            setPos(home);
        }
        if (position().distanceToSqr(home) < 1) {
            setDeltaMovement(Vec3.ZERO);
            engaged = returning = false;
            timeWithoutTarget = 0;
            entityData.set(HEAT, COOL);
            setHealth(getMaxHealth());
            cooldown = 12;
            return;
        }
        face(yawToward(home));
        moveToward(home, .23, false);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (arena != null) tag.put("IncinerationArena", NbtUtils.writeBlockPos(arena));
        tag.putBoolean("IncinerationReturning", returning);
        tag.putBoolean("IncinerationEngaged", engaged);
        tag.putByte("IncinerationHeat", heatPhase());
        tag.putInt("IncinerationHeatTicks", heatTicks);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("IncinerationArena", 10)) bindArena(NbtUtils.readBlockPos(tag.getCompound("IncinerationArena")));
        returning = arena != null && tag.getBoolean("IncinerationReturning");
        engaged = tag.getBoolean("IncinerationEngaged");
        byte saved = tag.getByte("IncinerationHeat");
        entityData.set(HEAT, saved == OVERHEATED || saved == IGNITING ? saved : COOL);
        heatTicks = Mth.clamp(tag.getInt("IncinerationHeatTicks"), 0, IGNITION_TICKS);
    }

    public byte heatPhase() { return entityData.get(HEAT); }
    public boolean isReturning() { return returning; }
    public BlockPos arenaAnchor() { return arena; }

    public boolean begin(byte action, Vec3 targetPoint) {
        if (!(level() instanceof ServerLevel) || !isAlive() || attack() != IDLE || returning || cooldown > 0 || heatPhase() == IGNITING || !insideArena(targetPoint)) return false;
        if (action != SWEEP && action != BOMB) return false;
        aim = targetPoint;
        entityData.set(ATTACK_YAW, yawToward(targetPoint));
        entityData.set(START, (int) level().getGameTime());
        entityData.set(ATTACK, action);
        face(attackYaw());
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                com.example.akaishi.forbidden.sound.composer.BossAudioComposer.compose(
                        SoundEvents.BLAZE_AMBIENT, position(), 0.85F, action == SWEEP ? 0.62F : 0.82F));
        return true;
    }

    private void updateAttack() {
        int age = attackAge();
        setDeltaMovement(Vec3.ZERO);
        face(attackYaw());
        if (attack() == SWEEP) {
            if (age == SWEEP_HIT) sweep();
            if (age >= SWEEP_END) finishAttack(heatPhase() == OVERHEATED ? 10 : 16);
        } else {
            if (age == BOMB_AIM && castTarget != null) {
                if (!hasLineOfSight(castTarget)) { finishAttack(12); return; }
                aim = castTarget.getEyePosition();
            }
            if (age == BOMB_RELEASE) throwBomb();
            if (age >= BOMB_END) finishAttack(heatPhase() == OVERHEATED ? 16 : 26);
        }
    }

    private void finishAttack(int recovery) {
        cooldown = recovery;
        aim = null;
        castTarget = null;
        entityData.set(ATTACK, IDLE);
    }

    private void sweep() {
        Vec3 forward = Vec3.directionFromRotation(0, attackYaw());
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                com.example.akaishi.forbidden.sound.composer.BossAudioComposer.compose(
                        SoundEvents.PLAYER_ATTACK_SWEEP, position(), 1.15F, 0.68F));
        for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SWEEP_RANGE, 0.35, SWEEP_RANGE), this::canHit)) {
            Vec3 offset = victim.position().subtract(position()).multiply(1, 0, 1);
            if (offset.lengthSqr() > SWEEP_RANGE * SWEEP_RANGE || offset.normalize().dot(forward) < 0.22 || !hasLineOfSight(victim)) continue;
            if (doHurtTarget(victim)) victim.setSecondsOnFire(2);
        }
    }

    private void throwBomb() {
        if (aim == null) return;
        Vec3 from = position().add(toWorldOffset(IncinerationSkillGeometry.BOMB_RELEASE_OFFSET, attackYaw()));
        if (level().clip(new net.minecraft.world.level.ClipContext(getEyePosition(), from,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this)).getType()
                != net.minecraft.world.phys.HitResult.Type.MISS) return;
        IncinerationBombEntity bomb = AkaishiForbiddenEntities.INCINERATION_BOMB.get().create(level());
        if (bomb == null) return;
        bomb.setOwner(this);
        bomb.setPos(from);
        Vec3 vel = aim.subtract(from);
        bomb.shoot(vel.x, vel.y, vel.z, 0.58F, 0F);
        if (!level().addFreshEntity(bomb)) return;
        activeBomb = bomb.getUUID();
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                com.example.akaishi.forbidden.sound.composer.BossAudioComposer.compose(
                        SoundEvents.BLAZE_SHOOT, from, 1.15F, 0.76F));
    }

    private boolean canHit(LivingEntity target) {
        return target != this && insideArena(target.position()) && target.isAlive() && !isAlliedTo(target) && !(target instanceof IncinerationSpiritEntity)
                && (!(target instanceof Player player) || !player.isCreative() && !player.isSpectator());
    }

    private float yawToward(Vec3 point) {
        Vec3 offset = point.subtract(position());
        return (float) (Mth.atan2(-offset.x, offset.z) * Mth.RAD_TO_DEG);
    }

    private void face(float yaw) {
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    public static Vec3 toWorldOffset(Vec3 model, float yaw) {
        return new Vec3(model.x, model.y, -model.z).yRot(-yaw * Mth.DEG_TO_RAD);
    }

    public byte attack() { return entityData.get(ATTACK); }
    public int attackAge() { return Math.max(0, (int) level().getGameTime() - entityData.get(START)); }
    public float attackYaw() { return entityData.get(ATTACK_YAW); }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 0, state -> state.setAndContinue(switch (attack()) {
            case SWEEP -> SWEEP_CLIP;
            case BOMB -> BOMB_CLIP;
            default -> IDLE_CLIP;
        })));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }
}
