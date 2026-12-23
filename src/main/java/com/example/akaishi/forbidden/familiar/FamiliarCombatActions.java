package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.boss.guard.GuardedBoss;
import com.example.akaishi.forbidden.boss.guard.GuardedBossPart;
import com.example.akaishi.forbidden.brewing.BrewingFumePharmacology;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.UUID;

import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;
import static com.example.akaishi.forbidden.familiar.FamiliarBookSkillService.*;

/** Short-lived actions belong to one live summon. Only costs and cooldowns go into its contract. */
public final class FamiliarCombatActions {
    private static volatile Class<?> spellGoalType;
    private static volatile java.lang.reflect.Field nextCastTickField;

    long focusUntil;
    long repriseAt;
    UUID repriseTarget;
    float repriseDamage;
    UUID detonationTarget;
    float detonationDamage;
    boolean normalAttack;
    private UUID trail;
    private int trailUntil;
    private UUID tracked;
    private Vec3 lastTargetPos;
    private double lastTargetDistance;
    private int fleeingTicks;
    private boolean pouncePrimed;
    private int peacefulTicks;
    private boolean ambushPrimed;
    private int restingTicks;
    private Vec3 restOrigin;
    private UUID sweepTarget;
    private boolean returning;
    private Vec3 flank;
    private Mob feintTarget;
    private Vec3 feintPoint;
    private int actionDeadline;
    private int nextFeintSearch;
    int guardUntil;
    int nextGuardPath;
    int careTicks;
    BlockPos watchPost;
    boolean leftWatchPost;
    MobEffectInstance fleetEffect;
    int fleetUntil;

    boolean pounceReady(FamiliarEntity f) {
        var target = f.getTarget();
        if (!pouncePrimed || target == null || !target.onGround() || !ordinary(target) || !ready(f, TRIPPING_POUNCE)) return false;
        var slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        return slow == null || slow.getAmplifier() == 0 && !slow.isInfiniteDuration() && slow.getDuration() < 60;
    }

    void positionForEcho(FamiliarEntity f, Player owner, LivingEntity target) {
        Vec3 away = f.position().subtract(target.position()).multiply(1, 0, 1).normalize();
        Vec3 point = target.position().add(away.scale(6)).add(0, 1, 0);
        if (f.distanceToSqr(target) > 64 || !f.hasLineOfSight(target)) point = target.position().add(0, 1, 0);
        if (f.distanceToSqr(owner) > 225) point = owner.position();
        if (!FamiliarBookMovement.fly(f, point, .55)) f.getNavigation().moveTo(point.x, point.y, point.z, 1);
    }

    static boolean ordinary(LivingEntity e) {
        return e instanceof Mob && !(e instanceof GuardedBoss) && !(e instanceof GuardedBossPart)
                && !BrewingFumePharmacology.boss(e);
    }

    void observe(FamiliarEntity f, LivingEntity target) {
        if (target == null) {
            if (++peacefulTicks >= 100 && f.hasEquippedSkill(AMBUSH_CLAW)) ambushPrimed = true;
            if (restOrigin == null || restOrigin.distanceToSqr(f.position()) > .01) {
                restOrigin = f.position();
                restingTicks = 0;
            }
            // Focus only pays off in a fight; Passive/Stay/Follow familiars must not keep buying it.
            if (++restingTicks >= 80 && FamiliarTemplateSkillService.battleMode(f.mode()) && ready(f, STILL_FOCUS)) {
                focusUntil = FamiliarSoulBudget.now(f) + 200;
                spend(f, STILL_FOCUS);
                restingTicks = 0;
            }
            tracked = null;
            return;
        }
        if (tracked == null || !tracked.equals(target.getUUID())) {
            fleeingTicks = 0;
            pouncePrimed = false;
        } else if (f.hasEquippedSkill(TRIPPING_POUNCE)) {
            Vec3 movement = target.position().subtract(lastTargetPos);
            if (f.distanceToSqr(target) > lastTargetDistance && movement.horizontalDistanceSqr() > .0001 && movement.multiply(1,0,1)
                    .dot(target.position().subtract(f.position())) > 0) {
                if (++fleeingTicks >= 20) pouncePrimed = true;
            } else fleeingTicks = 0;
        }
        tracked = target.getUUID();
        lastTargetPos = target.position();
        lastTargetDistance = f.distanceToSqr(target);
        peacefulTicks = 0;
        restOrigin = null;
        restingTicks = 0;
    }

