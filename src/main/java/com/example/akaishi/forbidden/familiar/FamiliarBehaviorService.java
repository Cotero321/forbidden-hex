package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;
import java.util.List;

/**
 * Small server-authoritative behavior layer shared by all familiar templates.
 * Template-specific attributes are applied by the entity; this service only handles
 * ownership, modes, hunger recovery and the common melee fallback.
 */
public final class FamiliarBehaviorService {
    private static final double FOLLOW_DISTANCE_SQR = 3.0D * 3.0D;
    private static final double REJOIN_DISTANCE_SQR = 24.0D * 24.0D;
    private static final double MELEE_DISTANCE_SQR = 2.75D * 2.75D;
    private static final double NAVIGATION_SPEED = 1.0D;

    private FamiliarBehaviorService() {
    }

    public static void tick(FamiliarEntity familiar) {
        if (!(familiar.level() instanceof ServerLevel level) || !familiar.isAlive()) return;
        Player owner = familiar.ownerId() == null ? null : level.getPlayerByUUID(familiar.ownerId());
        if (owner == null || !owner.isAlive()) {
            familiar.combatCommands().ownerUnavailable(familiar);
            familiar.setTarget(null);
            familiar.getNavigation().stop();
            familiar.bond().clearSample();
            return;
        }

        if (owner instanceof ServerPlayer serverOwner) {
            familiar.bond().travel(familiar, serverOwner);
            FamiliarBookOrders.tick(familiar, serverOwner);
        }
        updateNeeds(familiar, owner);
        FamiliarTemplateSkillService.recover(familiar, owner);
        FamiliarMode mode = familiar.mode();
        double ownerDistance = familiar.distanceToSqr(owner);
        boolean searchTick = familiar.tickCount % 5 == 1;
        if (searchTick) FamiliarBookSkillService.tryLilyCrossing(familiar, owner);
        boolean canFight = FamiliarTemplateSkillService.canUseNeeds(familiar)
                && FamiliarTemplateSkillService.battleMode(mode)
                && ownerDistance <= REJOIN_DISTANCE_SQR;
        LivingEntity previousTarget = familiar.getTarget();
        if (searchTick && canFight) familiar.setTarget(chooseTarget(familiar, owner, mode));
        LivingEntity target = familiar.getTarget();
        boolean fighting = canFight && validTarget(familiar, owner, target);
        var actions = familiar.combatActions();
        actions.observe(familiar, fighting ? target : null);
        FamiliarBookSpells.tick(familiar, owner);
        FamiliarBookProtection.tick(familiar, owner);
        if (FamiliarBookProtection.returnToOwner(familiar, owner)) return;
        if (owner instanceof ServerPlayer sp && familiar.combatCommands().tick(familiar, sp)) return;
        if (actions.maneuver(familiar, owner, canFight)) return;
        if (canFight && actions.react(familiar, owner)) return;
        if (!fighting) {
            if (target != null) familiar.setTarget(null);
            if (owner instanceof ServerPlayer sp && FamiliarBookOrders.working(familiar, sp)) return;
            if (previousTarget != null) familiar.getNavigation().stop();
            if (mode == FamiliarMode.STAY) familiar.getNavigation().stop();
            else followOwner(familiar, owner, ownerDistance, searchTick || previousTarget != null);
            return;
        }

        if (target != previousTarget) familiar.getNavigation().stop();
        familiar.getLookControl().setLookAt(target);
        if (searchTick && FamiliarBookSkillService.castAttack(familiar, owner, target)) {
            familiar.getNavigation().stop();
            return;
        }
        if (familiar.hasEquippedSkill(FamiliarBookSkill.ECHO_DISCIPLINE)) {
            if (familiar.sourceEnergy() < FamiliarTemplateSkillService.BAT_COST) {
                followOwner(familiar, owner, ownerDistance, searchTick);
            } else if (searchTick) {
                actions.positionForEcho(familiar, owner, target);
            }
            return;
        }
        if (familiar.template() == FamiliarTemplateId.PARROT) {
            followOwner(familiar, owner, ownerDistance, searchTick);
            return;
        }
        double reach = actions.pounceReady(familiar) ? 9 : MELEE_DISTANCE_SQR;
        if (familiar.distanceToSqr(target) > reach || !familiar.hasLineOfSight(target)) {
            if (searchTick) familiar.getNavigation().moveTo(target, NAVIGATION_SPEED);
            return;
        }
        familiar.getNavigation().stop();
        // Attack cadence is independent of the target search interval.
        if (familiar.soulState().attackReady(attackPeriod(familiar))) {
            float damage = (float) Math.max(0.0D, familiar.getAttributeValue(Attributes.ATTACK_DAMAGE));
            float ambush = actions.ambush(familiar, damage);
            if (familiar.criticalChance() > 0.0D && familiar.getRandom().nextDouble() < familiar.criticalChance()) {
                damage *= 1.5F;
            }
            float before = target.getHealth();
            boolean landed;
            actions.normalAttack = true;
            try {
                landed = damage > 0 && target.hurt(familiar.damageSources().mobAttack(familiar), damage + ambush);
            } finally {
                actions.normalAttack = false;
            }
            if (FamiliarBookProtection.shieldDisabled(target) && target.isBlocking()) target.stopUsingItem();
            if (landed) {
                actions.meleeHit(familiar, target, ambush > 0);
                familiar.setHunger(familiar.hunger() - hungerCost(familiar, 1, false));
                float actual = Math.max(0, before - target.getHealth());
                if (ambush > 0) actual *= damage / (damage + ambush);
                if (familiar.lifesteal() > 0.0D) FamiliarSoulBudget.heal(familiar, actual * (float) familiar.lifesteal());
                familiar.setMood(Math.min(100, familiar.mood() + 1));
            }
        }
    }

