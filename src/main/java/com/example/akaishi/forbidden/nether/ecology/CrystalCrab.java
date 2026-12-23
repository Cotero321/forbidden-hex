package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberMineralContent;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class CrystalCrab extends PathfinderMob implements GeoEntity {
    private static final ResourceLocation ABYSS = new ResourceLocation("forbidden_hex", "ember/abyss");
    private static final ResourceLocation CRYSTALS = new ResourceLocation("forbidden_hex", "ember/crystals");
    private static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(CrystalCrab.class, EntityDataSerializers.INT);
    private static final int PHASE = 6000;
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.crystal_crab.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.crystal_crab.walk");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int growth;

    public CrystalCrab(EntityType<? extends CrystalCrab> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 16).add(Attributes.ARMOR, 6)
                .add(Attributes.MOVEMENT_SPEED, .19);
    }

    public static void placements(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.CRYSTAL_CRAB.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (type, world, reason, pos, random) -> {
                    if (!(world instanceof ServerLevel level) || !habitat(level, pos, true)) return false;
                    AABB box = type.getDimensions().makeBoundingBox(pos.getX()+.5, pos.getY(), pos.getZ()+.5);
                    return level.hasChunksAt(pos.offset(-1,0,-1), pos.offset(1,1,1))
                            && level.getWorldBorder().isWithinBounds(box) && !level.containsAnyLiquid(box)
                            && level.noCollision(box) && level.getEntitiesOfClass(CrystalCrab.class,
                            box.inflate(24, 10, 24), CrystalCrab::isAlive).size() < 3;
                }, SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    private static boolean habitat(ServerLevel level, BlockPos pos, boolean spawning) {
        if (level.dimension() != EmberGate.EMBER || !level.hasChunkAt(pos)) return false;
        var biome = level.getBiome(pos);
        return (biome.is(ABYSS) || spawning && biome.is(CRYSTALS))
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.35));
        goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, .8));
        goalSelector.addGoal(3, new RandomLookAroundGoal(this));
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(STAGE, 0);
    }

    public int stage() { return entityData.get(STAGE); }

    private void setGrowth(int ticks) {
        growth = Mth.clamp(ticks, 0, PHASE * 2);
        entityData.set(STAGE, growth / PHASE);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (growth < PHASE * 2 && tickCount % 20 == 0 && onGround() && !isInWater() && !isInLava()
                && level() instanceof ServerLevel server && habitat(server, blockPosition(), false)) setGrowth(growth + 20);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        var tool = player.getItemInHand(hand);
        if (!isAlive() || stage() != 2 || !tool.canPerformAction(ToolActions.SHEARS_HARVEST))
            return super.mobInteract(player, hand);
        if (!level().isClientSide) {
            setGrowth(0);
            triggerAnim("body", "shed");
            spawnAtLocation(EmberMineralContent.CRYSTAL_CLUSTER.get());
            if (!player.getAbilities().instabuild) tool.hurtAndBreak(1, player, user -> user.broadcastBreakEvent(hand));
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("CrystalGrowth", growth);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setGrowth(tag.getInt("CrystalGrowth"));
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<CrystalCrab>(this, "body", 2,
                state -> state.setAndContinue(state.isMoving() ? WALK : IDLE))
                .triggerableAnim("shed", RawAnimation.begin().thenPlay("animation.crystal_crab.shed")));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_CARAPACE_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 1.16F; }
    @Override protected float getSoundVolume() { return 0.58F; }
}