    void damaged() {
        focusUntil = 0;
        restingTicks = 0;
        peacefulTicks = 0;
        ambushPrimed = false;
    }

    LivingEntity marked(FamiliarEntity f, Player owner) {
        if (trail != null && f.hasEquippedSkill(TRAIL_CLAW) && f.tickCount < trailUntil
                && ((ServerLevel) f.level()).getEntity(trail) instanceof LivingEntity e
                && FamiliarBookSpells.legal(f, owner, e) && f.distanceToSqr(e) <= 256) return e;
        trail = null;
        return null;
    }

    float ambush(FamiliarEntity f, float attack) {
        return ambushPrimed && ready(f, AMBUSH_CLAW) && f.getTarget() != null
                && f.distanceToSqr(f.getTarget()) <= 2.75 * 2.75 ? .6f * attack : 0;
    }

    void meleeHit(FamiliarEntity f, LivingEntity e, boolean ambush) {
        if (ambush) spend(f, AMBUSH_CLAW);
        ambushPrimed = false;
        if (ready(f, TRAIL_CLAW)) {
            trail = e.getUUID();
            trailUntil = f.tickCount + 80;
            spend(f, TRAIL_CLAW);
        }
        var slow = e.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (pouncePrimed && e.onGround() && ordinary(e) && ready(f, TRIPPING_POUNCE)
                && (slow == null || slow.getAmplifier() == 0 && !slow.isInfiniteDuration() && slow.getDuration() < 60)
                && e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60), f)) {
            pouncePrimed = false;
            spend(f, TRIPPING_POUNCE);
        }
    }

    boolean start(FamiliarEntity f, Player owner, LivingEntity target, FamiliarBookSkill skill) {
        if (!f.hasLineOfSight(target)) return false;
        if (skill == TETHER_TONGUE) {
            if (!ordinary(target) || target.getBbWidth() > 1 || target.getBbHeight() > 2 || f.distanceToSqr(target) > 25) return false;
            Vec3 toward = f.position().subtract(target.position());
            double range = Math.min(2, Math.max(0, toward.length() - (f.getBbWidth() + target.getBbWidth()) / 2));
            if (!FamiliarBookMovement.displace(target, toward, range * susceptibility(target), false)) return false;
            spend(f, skill);
            return true;
        }
        if (f.distanceToSqr(target) > 64 || f.getAttributeValue(Attributes.ATTACK_DAMAGE) <= 0) return false;
        Vec3 axis = target.position().subtract(f.position()).multiply(1, 0, 1).normalize();
        Vec3 side = new Vec3(-axis.z, 0, axis.x);
        for (int sign : new int[]{1, -1}) {
            Vec3 point = f.position().lerp(target.position(), .5).add(side.scale(sign * 1.25)).add(0, .5, 0);
            if (FamiliarBookMovement.clear(f, f.position(), point) && FamiliarBookMovement.clear(f, point, target.position())) {
                sweepTarget = target.getUUID();
                flank = point;
                returning = false;
                actionDeadline = f.tickCount + 60;
                return true;
            }
        }
        return false;
    }

    private static double susceptibility(LivingEntity e) {
        return Math.max(0, 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
    }

    boolean maneuver(FamiliarEntity f, Player owner, boolean fighting) {
        if (!fighting) {
            sweepTarget = null;
            returning = false;
            feintTarget = null;
            return false;
        }
        if (returning) {
            if (f.distanceToSqr(owner) <= 9 || f.tickCount > actionDeadline) returning = false;
            else {
                if (!FamiliarBookMovement.fly(f, owner.position(), .55)) f.getNavigation().moveTo(owner, 1.2);
                return true;
            }
        }
        if (sweepTarget != null) {
            if (!(f.level() instanceof ServerLevel level) || !(level.getEntity(sweepTarget) instanceof LivingEntity target)
                    || !ready(f, WHEELING_SWEEP) || !FamiliarBookSpells.legal(f, owner, target) || f.tickCount > actionDeadline) {
                sweepTarget = null;
                return false;
            }
            if (flank != null && f.position().distanceToSqr(flank) < .16) flank = null;
            Vec3 goal = flank != null ? flank : target.position();
            Vec3 next = FamiliarBookMovement.step(f.position(), goal, .65);
            if (FamiliarBookMovement.clear(f, f.position(), next)) {
                var bounds = f.getBoundingBox().expandTowards(next.subtract(f.position()));
                LivingEntity contact = level.getEntitiesOfClass(LivingEntity.class, bounds, e ->
                        FamiliarBookSpells.legal(f, owner, e) && f.hasLineOfSight(e)).stream()
                        .min(FamiliarBookSpells.nearestTo(f)).orElse(null);
                if (contact == null && FamiliarBookMovement.fly(f, next, .65)) return true;
                if (contact != null && contact.hurt(f.damageSources().mobAttack(f),
                        (float) (1.2 * f.getAttributeValue(Attributes.ATTACK_DAMAGE)))) spend(f, WHEELING_SWEEP);
            }
            sweepTarget = null;
            returning = true;
            actionDeadline = f.tickCount + 80;
            return true;
        }
        if (feintTarget != null) {
            Mob mob = feintTarget;
            if (mob.getTarget() != owner || !ready(f, SHADOW_FEINT) || f.getHealth() * 2 <= f.getMaxHealth()
                    || !FamiliarBookSpells.legal(f, owner, mob) || f.tickCount > actionDeadline) {
                feintTarget = null;
                return false;
            }
            if (f.position().distanceToSqr(feintPoint) > 1 && !f.getNavigation().isDone()) return true;
            feintTarget = null;
            if (f.position().distanceToSqr(feintPoint) <= 1 && f.distanceToSqr(mob) <= 9 && f.hasLineOfSight(mob)) {
                mob.setTarget(f);
                if (mob.getTarget() == f) {
                    mob.getPersistentData().putUUID("fhFeintCat", f.getUUID());
                    mob.getPersistentData().putLong("fhFeintUntil", FamiliarSoulBudget.now(f) + 40);
                    spend(f, SHADOW_FEINT);
                    return true;
                }
            }
        }
        return false;
    }

    boolean react(FamiliarEntity f, Player owner) {
        if (ready(f, DISRUPTING_TAIL)) {
            var approaching = f.level().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(2), mob ->
                    ordinary(mob) && FamiliarBookSpells.legal(f, owner, mob) && f.hasLineOfSight(mob)
                            && owner.distanceToSqr(mob) <= 4 && f.distanceToSqr(mob) <= 16
                            && mob.position().subtract(new Vec3(mob.xo, mob.yo, mob.zo)).dot(owner.position().subtract(mob.position())) > .001);
            approaching.sort(FamiliarBookSpells.nearestTo(owner));
            for (Mob mob : approaching) {
                Vec3 away = mob.position().subtract(owner.position()).multiply(1, 0, 1);
                if (FamiliarBookMovement.displace(mob, away, 3 * susceptibility(mob), false)) {
                    spend(f, DISRUPTING_TAIL);
                    return true;
                }
            }
        }
        if (ready(f, SILENCING_CALL)) {
            var evokers = f.level().getEntitiesOfClass(Evoker.class, f.getBoundingBox().inflate(8),
                    e -> e.getType() == EntityType.EVOKER && e.isCastingSpell() && f.distanceToSqr(e) <= 64
                            && f.hasLineOfSight(e) && FamiliarBookSpells.legal(f, owner, e));
            evokers.sort(FamiliarBookSpells.nearestTo(f));
            for (Evoker e : evokers) {
                WrappedGoal warmup = e.goalSelector.getRunningGoals().filter(g -> g.getGoal().getClass().getEnclosingClass() == Evoker.class
                        && g.getFlags().isEmpty() && g.canContinueToUse()).findFirst().orElse(null);
                if (warmup == null) continue;
                Class<?> baseGoalType = warmup.getGoal().getClass().getSuperclass();
                if (baseGoalType == null || baseGoalType.getEnclosingClass() != SpellcasterIllager.class) {
                    return false;
                }
                warmup.stop();
                // Vanilla's casting-pose goal clears the synced spell on stop. It can still
                // be waiting for its first scheduler tick when the warm-up is interrupted.
                e.goalSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal)
                        .filter(g -> g.getClass().getEnclosingClass() == Evoker.class
                                && g.getClass().getSuperclass().getEnclosingClass() == SpellcasterIllager.class
                                && g.getFlags().contains(Goal.Flag.MOVE))
                        .findFirst().ifPresent(Goal::stop);
                ObfuscationReflectionHelper.setPrivateValue(SpellcasterIllager.class, e, 0, "f_33719_");
                // Extend only the three spell goals' start times. Movement and existing longer cooldowns survive.
                java.lang.reflect.Field nextCastTick = nextCastTickField;
                if (nextCastTick == null || spellGoalType != baseGoalType) {
                    nextCastTick = ObfuscationReflectionHelper.findField(baseGoalType, "f_33775_");
                    spellGoalType = baseGoalType;
                    nextCastTickField = nextCastTick;
                }
                for (WrappedGoal candidate : e.goalSelector.getAvailableGoals()) {
                    Goal goal = candidate.getGoal();
                    if (!baseGoalType.isInstance(goal)) continue;
                    try {
                        nextCastTick.setInt(goal, Math.max(nextCastTick.getInt(goal), e.tickCount + 60));
                    } catch (IllegalAccessException unexpected) {
                        throw new IllegalStateException("Cannot postpone evoker spell warm-up", unexpected);
                    }
                }
                spend(f, SILENCING_CALL);
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(f.level(),
                        com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.familiarSkill(
                                AkaishiForbiddenSounds.FAMILIAR_SKILL_SILENCE_PULSE.get(),
                                f.position(), 0.80F, f.template() == FamiliarTemplateId.BAT ? 1.08F : 0.96F, true));
                return true;
            }
        }
        if (!ready(f, SHADOW_FEINT) || f.getHealth() * 2 <= f.getMaxHealth() || f.tickCount < nextFeintSearch) return false;
        // Two createPath calls per archer: search at most every 10 ticks, not every tick.
        nextFeintSearch = f.tickCount + 10;
        var archers = f.level().getEntitiesOfClass(Mob.class, f.getBoundingBox().inflate(6),
                e -> ordinary(e) && e instanceof RangedAttackMob && e.getTarget() == owner && e.hasLineOfSight(owner)
                        && f.distanceToSqr(e) <= 36 && FamiliarBookSpells.legal(f, owner, e));
        archers.sort(FamiliarBookSpells.nearestTo(f));
        for (Mob mob : archers) {
            Vec3 sight = owner.position().subtract(mob.position()).multiply(1,0,1).normalize();
            for (int sign : new int[]{1,-1}) {
                Vec3 point = mob.position().add(-sight.z * sign * 1.5, 0, sight.x * sign * 1.5);
                var path = f.getNavigation().createPath(BlockPos.containing(point), 0);
                if (path != null && path.canReach() && f.getNavigation().moveTo(path, 1.35)) {
                    feintTarget = mob;
                    feintPoint = point;
                    actionDeadline = f.tickCount + 60;
                    return true;
                }
            }
        }
        return false;
    }
}
