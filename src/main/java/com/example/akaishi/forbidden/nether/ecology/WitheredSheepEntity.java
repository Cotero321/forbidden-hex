package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import com.example.akaishi.forbidden.forge.CodexExperienceNotes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraftforge.common.IForgeShearable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

public final class WitheredSheepEntity extends DefensiveLivestockEntity implements GeoEntity, IForgeShearable {
    private static final EntityDataAccessor<Boolean> SHORN = flag();
    private static final EntityDataAccessor<Boolean> ATTACKING = flag();
    private static final EntityDataAccessor<Boolean> GRAZING = flag();
    private static final EntityDataAccessor<Boolean> PANICKING = flag();
    private static final int GRAZE_TICKS = 48; // The authored grazing clip lasts 2.4 seconds.
    private static final int FIRST_FORAGE_DELAY = 100;
    private static final RawAnimation IDLE = animation("idle", true);
    private static final RawAnimation WALK = animation("walk", true);
    private static final RawAnimation RUN = animation("run", true);
    private static final RawAnimation ATTACK = animation("attack", false);
    private static final RawAnimation GRAZE = animation("graze", false);
    public static final String CONTROLLER = "body";

    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private boolean resetAnimation;
    private int forageDelay;

    public WitheredSheepEntity(EntityType<? extends WitheredSheepEntity> type, Level level) {
        super(type, level);
    }

    private static EntityDataAccessor<Boolean> flag() {
        return SynchedEntityData.defineId(WitheredSheepEntity.class, EntityDataSerializers.BOOLEAN);
    }

