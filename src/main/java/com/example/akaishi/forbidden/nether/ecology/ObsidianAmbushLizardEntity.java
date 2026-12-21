package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Comparator;

public final class ObsidianAmbushLizardEntity extends UpperWildAnimal implements GeoEntity {
    public static final float WIDTH = 0.85F;
    public static final float HEIGHT = 0.68F;
    private static final int LUNGE_START = 14;
    private static final int HIT_TICK = 16;
    private static final int AMBUSH_LENGTH = 27;
    private static final int ATTACK_COOLDOWN = 100;
    private static final int PREY_FLOOR = 4;
    private static final double HOME_RANGE_SQ = 32 * 32;
    private static final EntityDataAccessor<Boolean> AMBUSHING = SynchedEntityData.defineId(
            ObsidianAmbushLizardEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.obsidian_ambush_lizard.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.obsidian_ambush_lizard.walk");
    private static final RawAnimation AMBUSH = RawAnimation.begin().thenPlay("animation.obsidian_ambush_lizard.ambush");

    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private BlockPos home;
    private LivingEntity victim;
    private Player warned;
    private int warningTicks;
    private int attackTicks;
    private int cooldown;
    private boolean hunting;

    public ObsidianAmbushLizardEntity(EntityType<? extends ObsidianAmbushLizardEntity> type, Level level) {
        super(type, level, CropKind.PEPPER);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.ARMOR, 4)
                .add(Attributes.ATTACK_DAMAGE, 6).add(Attributes.MOVEMENT_SPEED, 0.23)
                .add(Attributes.FOLLOW_RANGE, 16);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(AMBUSHING, false);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (occupiedWithBreeding()) return;
        if (!(level() instanceof ServerLevel level)) return;
        if (home == null) home = blockPosition();
        if (cooldown > 0) cooldown--;
        if (attackTicks > 0) {
            tickAmbush(level);
            return;
        }
        if (cooldown == 0 && handleThreat(level)) return;
        if (!ObsidianAmbushLizardSpawns.inHabitat(level, blockPosition()) || !withinHome(position())) return;
        if (cooldown == 0 && (tickCount + getId()) % 40 == 0) startHunt(level);
        if (attackTicks == 0 && tickCount % 120 == 0 && random.nextBoolean()) {
            Vec3 destination = Vec3.atBottomCenterOf(blockPosition().offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3));
            if (safeLine(level, destination)) getNavigation().moveTo(destination.x, destination.y, destination.z, 0.8);
        }
    }

    @Override protected boolean safeToFeed() {
        return super.safeToFeed() && attackTicks == 0 && warningTicks == 0;
    }

    private boolean handleThreat(ServerLevel level) {
        LivingEntity attacker = getLastHurtByMob();
        if (tickCount - getLastHurtByMobTimestamp() <= 100 && validTarget(attacker)
                && distanceToSqr(attacker) <= 36 && hasLineOfSight(attacker)) {
            startAmbush(attacker, false);
            return true;
        }
        Player player = level.getNearestPlayer(this, 4.5);
        if (level.getDifficulty() == Difficulty.PEACEFUL || !validTarget(player) || !hasLineOfSight(player)) {
            warned = null;
            warningTicks = 0;
            return false;
        }
        getNavigation().stop();
        getLookControl().setLookAt(player, 45, 25);
        if (warned != player) {
            warned = player;
            warningTicks = 0;
            com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                    com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.hostileSkill(
                            SoundEvents.CAT_HISS, position(), 0.65F, 0.62F, true));
        }
        if (++warningTicks >= 20) startAmbush(player, false);
        return true;
    }

    private void startHunt(ServerLevel level) {
        if (NetherEcologySites.isNearBuiltArea(level, blockPosition())) return;
        GrayManeHunts hunts = GrayManeHunts.get(level);
        if (hunts.isFed(getUUID(), level.getGameTime()) || hunts.isAreaBusy(level, home)) return;
        var prey = level.getEntitiesOfClass(GraytailRockRatEntity.class, getBoundingBox().inflate(48, 12, 48),
                        rat -> GrayManeHunterEntity.isPrey(rat) && distanceToSqr(rat) <= 48 * 48)
                .stream().sorted(Comparator.comparingDouble(this::distanceToSqr)).limit(16)
                .filter(rat -> GrayManeHunterSpawns.upper(level, rat.blockPosition())
                        && !GrayManeHunterEntity.protectedGround(level, rat))
                .toList();
        if (prey.size() < PREY_FLOOR) return;
        prey.stream().filter(rat -> distanceToSqr(rat) <= 36 && withinHome(rat.position()) && hasLineOfSight(rat))
                .filter(rat -> safeLine(level, rat.position()))
                .findFirst().ifPresent(rat -> {
                    if (hunts.reserve(level, getUUID(), this, rat, home)) startAmbush(rat, true);
                });
    }

    private void startAmbush(LivingEntity target, boolean activelyHunting) {
        victim = target;
        hunting = activelyHunting;
        attackTicks = 1;
        warningTicks = 0;
        getNavigation().stop();
        entityData.set(AMBUSHING, true);
    }

    private void tickAmbush(ServerLevel level) {
        attackTicks++;
        boolean targetValid = validTarget(victim) && distanceToSqr(victim) <= 36
                && (!hunting || GrayManeHunterEntity.isPrey(victim) && withinHome(victim.position()));
        if (targetValid && attackTicks <= HIT_TICK) {
            getLookControl().setLookAt(victim, 45, 25);
            if (attackTicks >= LUNGE_START && hasLineOfSight(victim)) lunge(level);
            if (attackTicks == HIT_TICK && distanceToSqr(victim) <= 2.1 * 2.1 && hasLineOfSight(victim)
                    && safeLine(level, victim.position()) && (!hunting || !GrayManeHunterEntity.protectedGround(level, victim))) {
                GrayManeHunts hunts = hunting ? GrayManeHunts.get(level) : null;
                GrayManeHunts.Hunt hunt = hunts == null ? null : hunts.current(level, getUUID());
                if (!hunting || hunt != null && hunt.prey().equals(victim.getUUID())) {
                    if (doHurtTarget(victim) && hunting && !victim.isAlive()) hunts.finish(getUUID(), hunt, level.getGameTime());
                }
            }
        }
        if (attackTicks < AMBUSH_LENGTH) return;
        if (hunting) GrayManeHunts.get(level).cancel(getUUID(), getUUID());
        attackTicks = 0;
        cooldown = ATTACK_COOLDOWN;
        victim = null;
        hunting = false;
        entityData.set(AMBUSHING, false);
    }

    private void lunge(ServerLevel level) {
        Vec3 direction = new Vec3(victim.getX() - getX(), 0, victim.getZ() - getZ());
        double distance = direction.length();
        if (distance < 1.45) return;
        Vec3 step = direction.scale(Math.min(1.2, distance - 1.35) / distance);
        if (safeLine(level, position().add(step))) move(MoverType.SELF, step);
    }

    private boolean safeLine(ServerLevel level, Vec3 point) {
        if (Math.abs(point.y - getY()) > 0.5 || !withinHome(point)) return false;
        Vec3 path = new Vec3(point.x - getX(), 0, point.z - getZ());
        int steps = Math.max(1, (int) Math.ceil(path.length() * 4));
        for (int step = 1; step <= steps; step++) {
            Vec3 offset = path.scale((double) step / steps);
            if (!GrayManeHunterSpawns.safeStep(level, getType(), position().add(offset))
                    || level.getBlockCollisions(this, getBoundingBox().move(offset)).iterator().hasNext()) return false;
        }
        return true;
    }

    private boolean validTarget(LivingEntity entity) {
        return entity != null && entity != this && entity.isAlive() && entity.level() == level() && canAttack(entity)
                && (!(entity instanceof Player player) || !player.isCreative() && !player.isSpectator());
    }

    private boolean withinHome(Vec3 point) {
        return point.distanceToSqr(Vec3.atBottomCenterOf(home)) <= HOME_RANGE_SQ;
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (home != null) tag.putLong("AmbushHome", home.asLong());
        tag.putInt("AmbushCooldown", attackTicks > 0 ? ATTACK_COOLDOWN : cooldown);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("AmbushHome")) home = BlockPos.of(tag.getLong("AmbushHome"));
        cooldown = Math.max(0, Math.min(ATTACK_COOLDOWN, tag.getInt("AmbushCooldown")));
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 1, state -> {
            if (entityData.get(AMBUSHING)) return state.setAndContinue(AMBUSH);
            return state.setAndContinue(state.isMoving() ? WALK : IDLE);
        }));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animations;
    }
}
