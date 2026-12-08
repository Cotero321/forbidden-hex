package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.forge.CodexExperienceNotes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;

/** Living livestock; Animal retains vanilla age, love and breeding persistence. */
public final class WitheredCowEntity extends DefensiveLivestockEntity implements GeoEntity {
    private static final EntityDataAccessor<Boolean> PANICKING = SynchedEntityData.defineId(
            WitheredCowEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ATTACKING = SynchedEntityData.defineId(
            WitheredCowEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.withered_cow.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.withered_cow.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.withered_cow.run");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.withered_cow.attack");
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private boolean playerFed;
    private boolean combatAnimationResetPending;

    public WitheredCowEntity(EntityType<? extends WitheredCowEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        // Vanilla Cow has 10 HP; living withered cattle use the user's threefold baseline.
        return Cow.createAttributes().add(Attributes.MAX_HEALTH, 30.0)
                .add(Attributes.ATTACK_DAMAGE, 2.0).add(Attributes.FOLLOW_RANGE, DEFENSE_DISTANCE);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PANICKING, false);
        entityData.define(ATTACKING, false);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (ATTACKING.equals(accessor) && !entityData.get(ATTACKING)) {
            // Remember the idle edge even if offscreen/low-FPS rendering skips the entire idle gap.
            // Do not touch the animation cache here: entity-data callbacks can occur during construction.
            combatAnimationResetPending = true;
        }
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.25) {
            @Override
            protected boolean shouldPanic() {
                return shouldPanicInsteadOfDefending() && (hasRecentNonPlayerDamage() || super.shouldPanic());
            }

            @Override
            public boolean canContinueToUse() {
                return shouldPanicInsteadOfDefending() && super.canContinueToUse();
            }

            @Override
            public void start() {
                super.start();
                setPanicking(true);
            }

            @Override
            public void stop() {
                super.stop();
                setPanicking(false);
            }
        });
        registerDefenseGoal(2, 1.2);
        goalSelector.addGoal(3, new BreedGoal(this, 1.0));
        goalSelector.addGoal(4, new TemptGoal(this, 1.2, Ingredient.of(UpperFarmContent.VELVET_BEAN.get()), false));
        goalSelector.addGoal(5, new FollowParentGoal(this, 1.1));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 1.0));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 6.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    private void setPanicking(boolean panicking) {
        if (!level().isClientSide && isPanicking() != panicking) {
            entityData.set(PANICKING, panicking);
        }
    }

    public boolean isPanicking() {
        return entityData.get(PANICKING);
    }

    /** Server-synchronized pose flag, also available to client model head tracking. */
    public boolean isShowingDefenseAttack() {
        return entityData.get(ATTACKING);
    }

    @Override
    protected void onDefenseAttackPose(boolean active) {
        if (!level().isClientSide && entityData.get(ATTACKING) != active) entityData.set(ATTACKING, active);
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return stack.is(UpperFarmContent.VELVET_BEAN.get());
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.BUCKET) && !isBaby()) {
            player.playSound(SoundEvents.COW_MILK, 1.0F, 1.0F);
            player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, Items.MILK_BUCKET.getDefaultInstance()));
            CodexExperienceNotes.cowMilked(player);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        boolean food = isFood(held);
        int ageBefore = getAge();
        int loveBefore = getInLoveTime();
        InteractionResult result = super.mobInteract(player, hand);
        // Animal can consumeAction for food during cooldown without actually feeding.
        if (!level().isClientSide && food && result.consumesAction()
                && (getAge() != ageBefore || getInLoveTime() != loveBefore)) {
            playerFed = true;
            CodexExperienceNotes.cowFed(player);
        }
        return result;
    }

    public boolean wasPlayerFed() {
        return playerFed;
    }

    /** Recognition only, not ownership, taming or village assignment. */
    public boolean isManagedLivestock() {
        return playerFed || hasCustomName() || isLeashed();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("ForbiddenHexPlayerFed", playerFed);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        playerFed = tag.getBoolean("ForbiddenHexPlayerFed");
    }

    @Override
    public float getWalkTargetValue(BlockPos pos, LevelReader level) {
        return level.getBlockState(pos.below()).is(WitheredCowSpawns.GROUND)
                ? 10.0F : super.getWalkTargetValue(pos, level);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.COW_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.COW_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.COW_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 0.4F;
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) {
        return isBaby() ? dimensions.height * 0.95F : 1.3F;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.COW_STEP, 0.15F, 1.0F);
    }

    @Nullable
    @Override
    public WitheredCowEntity getBreedOffspring(ServerLevel level, AgeableMob partner) {
        WitheredCowEntity child = AkaishiForbiddenEntities.WITHERED_COW.get().create(level);
        if (child != null && partner instanceof WitheredCowEntity other) {
            child.playerFed = playerFed || other.playerFed;
        }
        return child;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 2, state -> state.setAndContinue(
                state.isMoving() ? isPanicking() ? RUN : WALK : IDLE)));
        // Head-only overlay follows the locomotion controller; stop state is server-synchronized on cancellation.
        controllers.add(new AnimationController<>(this, "combat", 0, state -> {
            if (combatAnimationResetPending) {
                state.getController().forceAnimationReset();
                combatAnimationResetPending = false;
            }
            if (entityData.get(ATTACKING)) return state.setAndContinue(ATTACK);
            // GeckoLib 4.4.9 STOP alone retains currentRawAnimation; replay the next identical strike.
            state.getController().forceAnimationReset();
            return PlayState.STOP;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animationCache;
    }
}