    private static void updateNeeds(FamiliarEntity familiar, Player owner) {
        if (familiar.tickCount % 200 == 0) {
            familiar.setHunger(familiar.hunger() - hungerCost(familiar, 1, true));
            if (familiar.hunger() <= 0) familiar.setMood(Math.max(0, familiar.mood() - 2));
            else if (familiar.mood() < 100) familiar.setMood(familiar.mood() + 1);
        }
        if (familiar.tickCount % 100 == 0 && familiar.hunger() > 0
                && familiar.getHealth() < familiar.getMaxHealth()) {
            float restBonus = owner instanceof net.minecraft.server.level.ServerPlayer serverOwner
                    && familiar.bond().rested(familiar, serverOwner) ? 0.5F : 0;
            familiar.heal((float) familiar.regenerationMultiplier() + restBonus);
            familiar.setHunger(familiar.hunger() - hungerCost(familiar, 1, false));
        }
    }

    private static int hungerCost(FamiliarEntity familiar, int base, boolean idle) {
        return familiar.soulState().chargeHunger(base * familiar.hungerConsumptionMultiplier()
                * FamiliarSoulAbilityService.hungerMultiplier(familiar, idle));
    }

    private static void followOwner(FamiliarEntity familiar, Player owner, double distance, boolean refreshPath) {
        if (distance <= FOLLOW_DISTANCE_SQR) {
            familiar.getNavigation().stop();
            return;
        }
        if (!refreshPath) return;
        if (distance > REJOIN_DISTANCE_SQR && tryRejoin(familiar, owner)) return;
        familiar.getNavigation().moveTo(owner, NAVIGATION_SPEED);
    }

    private static boolean tryRejoin(FamiliarEntity familiar, Player owner) {
        BlockPos origin = owner.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        var level = familiar.level();
        for (int dy : new int[]{0, 1, -1}) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) continue;
                    pos.setWithOffset(origin, dx, dy, dz);
                    double x = pos.getX() + 0.5D;
                    int y = pos.getY();
                    double z = pos.getZ() + 0.5D;
                    AABB box = familiar.getBoundingBox().move(x - familiar.getX(), y - familiar.getY(), z - familiar.getZ());
                    BlockPos min = BlockPos.containing(box.minX, box.minY - 1.0D, box.minZ);
                    BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
                    if (level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)
                            || !level.hasChunksAt(min.offset(-1, 0, -1), max.offset(1, 0, 1)) || !level.getWorldBorder().isWithinBounds(box)
                            || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                            || WalkNodeEvaluator.getBlockPathTypeStatic(level, pos) != BlockPathTypes.WALKABLE
                            || !level.noCollision(familiar, box) || level.containsAnyLiquid(box)) continue;
                    // The walkability probe mutates its cursor while visiting neighboring blocks.
                    familiar.teleportTo(x, y, z);
                    familiar.setDeltaMovement(0.0D, 0.0D, 0.0D);
                    familiar.fallDistance = 0.0F;
                    familiar.getNavigation().stop();
                    return true;
                }
            }
        }
        return false;
    }

    static boolean validTarget(FamiliarEntity familiar, Player owner, LivingEntity target) {
        return target != null && target.level() == familiar.level()
                && owner.distanceToSqr(target) <= REJOIN_DISTANCE_SQR
                && FamiliarBookSkillService.spellTargetAllowed(owner, target)
                && FamiliarSoulAbilityService.isEnemy(familiar, target);
    }

    private static LivingEntity chooseTarget(FamiliarEntity familiar, Player owner, FamiliarMode mode) {
        LivingEntity marked = familiar.combatActions().marked(familiar, owner);
        if (marked != null) return marked;
        if (mode == FamiliarMode.GUARD) {
            LivingEntity attacker = owner.getLastHurtByMob();
            if (attacker != null) {
                return validTarget(familiar, owner, attacker) && familiar.distanceToSqr(attacker) <= 16.0D * 16.0D
                        ? attacker : null;
            }
        }
        AABB search = familiar.getBoundingBox().inflate(mode == FamiliarMode.AGGRESSIVE ? 12.0D : 8.0D);
        List<LivingEntity> candidates = familiar.level().getEntitiesOfClass(LivingEntity.class, search,
                entity -> validTarget(familiar, owner, entity));
        return candidates.stream().min(Comparator.comparingDouble(familiar::distanceToSqr)).orElse(null);
    }

    public static int attackInterval(FamiliarEntity familiar) {
        return (int) Math.ceil(attackPeriod(familiar));
    }

    public static double attackPeriod(FamiliarEntity familiar) {
        double materialBonus = Math.min(.5, Math.max(0, familiar.materialModifiers().attackSpeedMultiplier()));
        double speed = (1 + materialBonus) * (1 + familiar.chimeraAttackSpeedModifier()) - 1;
        speed = Math.min(.5, speed) + FamiliarSoulAbilityService.attackSpeedBonus(familiar);
        return Math.max(1, baseAttackTicks(familiar.template()) / (1 + speed));
    }

    public static int baseAttackTicks(FamiliarTemplateId template) {
        return switch (template) {
            case CAT -> 8;
            case WOLF, FROG -> 14;
            case BAT -> 18;
            case DRAGON, PARROT, NONE -> 30;
        };
    }
}