    private static RawAnimation animation(String clip, boolean loop) {
        String name = "animation.withered_sheep." + clip;
        return loop ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlay(name);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 24.0).add(Attributes.MOVEMENT_SPEED, 0.23)
                .add(Attributes.ATTACK_DAMAGE, 2.0).add(Attributes.FOLLOW_RANGE, DEFENSE_DISTANCE);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(SHORN, false);
        entityData.define(ATTACKING, false);
        entityData.define(GRAZING, false);
        entityData.define(PANICKING, false);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (level().isClientSide && (ATTACKING.equals(accessor) || GRAZING.equals(accessor))) {
            resetAnimation = true;
        }
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.25) {
            @Override protected boolean shouldPanic() {
                return shouldPanicInsteadOfDefending() && (hasRecentNonPlayerDamage() || super.shouldPanic());
            }
            @Override public boolean canContinueToUse() {
                return shouldPanicInsteadOfDefending() && super.canContinueToUse();
            }
            @Override public void start() {
                super.start();
                entityData.set(PANICKING, true);
            }
            @Override public void stop() {
                super.stop();
                entityData.set(PANICKING, false);
            }
        });
        registerDefenseGoal(2, 1.2);
        goalSelector.addGoal(3, new BreedGoal(this, 1.0));
        goalSelector.addGoal(4, new TemptGoal(this, 1.1, Ingredient.of(UpperFarmContent.ASH_WHEAT.get()), false));
        goalSelector.addGoal(5, new FollowParentGoal(this, 1.1));
        goalSelector.addGoal(6, new ForageGoal());
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.85));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 6.0F));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    public boolean isShorn() {
        return entityData.get(SHORN);
    }

    @Override
    public boolean isShearable(ItemStack item, Level level, BlockPos pos) {
        return isAlive() && !isBaby() && !isShorn();
    }

    @Override
    public List<ItemStack> onSheared(@Nullable Player player, ItemStack item, Level level, BlockPos pos, int fortune) {
        if (level.isClientSide || !isShearable(item, level, pos)) return List.of();
        entityData.set(SHORN, true);
        forageDelay = FIRST_FORAGE_DELAY;
        playSound(SoundEvents.SHEEP_SHEAR, 1.0F, 1.0F);
        gameEvent(GameEvent.SHEAR, player);
        int count = 1 + random.nextInt(3);
        ItemStack wool = new ItemStack(UpperFarmContent.EMBER_WOOL.get());
        CodexExperienceNotes.sheepSheared(player);
        // Forge's shears spawn each returned stack and spend durability once.
        return switch (count) {
            case 1 -> List.of(wool);
            case 2 -> List.of(wool, wool.copy());
            default -> List.of(wool, wool.copy(), wool.copy());
        };
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Sheared", isShorn());
        if (isShorn()) tag.putInt("ForbiddenHexForageDelay", forageDelay);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(SHORN, tag.getBoolean("Sheared"));
        forageDelay = isShorn() ? Math.max(0, Math.min(FIRST_FORAGE_DELAY, tag.getInt("ForbiddenHexForageDelay"))) : 0;
    }

    // Forge also asks the instantiated animal if it accepts this position after placement passes.
    @Override
    public float getWalkTargetValue(BlockPos pos, LevelReader level) {
        return level.getBlockState(pos.below()).is(WitheredPigSpawns.GROUND)
                ? 10.0F : super.getWalkTargetValue(pos, level);
    }

    @Override public boolean isFood(ItemStack item) { return item.is(UpperFarmContent.ASH_WHEAT.get()); }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        boolean food = isFood(player.getItemInHand(hand));
        int ageBefore = getAge(), loveBefore = getInLoveTime();
        InteractionResult result = super.mobInteract(player, hand);
        if (!level().isClientSide && food && result.consumesAction()
                && (getAge() != ageBefore || getInLoveTime() != loveBefore)) CodexExperienceNotes.sheepFed(player);
        return result;
    }
    @Override public WitheredSheepEntity getBreedOffspring(ServerLevel level, AgeableMob other) {
        return AkaishiForbiddenEntities.WITHERED_SHEEP.get().create(level);
    }
    @Override protected SoundEvent getAmbientSound() { return SoundEvents.SHEEP_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.SHEEP_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.SHEEP_DEATH; }
    @Override protected void onDefenseAttackPose(boolean active) { entityData.set(ATTACKING, active); }

    @Override
    public void aiStep() {
        if (!level().isClientSide && forageDelay > 0) forageDelay--;
        super.aiStep();
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, CONTROLLER, 0, state -> {
            if (resetAnimation) {
                state.getController().forceAnimationReset();
                resetAnimation = false;
            }
            if (entityData.get(ATTACKING)) return state.setAndContinue(ATTACK);
            if (entityData.get(GRAZING)) return state.setAndContinue(GRAZE);
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(entityData.get(PANICKING) || isSprinting() ? RUN : WALK);
        }).triggerableAnim("attack", ATTACK).triggerableAnim("graze", GRAZE));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }

    private final class ForageGoal extends Goal {
        private BlockPos foragePos;
        private int remaining;

        private ForageGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        private boolean canGraze() {
            return isShorn() && onGround() && !hasActiveDefense() && !entityData.get(PANICKING)
                    && !isOnFire() && !isInWaterOrBubble() && !isFreezing();
        }

        private boolean hasForage(BlockPos pos) {
            return level().getBlockState(pos.below()).is(NetherTerrainBlocks.ASHEN_TURF.get());
        }

        @Override
        public boolean canUse() {
            if (forageDelay > 0 || !canGraze()) return false;
            forageDelay = 40 + random.nextInt(40);
            return hasForage(blockPosition());
        }

        @Override
        public void start() {
            foragePos = blockPosition();
            remaining = GRAZE_TICKS;
            getNavigation().stop();
            entityData.set(GRAZING, true);
        }

        @Override
        public boolean canContinueToUse() {
            return remaining > 0 && canGraze() && blockPosition().equals(foragePos) && hasForage(foragePos);
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            if (canContinueToUse() && --remaining == 0) {
                entityData.set(SHORN, false);
                entityData.set(GRAZING, false);
            }
        }

        @Override
        public void stop() {
            remaining = 0;
            entityData.set(GRAZING, false);
        }
    }
}
