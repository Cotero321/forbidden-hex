package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;
import static com.example.akaishi.forbidden.familiar.FamiliarBookSkillService.*;

public final class FamiliarBookProtection {
    private static final String LAST_INJURY = "fhBookLastInjury";
    private static final String LAST_COMBAT = "fhBookLastCombat";
    private static final Map<Player, MobEffectInstance> FALLING = new WeakHashMap<>();
    private static final Map<Player, DamageSource> AEGIS_HITS = new WeakHashMap<>();

    static void clearServerState() {
        FALLING.clear();
        AEGIS_HITS.clear();
    }

    private FamiliarBookProtection() { }

    private static String shared(FamiliarBookSkill skill) { return "forbidden_hex_book_" + skill.id(); }

    static FamiliarEntity closest(Player owner, FamiliarBookSkill skill, double range, Predicate<FamiliarEntity> accepts) {
        if (owner.isSpectator() || !owner.isAlive() || owner.getPersistentData().getLong(shared(skill)) > FamiliarSoulBudget.now(owner)) return null;
        return FamiliarSoulAbilityService.nearby(owner).stream()
                .filter(f -> f.mode() != FamiliarMode.PASSIVE && ready(f, skill)
                        && f.distanceToSqr(owner) <= range * range && accepts.test(f))
                .min(FamiliarBookSpells.nearestTo(owner)).orElse(null);
    }

    static void spendShared(FamiliarEntity f, Player owner, FamiliarBookSkill skill) {
        spend(f, skill);
        owner.getPersistentData().putLong(shared(skill), FamiliarSoulBudget.now(owner) + skill.cooldownTicks());
    }

    static void tick(FamiliarEntity f, Player owner) {
        var state = f.combatActions();
        boolean needs = FamiliarTemplateSkillService.canUseNeeds(f);
        if (f.mode() == FamiliarMode.STAY && f.hasEquippedSkill(NIGHT_VIGIL)) {
            if (state.watchPost == null) state.watchPost = f.blockPosition();
            else if (!f.blockPosition().equals(state.watchPost)) state.leftWatchPost = true;
        } else {
            state.watchPost = null;
            state.leftWatchPost = false;
        }
        double distance = f.distanceToSqr(owner);
        if (state.fleetEffect != null && (distance <= 9 || f.mode() != FamiliarMode.FOLLOW || !f.hasEquippedSkill(FLEET_FOLLOW))) {
            if (f.getEffect(MobEffects.MOVEMENT_SPEED) == state.fleetEffect && !state.fleetEffect.isInfiniteDuration() && state.fleetEffect.getAmplifier() == 0
                    && state.fleetEffect.getDuration() <= state.fleetUntil - f.tickCount + 1) f.removeEffect(MobEffects.MOVEMENT_SPEED);
            state.fleetEffect = null;
        }
        if (!needs || owner.isSpectator() || f.mode() == FamiliarMode.PASSIVE) {
            state.careTicks = 0;
            return;
        }
        if (ready(f, WOUND_LICK) && distance <= 4 && owner.getHealth() < owner.getMaxHealth() && !f.bookCombatLocked()
                && owner.getPersistentData().contains(LAST_INJURY) && FamiliarSoulBudget.now(owner)
                - Math.max(owner.getPersistentData().getLong(LAST_INJURY), owner.getPersistentData().getLong(LAST_COMBAT)) >= 100) {
            if (f.tickCount % 5 == 1 && !owner.level().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(8),
                    mob -> mob.isAlive() && (mob.getTarget() == owner || mob.getTarget() == f)
                            && FamiliarSoulAbilityService.isEnemy(f, mob)).isEmpty()) {
                owner.getPersistentData().putLong(LAST_COMBAT, FamiliarSoulBudget.now(owner));
                state.careTicks = 0;
            }
            if (++state.careTicks >= 40 && closest(owner, WOUND_LICK, 2,
                    other -> other.combatActions().careTicks >= 39 && !other.bookCombatLocked()) == f) {
                float before = owner.getHealth();
                owner.heal(2);
                if (owner.getHealth() > before) spendShared(f, owner, WOUND_LICK);
                state.careTicks = 0;
            }
        } else state.careTicks = 0;

