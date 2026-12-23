package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.gameevent.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;
import java.util.UUID;
import java.util.function.BiConsumer;

public final class Lightless extends Monster implements GeoEntity {
    private static final TagKey<Biome> DARK = TagKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "lightless_habitat"));
    private static final EntityDataAccessor<Boolean> ALERT =
            SynchedEntityData.defineId(Lightless.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.lightless.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.lightless.walk");
    private static final RawAnimation LISTEN = RawAnimation.begin().thenLoop("animation.lightless.listen");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final DynamicGameEventListener<Ear> ear = new DynamicGameEventListener<>(new Ear());
    private Vec3 sound;
    private UUID source;
    private long expires, nextBite, lureUntil;

    public Lightless(EntityType<? extends Lightless> type, Level level) {
        super(type, level);
        xpReward = 7;
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 34)
                .add(Attributes.ATTACK_DAMAGE, 7).add(Attributes.MOVEMENT_SPEED, .27)
                .add(Attributes.FOLLOW_RANGE, 24);
    }

    public static void placements(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.LIGHTLESS.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (type, world, reason, pos, random) ->
                        world.getLevel().dimension() == EmberGate.EMBER && world.getBiome(pos).is(DARK)
                                && Monster.checkMonsterSpawnRules(type, world, reason, pos, random)
                                && (reason != MobSpawnType.NATURAL || world instanceof ServerLevel level
                                && !NetherEcologySites.isNearBuiltArea(level, pos)
                                && level.getEntitiesOfClass(Lightless.class, type.getDimensions()
                                        .makeBoundingBox(Vec3.atBottomCenterOf(pos)).inflate(32, 14, 32),
                                        Lightless::isAlive).size() < 2),
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ALERT, false);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Investigate());
        goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, .65, .02F));
    }

    @Override public void updateDynamicGameEventListener(BiConsumer<DynamicGameEventListener<?>, ServerLevel> action) {
        if (level() instanceof ServerLevel server) action.accept(ear, server);
    }

    private void hear(Vec3 at, Player player) {
        sound = at;
        source = player == null ? null : player.getUUID();
        expires = level().getGameTime() + 100;
    }

    private boolean eligible(Player player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator() && canAttack(player);
    }

    private final class Ear implements GameEventListener {
        private final PositionSource position = new EntityPositionSource(Lightless.this, .8F);
        @Override public PositionSource getListenerSource() { return position; }
        @Override public int getListenerRadius() { return 20; }

        @Override public boolean handleGameEvent(ServerLevel world, GameEvent event, GameEvent.Context context, Vec3 at) {
            if (!isAlive() || isNoAi()) return false;
            Entity emitter = context.sourceEntity();
            if (event == GameEvent.PROJECTILE_LAND && emitter instanceof Projectile projectile) {
                if (projectile.getOwner() instanceof Player owner && !eligible(owner)) return false;
                hear(at, null);
                lureUntil = world.getGameTime() + 32;
                return true;
            }
            if (!(emitter instanceof Player player) || !eligible(player) || player.dampensVibrations()) return false;
            boolean movement = event == GameEvent.STEP || event == GameEvent.HIT_GROUND || event == GameEvent.SWIM;
            if (movement) {
                if (player.isSteppingCarefully() || player.isShiftKeyDown() || world.getGameTime() < lureUntil
                        || player.getBlockStateOn().is(BlockTags.DAMPENS_VIBRATIONS)) return false;
                int range = player.isSprinting() ? 20 : 12;
                if (distanceToSqr(at) > range*range) return false;
            } else if (event != GameEvent.BLOCK_DESTROY && event != GameEvent.BLOCK_PLACE
                    && event != GameEvent.CONTAINER_OPEN && event != GameEvent.PROJECTILE_SHOOT) return false;
            hear(at, player);
            return true;
        }
    }

    @Override public boolean hurt(DamageSource damage, float amount) {
        if (!super.hurt(damage, amount)) return false;
        if (!level().isClientSide && damage.getDirectEntity() instanceof Player attacker && eligible(attacker)) {
            lureUntil = 0;
            hear(attacker.position(), attacker);
        }
        return true;
    }

    // Only the recorded location drives navigation. A player who leaves it silently is not followed.
    private final class Investigate extends Goal {
        private long nextPath;
        private int windup;
        private UUID biting;
        private Vec3 strike;

        Investigate() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public boolean canUse() { return sound != null && level().getGameTime() < expires; }
        @Override public void start() {
            entityData.set(ALERT, true);
            getNavigation().stop();
            nextPath = level().getGameTime() + 8;
        }
        @Override public void stop() {
            windup = 0;
            entityData.set(ALERT, false);
            getNavigation().stop();
        }

        private Player inReach(UUID id, Vec3 at) {
            if (id == null) return null;
            Player player = level().getPlayerByUUID(id);
            return player != null && eligible(player) && !player.isShiftKeyDown() && !player.isSteppingCarefully()
                    && player.distanceToSqr(at) <= 4 && distanceToSqr(player) <= 5 && hasLineOfSight(player)
                    ? player : null;
        }

        @Override public void tick() {
            long now = level().getGameTime();
            if (windup > 0) {
                if (--windup == 0 && biting.equals(source)) {
                    Player victim = inReach(biting, strike);
                    if (victim != null) doHurtTarget(victim);
                }
                return;
            }
            getLookControl().setLookAt(sound.x, sound.y+.6, sound.z);
            if (now >= nextBite && inReach(source, sound) != null) {
                getNavigation().stop();
                biting = source;
                strike = sound;
                windup = 9;
                nextBite = now + 32;
                triggerAnim("body", "bite");
            } else if (distanceToSqr(sound) < 1.44) {
                getNavigation().stop();
            } else if (now >= nextPath && level().hasChunkAt(BlockPos.containing(sound))) {
                nextPath = now + 12;
                getNavigation().moveTo(sound.x, sound.y, sound.z, 1.12);
            }
        }
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 3, state -> state.setAndContinue(
                state.isMoving() ? WALK : entityData.get(ALERT) ? LISTEN : IDLE))
                .triggerableAnim("bite", RawAnimation.begin().thenPlay("animation.lightless.bite")));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 0.78F; }
    @Override protected float getSoundVolume() { return 0.78F; }
}
