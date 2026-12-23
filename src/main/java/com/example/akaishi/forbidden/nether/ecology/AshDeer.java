package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberConstruction;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Comparator;
import java.util.EnumSet;

public final class AshDeer extends UpperWildAnimal implements GeoEntity {
    private static final ResourceLocation WASTES = new ResourceLocation("forbidden_hex", "ember/wastes");
    private static final ResourceLocation GROVE = new ResourceLocation("forbidden_hex", "ember/grove");
    private static final EntityDataAccessor<Boolean> GRAZING = SynchedEntityData.defineId(AshDeer.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.ash_deer.walk");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.ash_deer.idle");
    private static final RawAnimation GRAZE = RawAnimation.begin().thenLoop("animation.ash_deer.graze");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public AshDeer(EntityType<? extends AshDeer> type, Level level) {
        super(type, level, CropKind.WHEAT);
        setMaxUpStep(1);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 22).add(Attributes.MOVEMENT_SPEED, .27)
                .add(Attributes.FOLLOW_RANGE, 24);
    }

    public static void placements(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.ASH_DEER.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (type, world, reason, pos, random) ->
                        world.getLevel().dimension() == EmberGate.EMBER
                                && (world.getBiome(pos).is(WASTES) || world.getBiome(pos).is(GROVE))
                                && WitheredPigSpawns.isSafeSurface(type, world, pos),
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(GRAZING, false);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(0, new PanicGoal(this, 1.55));
        goalSelector.addGoal(2, new FollowParentGoal(this, 1.15));
        goalSelector.addGoal(3, new Herd());
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
    }

    private final class Herd extends Goal {
        private AshDeer leader;
        private BlockPos pasture;
        private int nextSearch, deadline, nextPath, chewing, nextGraze;

        Herd() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            if (tickCount < nextSearch || occupiedWithBreeding() || isLeashed() || isPassenger()
                    || !(level() instanceof ServerLevel server)
                    || server.dimension() != EmberGate.EMBER) return false;
            nextSearch = tickCount + 40 + random.nextInt(41);
            // Stable ordering prevents pairs from choosing each other as leaders.
            leader = server.getEntitiesOfClass(AshDeer.class, getBoundingBox().inflate(22, 6, 22),
                    d -> d.isAlive() && !d.isBaby() && !d.isLeashed() && !d.isPassenger())
                    .stream().min(Comparator.comparing(AshDeer::getUUID)).orElse(AshDeer.this);
            if (leader != AshDeer.this && distanceToSqr(leader) > 36) return true;
            boolean leads = leader == AshDeer.this;
            leader = null;
            var origin = blockPosition();
            for (int i = tickCount < nextGraze ? 25 : 0; i < (leads ? 37 : 25); i++) {
                var column = i < 25 ? origin.offset(i%5-2, 0, i/5-2)
                        : origin.offset(random.nextInt(31)-15, 0, random.nextInt(31)-15);
                if (!server.hasChunkAt(column)) continue;
                var p = server.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
                if (i < 25 && !grass(p)) continue;
                if (Math.abs(p.getY()-origin.getY()) > 4 || !isWithinRestriction(p)
                        || !WitheredPigSpawns.isSafeSurface(getType(), server, p)
                        || EmberConstruction.nearby(server, p)) continue;
                if (tickCount >= nextGraze && grass(p)) {
                    pasture = p;
                    break;
                }
                if (i >= 25 && p.distSqr(origin) >= 81 && (server.getBiome(p).is(WASTES)
                        || server.getBiome(p).is(GROVE))) pasture = p;
            }
            return pasture != null;
        }

        private boolean grass(BlockPos pos) {
            return level().hasChunkAt(pos) && level().getBlockState(pos).is(NetherVegetation.ASH_GRASS.get());
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void start() {
            deadline = tickCount + 220;
            nextPath = tickCount;
        }

        @Override public boolean canContinueToUse() {
            if (tickCount >= deadline || occupiedWithBreeding() || isLeashed() || isPassenger()) return false;
            if (leader != null) return leader.isAlive() && !leader.isLeashed() && !leader.isPassenger()
                    && leader.level() == level() && distanceToSqr(leader) > 12;
            return pasture != null && level().hasChunkAt(pasture);
        }

        @Override public void tick() {
            if (leader != null) {
                if (tickCount >= nextPath) {
                    nextPath = tickCount + 20;
                    if (!getNavigation().moveTo(leader, 1.1)) deadline = tickCount;
                }
                return;
            }
            Vec3 at = Vec3.atBottomCenterOf(pasture);
            if (chewing > 0) {
                if (distanceToSqr(at) > 3 || !onGround()) { deadline = tickCount; return; }
                if (++chewing == 28) nextGraze = tickCount + 200;
                if (chewing == 28 && grass(pasture) && level() instanceof ServerLevel server
                        && !EmberConstruction.nearby(server, pasture)
                        && ForgeEventFactory.getMobGriefingEvent(server, AshDeer.this)
                        && server.destroyBlock(pasture, false, AshDeer.this)) {
                    BlockPos soil = pasture.below();
                    if (server.getBlockState(soil).getBlock() instanceof NetherTerrainBlocks.Pasture ground)
                        server.scheduleTick(soil, ground, 6000 + random.nextInt(6001));
                    heal(2);
                    ate();
                }
                if (chewing >= 48) deadline = tickCount;
                return;
            }
            if (distanceToSqr(at) <= 2.25 && onGround()) {
                getNavigation().stop();
                if (tickCount < nextGraze || !grass(pasture)) { deadline = tickCount; return; }
                chewing = 1;
                deadline = tickCount + 48;
                entityData.set(GRAZING, true);
            } else if (tickCount >= nextPath) {
                nextPath = tickCount + 30;
                if (!getNavigation().moveTo(at.x, at.y, at.z, .9)) deadline = tickCount;
            }
        }

        @Override public void stop() {
            getNavigation().stop();
            entityData.set(GRAZING, false);
            chewing = 0;
            pasture = null;
            leader = null;
        }
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<AshDeer>(this, "body", 3, state ->
                state.setAndContinue(entityData.get(GRAZING) ? GRAZE : state.isMoving() ? WALK : IDLE)));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HERBIVORE_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 0.84F; }
    @Override protected float getSoundVolume() { return 0.62F; }
}