        if (distance <= 25 && ready(f, FEATHER_FALL) && owner.fallDistance > 4 && !owner.onGround()
                && !owner.isFallFlying() && !owner.isPassenger() && !owner.isInWater() && !owner.getAbilities().flying
                && closest(owner, FEATHER_FALL, 5, other -> true) == f) {
            var existing = owner.getEffect(MobEffects.SLOW_FALLING);
            if ((existing == null || !existing.isInfiniteDuration() && existing.getDuration() < 60)
                    && owner.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60), f)) {
                FALLING.put(owner, owner.getEffect(MobEffects.SLOW_FALLING));
                spendShared(f, owner, FEATHER_FALL);
            }
        }
        if (f.tickCount % 5 != 1) return;
        if (distance >= 36 && distance <= 144 && f.mode() == FamiliarMode.FOLLOW && f.getTarget() == null
                && !FamiliarCombatCommands.busy(f) && owner instanceof ServerPlayer sp && !FamiliarBookOrders.working(f, sp)
                && ready(f, FLEET_FOLLOW) && f.getEffect(MobEffects.MOVEMENT_SPEED) == null) {
            var speed = new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80);
            if (f.addEffect(speed)) {
                state.fleetEffect = speed;
                state.fleetUntil = f.tickCount + 80;
                spend(f, FLEET_FOLLOW);
            }
        }
        shorten(f, owner, VENOM_CLEANSE, MobEffects.POISON, 120);
        shorten(f, owner, SHELTERING_WING, MobEffects.DARKNESS, 80);
    }

    public static void landed(Player owner) {
        FamiliarBookSpells.expireBrand(owner);
        var effect = FALLING.get(owner);
        if (effect == null) return;
        if (owner.getEffect(MobEffects.SLOW_FALLING) != effect || effect.isInfiniteDuration()
                || effect.getAmplifier() > 0 || effect.getDuration() > 60) FALLING.remove(owner);
        else if (owner.onGround()) {
            owner.removeEffect(MobEffects.SLOW_FALLING);
            FALLING.remove(owner);
        }
    }

    private static void shorten(FamiliarEntity f, Player owner, FamiliarBookSkill skill, MobEffect type, int ticks) {
        if (!ready(f, skill) || f.distanceToSqr(owner) > 16) return;
        MobEffectInstance effect = owner.getEffect(type);
        if (effect == null || effect.isInfiniteDuration() || closest(owner, skill, 4, other -> true) != f) return;
        int duration = effect.getDuration() - ticks;
        CompoundTag nbt = effect.save(new CompoundTag());
        nbt.putInt("Duration", duration);
        if (!owner.removeEffect(type)) return;
        if (duration > 0) {
            var reduced = MobEffectInstance.load(nbt);
            if (reduced != null) owner.addEffect(reduced, f);
        }
        spendShared(f, owner, skill);
    }

    public static void beforeDamage(Player owner, DamageSource source) {
        AEGIS_HITS.remove(owner);
        if (!(source.getEntity() instanceof LivingEntity enemy) || owner.getHealth() * 2 >= owner.getMaxHealth()) return;
        float shield = owner.getAbsorptionAmount() + FamiliarSoulBudget.shieldAmount(owner);
        if (shield >= 4) return;
        FamiliarEntity f = closest(owner, TWIN_SOUL_AEGIS, 6, other -> hostileHit(other, owner, enemy));
        if (f == null) return;
        boolean raised = shield == 0 && !owner.hasEffect(MobEffects.ABSORPTION)
                ? owner.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 80), f)
                : FamiliarSoulBudget.bookShield(owner, 4 - owner.getAbsorptionAmount(), 80);
        if (!raised) return;
        AEGIS_HITS.put(owner, source);
        spendShared(f, owner, TWIN_SOUL_AEGIS);
    }

    public static boolean intercept(Player owner, LivingEntity shooter) {
        FamiliarEntity f = closest(owner, ARROW_TURN, 4, other -> hostileHit(other, owner, shooter));
        if (f == null) return false;
        // Shared per owner like the other owner-protection books; several flyers must not chain-cancel arrows.
        spendShared(f, owner, ARROW_TURN);
        return true;
    }

    public static void blocked(FamiliarEntity f, LivingEntity victim) {
        if (!f.combatActions().normalAttack || !ready(f, SHIELDBREAKER_CLAW) || !victim.isBlocking()) return;
        var shield = victim.getUseItem();
        if (!shield.canPerformAction(net.minecraftforge.common.ToolActions.SHIELD_BLOCK)) return;
        // Leave the active shield in place through this hit's vanilla durability and block processing.
        victim.getPersistentData().putLong("fhBookShieldDisabledUntil", FamiliarSoulBudget.now(victim) + 40);
        if (victim instanceof Player player) {
            // The server refuses every shield for the window; cool down all carried shields so the client agrees.
            var inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                var item = inventory.getItem(i);
                if (item.canPerformAction(net.minecraftforge.common.ToolActions.SHIELD_BLOCK)
                        && !player.getCooldowns().isOnCooldown(item.getItem())) player.getCooldowns().addCooldown(item.getItem(), 40);
            }
            player.getCooldowns().addCooldown(shield.getItem(), 40);
        }
        spend(f, SHIELDBREAKER_CLAW);
    }

    public static boolean shieldDisabled(LivingEntity e) {
        return e.getPersistentData().getLong("fhBookShieldDisabledUntil") > FamiliarSoulBudget.now(e);
    }

    // During the first incoming hit vanilla has not updated the owner's last-attacker field yet.
    private static boolean hostileHit(FamiliarEntity f, Player owner, LivingEntity attacker) {
        if (attacker == owner || attacker == f || attacker.isAlliedTo(owner) || attacker.isAlliedTo(f)
                || attacker instanceof FamiliarEntity || attacker instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isTame()) return false;
        if (attacker instanceof Player player) return canHarmPlayer(owner, player);
        return attacker.isAlive() && attacker.level() == f.level();
    }

    public static float share(Player owner, DamageSource source, LivingEntity enemy, float amount) {
        if (AEGIS_HITS.remove(owner) == source || amount <= 0 || enemy == null || !FamiliarSoulAbilityService.direct(source)) return amount;
        FamiliarEntity f = closest(owner, STITCHED_GUARD, 4,
                other -> other.getHealth() > 1 && hostileHit(other, owner, enemy));
        if (f == null) return amount;
        float share = Math.min(Math.min(Math.min(amount, owner.getHealth()), 2), f.getHealth() - 1);
        if (share <= 0) return amount;
        f.setHealth(f.getHealth() - share);
        interrupted(f, owner);
        spend(f, STITCHED_GUARD);
        return amount - share;
    }

    private static void interrupted(FamiliarEntity f, Player owner) {
        f.combatActions().damaged();
        f.combatActions().careTicks = 0;
        if (owner instanceof ServerPlayer sp) f.combatCommands().hit(f, sp);
    }

    public static void damaged(LivingEntity victim, DamageSource source, float amount) {
        if (amount <= 0) return;
        LivingEntity enemy = source.getEntity() instanceof LivingEntity actor ? actor : null;
        if (enemy instanceof Player owner && FamiliarSoulAbilityService.direct(source)) {
            owner.getPersistentData().putLong(LAST_COMBAT, FamiliarSoulBudget.now(owner));
            FamiliarBookSpells.ownerHit(owner, victim);
        }
        if (victim instanceof FamiliarEntity f && f.ownerId() != null) {
            Player owner = f.level().getPlayerByUUID(f.ownerId());
            interrupted(f, owner);
            if (owner != null && f.isInWater() && enemy != null && ready(f, UNDERTOW_ESCAPE) && hostileHit(f, owner, enemy)) {
                Vec3 away = f.position().subtract(enemy.position()).multiply(1,0,1).normalize();
                if (FamiliarBookMovement.displace(f, away, 3, true)) spend(f, UNDERTOW_ESCAPE);
            }
        }
        if (!(victim instanceof Player owner)) return;
        long now = FamiliarSoulBudget.now(owner);
        owner.getPersistentData().putLong(LAST_INJURY, now);
        if (enemy == null) return;
        owner.getPersistentData().putLong(LAST_COMBAT, now);
        // LivingDamageEvent runs before the health write: judge the health this hit leaves behind.
        if (owner.getHealth() > amount && owner.getHealth() - amount <= owner.getMaxHealth() * .5f) {
            FamiliarEntity watch = closest(owner, NIGHT_VIGIL, 4, f -> f.mode() == FamiliarMode.STAY
                    && !f.combatActions().leftWatchPost && f.blockPosition().equals(f.combatActions().watchPost)
                    && hostileHit(f, owner, enemy));
            var resistance = owner.getEffect(MobEffects.DAMAGE_RESISTANCE);
            if (watch != null && (resistance == null || resistance.getAmplifier() == 0
                    && !resistance.isInfiniteDuration() && resistance.getDuration() < 100)
                    && owner.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100), watch)) spend(watch, NIGHT_VIGIL);
        }
        FamiliarEntity guard = closest(owner, GUARDIAN_STEP, 8, f -> f.mode() != FamiliarMode.STAY
                && f.combatActions().guardUntil == 0 && f.distanceToSqr(owner) >= 9 && hostileHit(f, owner, enemy)
                && guardPath(f, owner) != null);
        if (guard != null) {
            guard.combatActions().guardUntil = guard.tickCount + 100;
            guard.combatActions().nextGuardPath = 0;
        }
    }

    private static Path guardPath(FamiliarEntity f, Player owner) {
        var path = f.getNavigation().createPath(owner.blockPosition(), 1);
        if (path == null || !path.canReach() || path.getEndNode() == null) return null;
        Vec3 end = Vec3.atBottomCenterOf(path.getEndNode().asBlockPos());
        return end.distanceToSqr(owner.position()) <= 2.25 ? path : null;
    }

    static boolean returnToOwner(FamiliarEntity f, Player owner) {
        var state = f.combatActions();
        if (state.guardUntil == 0) return false;
        if (state.guardUntil < f.tickCount || !ready(f, GUARDIAN_STEP) || owner.isSpectator() || f.mode() == FamiliarMode.STAY
                || f.mode() == FamiliarMode.PASSIVE || f.distanceToSqr(owner) > 144) {
            state.guardUntil = 0;
            f.getNavigation().stop();
            return false;
        }
        if (f.distanceToSqr(owner) <= 2.25 && f.hasLineOfSight(owner)) {
            spend(f, GUARDIAN_STEP);
            state.guardUntil = 0;
            f.getNavigation().stop();
        } else if (state.nextGuardPath <= f.tickCount) {
            Path path = guardPath(f, owner);
            if (path == null || !f.getNavigation().moveTo(path, 1.3)) {
                state.guardUntil = 0;
                return false;
            }
            state.nextGuardPath = f.tickCount + 5;
        }
        return true;
    }
}
