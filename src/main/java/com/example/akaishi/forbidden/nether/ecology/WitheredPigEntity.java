package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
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
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Living livestock; Animal retains vanilla age, love and breeding persistence. */
public final class WitheredPigEntity extends DefensiveLivestockEntity implements GeoEntity {
    // Minecraft 1.20.1 has no minecraft:pig_food tag; these are Pig.FOOD_ITEMS.
    private static final Ingredient FOOD = Ingredient.of(Items.CARROT, Items.POTATO, Items.BEETROOT);
    private static final EntityDataAccessor<Boolean> PANICKING = SynchedEntityData.defineId(
            WitheredPigEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ATTACKING = SynchedEntityData.defineId(
            WitheredPigEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.withered_pig.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.withered_pig.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.withered_pig.run");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.withered_pig.attack");
    private static final String HEALTH_VERSION = "ForbiddenHexLivestockHealthVersion";
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final Map<UUID, LightningBolt> activeStrikeAttempts = new HashMap<>();
    private boolean playerFed;
    private boolean combatAnimationResetPending;

    public WitheredPigEntity(EntityType<? extends WitheredPigEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void thunderHit(ServerLevel level, LightningBolt bolt) {
        if (!WitheredHoglinLightning.isReal(bolt) || !isAlive()) return;
        activeStrikeAttempts.values().removeIf(LightningBolt::isRemoved);
        if (!isInvulnerableTo(damageSources().lightningBolt())
                && level.getDifficulty() != Difficulty.PEACEFUL
                && activeStrikeAttempts.putIfAbsent(bolt.getUUID(), bolt) == null
                && WitheredPigLightning.roll(random)
                && WitheredPigLightning.convert(this, level, bolt)) return;
        super.thunderHit(level, bolt);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!activeStrikeAttempts.isEmpty()) activeStrikeAttempts.values().removeIf(LightningBolt::isRemoved);
    }

    float equipmentDropChance(EquipmentSlot slot) {
        return getEquipmentDropChance(slot);
    }

    public static AttributeSupplier.Builder createAttributes() {
        // Vanilla Pig is 10 HP. The user's threefold rule applies to that baseline, not v01's 12.
        return Pig.createAttributes().add(Attributes.MAX_HEALTH, 30.0)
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
        goalSelector.addGoal(4, new TemptGoal(this, 1.2, FOOD, false));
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
        return FOOD.test(stack);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        boolean food = isFood(player.getItemInHand(hand));
        int ageBefore = getAge();
        int loveBefore = getInLoveTime();
        InteractionResult result = super.mobInteract(player, hand);
        // Animal can consumeAction for food during cooldown without actually feeding.
        if (!level().isClientSide && food && result.consumesAction()
                && (getAge() != ageBefore || getInLoveTime() != loveBefore)) playerFed = true;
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
        tag.putInt(HEALTH_VERSION, 1);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(migrateLegacyHealth(tag));
        playerFed = tag.getBoolean("ForbiddenHexPlayerFed");
    }

    /** Upgrade the old default, including vanilla's omitted default attribute; preserve explicit custom bases. */
    private static CompoundTag migrateLegacyHealth(CompoundTag source) {
        if (source.getInt(HEALTH_VERSION) >= 1) return source;
        ListTag attributes = source.getList("Attributes", Tag.TAG_COMPOUND);
        for (int index = 0; index < attributes.size(); index++) {
            CompoundTag oldHealth = attributes.getCompound(index);
            if (!oldHealth.getString("Name").equals("minecraft:generic.max_health")) continue;
            // An explicit nondefault/invalid max is never reinterpreted as an omitted old default.
            if (!oldHealth.contains("Base", Tag.TAG_ANY_NUMERIC)
                    || !Double.isFinite(oldHealth.getDouble("Base"))
                    || Math.abs(oldHealth.getDouble("Base") - 12.0) > 0.000001) return source;
            CompoundTag result = source.copy();
            CompoundTag newHealth = result.getList("Attributes", Tag.TAG_COMPOUND).getCompound(index);
            // Evaluate saved modifiers with Minecraft's own attribute math before Health is clamped by load.
            AttributeMap probe = new AttributeMap(Mob.createMobAttributes().build());
            ListTag oldOnly = new ListTag();
            oldOnly.add(oldHealth.copy());
            probe.load(oldOnly);
            double oldMax = probe.getValue(Attributes.MAX_HEALTH);
            newHealth.putDouble("Base", 30.0);
            ListTag newOnly = new ListTag();
            newOnly.add(newHealth.copy());
            probe.load(newOnly);
            double newMax = probe.getValue(Attributes.MAX_HEALTH);
            if (source.contains("Health", Tag.TAG_ANY_NUMERIC) && Double.isFinite(oldMax) && oldMax > 0
                    && Double.isFinite(newMax) && newMax > 0 && Float.isFinite(source.getFloat("Health"))) {
                double ratio = Math.max(0.0, Math.min(1.0, source.getFloat("Health") / oldMax));
                result.putFloat("Health", (float) (ratio * newMax));
            }
            return result;
        }
        // Unmodified default attributes are absent from vanilla's saved Attributes list.
        // Old v03 pigs therefore saved Health against 12 without any explicit max_health entry.
        if (source.contains("Health", Tag.TAG_ANY_NUMERIC) && Float.isFinite(source.getFloat("Health"))) {
            CompoundTag result = source.copy();
            double ratio = Math.max(0.0, Math.min(1.0, source.getFloat("Health") / 12.0));
            result.putFloat("Health", (float) (ratio * 30.0));
            return result;
        }
        return source;
    }

    @Override
    public float getWalkTargetValue(BlockPos pos, LevelReader level) {
        return level.getBlockState(pos.below()).is(WitheredPigSpawns.GROUND)
                ? 10.0F : super.getWalkTargetValue(pos, level);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.PIG_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PIG_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PIG_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.PIG_STEP, 0.15F, 1.0F);
    }

    @Nullable
    @Override
    public WitheredPigEntity getBreedOffspring(ServerLevel level, AgeableMob partner) {
        WitheredPigEntity child = AkaishiForbiddenEntities.WITHERED_PIG.get().create(level);
        if (child != null && partner instanceof WitheredPigEntity other) {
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
