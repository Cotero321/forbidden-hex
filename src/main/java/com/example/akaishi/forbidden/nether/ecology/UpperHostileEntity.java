package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementClock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.UUID;

/** Living inhabitants of the upper night. Sunlight changes their strength via the local clock. */
public class UpperHostileEntity extends Monster {
    private static final AttributeModifier DAY_DAMAGE = new AttributeModifier(
            UUID.fromString("84d12d4b-bff1-466d-a68c-2aa94e682dbf"), "Upper daylight damage", -0.35,
            AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final AttributeModifier DAY_SIGHT = new AttributeModifier(
            UUID.fromString("85f64ddb-6bca-47be-8761-2521b3d52c77"), "Upper daylight sight", -0.40,
            AttributeModifier.Operation.MULTIPLY_TOTAL);

    public UpperHostileEntity(EntityType<? extends UpperHostileEntity> type, Level level) {
        super(type, level);
        xpReward = 5;
    }

    public static AttributeSupplier.Builder attributes(double health, double speed, double damage, double range) {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, health)
                .add(Attributes.MOVEMENT_SPEED, speed).add(Attributes.ATTACK_DAMAGE, damage)
                .add(Attributes.FOLLOW_RANGE, range);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        registerAttackGoals();
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.85));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    protected void registerAttackGoals() {
        if (getType() == AkaishiForbiddenEntities.WARPED_FIEND.get()) {
            goalSelector.addGoal(2, new LeapAtTargetGoal(this, 0.38F));
        }
        goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.0, false));
    }

    @Override public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && !level().isClientSide) {
            SoundEvent sound = getType() == AkaishiForbiddenEntities.OBSIDIAN_COLOSSUS.get()
                    ? SoundEvents.IRON_GOLEM_ATTACK : getType() == AkaishiForbiddenEntities.WARPED_FIEND.get()
                    ? SoundEvents.RAVAGER_ATTACK : this instanceof IncinerationThrallEntity
                    ? SoundEvents.FIRECHARGE_USE : SoundEvents.PLAYER_ATTACK_WEAK;
            com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                    com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.mobAttack(
                            sound, net.minecraft.sounds.SoundSource.HOSTILE, position(), 0.8F, 1.0F));
        }
        return hit;
    }

    @Override public void tick() {
        if (level() instanceof ServerLevel level && (tickCount <= 1 || tickCount % 10 == 0)) {
            boolean weak = NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), getBlockY())
                    && !UpperSettlementClock.isNight(level);
            applyDaylight(getAttribute(Attributes.ATTACK_DAMAGE), DAY_DAMAGE, weak);
            applyDaylight(getAttribute(Attributes.FOLLOW_RANGE), DAY_SIGHT, weak);
            if (weak && getTarget() != null) {
                double range = getAttributeValue(Attributes.FOLLOW_RANGE);
                if (distanceToSqr(getTarget()) > range * range) {
                    setTarget(null);
                    getNavigation().stop();
                }
            }
        }
        super.tick();
    }

    @Override public boolean canAttack(LivingEntity target) {
        if (!super.canAttack(target)) return false;
        var sight = getAttribute(Attributes.FOLLOW_RANGE);
        return !sight.hasModifier(DAY_SIGHT) || distanceToSqr(target) <= sight.getValue() * sight.getValue();
    }

    private static void applyDaylight(AttributeInstance attribute, AttributeModifier modifier, boolean enabled) {
        if (enabled == attribute.hasModifier(modifier)) return;
        if (enabled) attribute.addTransientModifier(modifier);
        else attribute.removeModifier(modifier);
    }

    @Override public MobType getMobType() {
        return getType() == AkaishiForbiddenEntities.REMNANT_WALKER.get() || this instanceof Archer
                ? MobType.UNDEAD : super.getMobType();
    }

    @Override protected SoundEvent getHurtSound(DamageSource source) {
        if (getType() == AkaishiForbiddenEntities.REMNANT_WALKER.get()) return SoundEvents.ZOMBIE_HURT;
        if (this instanceof Archer) return SoundEvents.SKELETON_HURT;
        if (this instanceof IncinerationThrallEntity) return SoundEvents.BLAZE_HURT;
        if (getType() == AkaishiForbiddenEntities.OBSIDIAN_COLOSSUS.get()) return SoundEvents.IRON_GOLEM_HURT;
        return SoundEvents.STRIDER_HURT;
    }

    @Override protected SoundEvent getDeathSound() {
        if (getType() == AkaishiForbiddenEntities.REMNANT_WALKER.get()) return SoundEvents.ZOMBIE_DEATH;
        if (this instanceof Archer) return SoundEvents.SKELETON_DEATH;
        if (this instanceof IncinerationThrallEntity) return SoundEvents.BLAZE_DEATH;
        if (getType() == AkaishiForbiddenEntities.OBSIDIAN_COLOSSUS.get()) return SoundEvents.IRON_GOLEM_DEATH;
        return SoundEvents.STRIDER_DEATH;
    }

    public static final class Archer extends UpperHostileEntity implements RangedAttackMob {
        public Archer(EntityType<? extends UpperHostileEntity> type, Level level) {
            super(type, level);
            setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        }

        @Override protected void registerAttackGoals() {
            goalSelector.addGoal(3, new RangedBowAttackGoal<>(this, 1.0, 40, 15));
        }

        @Override public void performRangedAttack(LivingEntity target, float power) {
            var arrow = ProjectileUtil.getMobArrow(this, new ItemStack(Items.ARROW), power);
            double dx = target.getX() - getX();
            double dz = target.getZ() - getZ();
            double dy = target.getY(1.0 / 3.0) - arrow.getY() + Math.sqrt(dx * dx + dz * dz) * 0.2;
            // Use the effective attack attribute for the projectile as well as for melee.
            arrow.setBaseDamage(getAttributeValue(Attributes.ATTACK_DAMAGE) * power);
            arrow.shoot(dx, dy, dz, 1.6F, 14 - 4 * level().getDifficulty().getId());
            com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level(),
                    com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.mobAttack(
                            SoundEvents.SKELETON_SHOOT, net.minecraft.sounds.SoundSource.HOSTILE, position(),
                            1.0F, 1.0F / (getRandom().nextFloat() * 0.4F + 0.8F)));
            level().addFreshEntity(arrow);
        }
    }
}
