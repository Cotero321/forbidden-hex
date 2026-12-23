package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class ScorchLizard extends UpperWildAnimal implements GeoEntity {
    private static final EntityDataAccessor<Boolean> CLIMBING =
            SynchedEntityData.defineId(ScorchLizard.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> BASKING =
            SynchedEntityData.defineId(ScorchLizard.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.scorch_lizard.walk");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.scorch_lizard.idle");
    private static final RawAnimation CLIMB = RawAnimation.begin().thenLoop("animation.scorch_lizard.climb");
    private static final RawAnimation BASK = RawAnimation.begin().thenLoop("animation.scorch_lizard.bask");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private BlockPos ledge;
    private Direction wall;
    private int climbTicks, restTicks, retry, baskCooldown;

    public ScorchLizard(EntityType<? extends ScorchLizard> type, Level level) {
        super(type, level, CropKind.PEPPER);
        setMaxUpStep(.65F);
    }

    public static AttributeSupplier attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH,18).add(Attributes.ARMOR,3)
                .add(Attributes.MOVEMENT_SPEED,.24).add(Attributes.FOLLOW_RANGE,12).build();
    }

    public static boolean spawn(EntityType<ScorchLizard> type, ServerLevelAccessor world,
                                MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (!(world instanceof ServerLevel level) || level.dimension()!=EmberGate.EMBER
                || !level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty()) return false;
        var floor = level.getBlockState(pos.below());
        if (!rock(level, pos.below()) && !(reason == MobSpawnType.NATURAL
                && (floor.is(Blocks.CALCITE) || floor.is(NetherTerrainBlocks.CINDER_SAND.get())))) return false;
        return level.getEntitiesOfClass(ScorchLizard.class,new AABB(pos).inflate(18,8,18)).size()<3
                && !NetherEcologySites.isNearBuiltArea(level,pos);
    }

    private static boolean rock(ServerLevel level, BlockPos p) {
        if (!level.hasChunkAt(p)) return false;
        var s = level.getBlockState(p);
        return s.is(Blocks.BASALT) || s.is(Blocks.BLACKSTONE) || s.is(EmberMasonry.CRUST.get())
                || s.is(EmberMasonry.SINTER.get()) || s.is(EmberMasonry.BRECCIA.get()) || s.is(EmberMasonry.TUFF.get());
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0,new FloatGoal(this));
        goalSelector.addGoal(4,new RandomStrollGoal(this,.85,36) {
            @Override public boolean canUse() { return ledge==null && restTicks==0 && super.canUse(); }
            @Override public boolean canContinueToUse() { return ledge==null && restTicks==0 && super.canContinueToUse(); }
        });
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(CLIMBING,false);
        entityData.define(BASKING,false);
    }

    public boolean climbing() { return entityData.get(CLIMBING); }

    private void rest(int ticks) {
        restTicks = ticks;
        entityData.set(BASKING, ticks > 0);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) return;
        if (baskCooldown>0) baskCooldown--;
        if (occupiedWithBreeding() || level.containsAnyLiquid(getBoundingBox()) || hurtTime>0) {
            rest(0);
            if (ledge!=null) release();
            return;
        }
        if (ledge!=null) {
            ascend(level);
            return;
        }
        if (restTicks>0) {
            if (!onGround() || --restTicks == 0 || (restTicks % 40 == 0 && !warm(level, blockPosition()))) {
                rest(0);
                baskCooldown=180;
            }
            return;
        }
        if (retry>0) retry--;
        if (!onGround() || (tickCount+getId())%10!=0) return;
        var feet = blockPosition();
        if (baskCooldown==0 && warm(level,feet)) {
            getNavigation().stop();
            rest(100+random.nextInt(101));
            return;
        }
        if (retry==0) for (Direction dir : Direction.Plane.HORIZONTAL) {
            var edge=feet.relative(dir);
            int height=0;
            while (height<7 && rock(level,edge.above(height))) height++;
            if (height<2 || height>6 || !clear(level,edge.above(height))) continue;
            if (!warm(level,edge.above(height)) && random.nextInt(3)!=0) continue;
            ledge=edge.above(height);
            wall=dir;
            climbTicks=0;
            getNavigation().stop();
            break;
        }
        if (ledge==null && baskCooldown==0 && (tickCount+getId())%40==0) {
            for (int i=0;i<10;i++) {
                var p=feet.offset(random.nextInt(13)-6,0,random.nextInt(13)-6);
                if (rock(level,p.below()) && clear(level,p) && warm(level,p)
                        && getNavigation().moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,1)) break;
            }
        }
    }

    private boolean clear(ServerLevel level, BlockPos p) {
        if (!level.hasChunkAt(p) || level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p)) return false;
        var box = getDimensions(getPose()).makeBoundingBox(Vec3.atBottomCenterOf(p));
        return !level.containsAnyLiquid(box) && level.noCollision(this,box);
    }

    private static boolean warm(ServerLevel level, BlockPos feet) {
        for (var dir : Direction.Plane.HORIZONTAL) for (int step=1;step<=3;step++) {
            var p=feet.relative(dir,step).below();
            if (!level.hasChunkAt(p)) break;
            if (level.getFluidState(p).is(FluidTags.LAVA) || level.getBlockState(p).is(Blocks.MAGMA_BLOCK)) return true;
        }
        return false;
    }

    private void ascend(ServerLevel level) {
        if (++climbTicks>75 || !rock(level,ledge.below()) || !clear(level,ledge)) {
            release();
            return;
        }
        var approach = Vec3.atBottomCenterOf(ledge.relative(wall.getOpposite()));
        var target = Vec3.atBottomCenterOf(ledge);
        var offset = approach.subtract(position()).multiply(1,0,1);
        boolean over = getY()>=ledge.getY();
        if (over && target.subtract(position()).horizontalDistanceSqr()<.04) {
            release();
            return;
        }
        if (!over && (!rock(level,blockPosition().relative(wall)) || offset.lengthSqr()>.7)) {
            release();
            return;
        }
        getNavigation().stop();
        setYRot(wall.toYRot());
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        entityData.set(CLIMBING,!over);
        fallDistance=0;
        Vec3 motion = over ? target.subtract(position()).multiply(.32,0,.32)
                : offset.scale(.32).add(0,.15,0);
        setDeltaMovement(motion);
    }

    private void release() {
        ledge=null;
        entityData.set(CLIMBING,false);
        retry=80;
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this,"movement",2,
                state -> state.setAndContinue(climbing() ? CLIMB : entityData.get(BASKING) ? BASK
                        : state.isMoving() ? WALK : IDLE)));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 0.88F; }
    @Override protected float getSoundVolume() { return 0.62F; }
}
