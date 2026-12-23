package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookLoadout;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.magic.ancient.AncientCastFx;
import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

public final class FamiliarBookSkillService {
    private static final int BOLT_RANGE = 8;
    private static final int LILY_DURATION = 120;
    private static final String BOLT_UNTIL = "spiritBoltUntil";
    private static final String LILY_UNTIL = "lilyCrossingUntil";
    private static final String OWNER_LILY_UNTIL = "forbidden_hex_lily_crossing_until";
    private static final String ACTION_UNTIL = "bookAttackActionUntil";

    private FamiliarBookSkillService() { }

    static boolean ready(FamiliarEntity f, FamiliarBookSkill skill) {
        return f.hasEquippedSkill(skill) && FamiliarTemplateSkillService.canUseNeeds(f)
                && f.sourceEnergy() >= skill.cost() && f.soulState().ready(timer(skill), FamiliarSoulBudget.now(f));
    }

    private static String timer(FamiliarBookSkill skill) {
        return switch (skill) {
            case SPIRIT_BOLT -> BOLT_UNTIL;
            case LILY_CROSSING -> LILY_UNTIL;
            default -> "bookUntil_" + skill.id();
        };
    }

    static void spend(FamiliarEntity f, FamiliarBookSkill skill) {
        f.setSourceEnergy(f.sourceEnergy() - skill.cost(), f.sourceEnergyCapacity());
        f.soulState().time(timer(skill), FamiliarSoulBudget.now(f) + skill.cooldownTicks());
    }

    /** Called on a combat search tick after the behavior service validates the owner and target. */
    static boolean castAttack(FamiliarEntity familiar, Player owner, LivingEntity target) {
        long now = FamiliarSoulBudget.now(familiar);
        if (!familiar.soulState().ready(ACTION_UNTIL, now)) return false;
        if (!spellTargetAllowed(owner, target)) return false;
        for (int slot = 0; slot < FamiliarBookLoadout.SLOT_COUNT; slot++) {
            FamiliarBookSkill skill = familiar.bookLoadout().equipped(slot);
            if (skill == null || !ready(familiar, skill)) continue;
            boolean used = switch (skill) {
                case SPIRIT_BOLT -> castBolt(familiar, owner, target);
                case TETHER_TONGUE, WHEELING_SWEEP -> familiar.combatActions().start(familiar, owner, target, skill);
                case CRYSTAL_FAN, TIDAL_ECHO, EMBER_BRAND -> FamiliarBookSpells.cast(familiar, owner, target, skill);
                case ECHO_DISCIPLINE -> FamiliarTemplateSkillService.castBat(familiar, owner, target);
                default -> false;
            };
            if (used) {
                familiar.soulState().time(ACTION_UNTIL, now + 40);
                return true;
            }
        }
        if (familiar.hasEquippedSkill(FamiliarBookSkill.ECHO_DISCIPLINE)
                || !FamiliarTemplateSkillService.castBat(familiar, owner, target)) return false;
        familiar.soulState().time(ACTION_UNTIL, now + 40);
        return true;
    }

    private static boolean castBolt(FamiliarEntity familiar, Player owner, LivingEntity target) {
        int reserve = familiar.template() == FamiliarTemplateId.PARROT && familiar.mode() == FamiliarMode.GUARD
                ? FamiliarTemplateSkillService.PARROT_COST : 0;
        if (familiar.sourceEnergy() < FamiliarBookSkill.SPIRIT_BOLT.cost() + reserve
                || familiar.distanceToSqr(target) > BOLT_RANGE * BOLT_RANGE || !familiar.hasLineOfSight(target)
                || !spellTargetAllowed(owner, target)) return false;
        float damage = (float) (1.5 + 6 * familiar.spellPower());
        if (!Float.isFinite(damage) || damage <= 0) return false;

        ServerLevel level = (ServerLevel) familiar.level();
        Vec3 start = familiar.getEyePosition();
        Vec3 aim = target.getBoundingBox().getCenter().subtract(start);
        Vec3 end = start.add(aim.normalize().scale(Math.min(BOLT_RANGE, aim.length())));
        Vec3 limit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, familiar)).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(level, familiar, start, limit, new AABB(start, limit).inflate(1),
                entity -> entity instanceof LivingEntity living && living.isPickable()
                        && spellTargetAllowed(owner, living) && FamiliarSoulAbilityService.isEnemy(familiar, living), 0f);
        if (hit == null) return false;
        LivingEntity struck = (LivingEntity) hit.getEntity();
        Vec3 impact = struck.getBoundingBox().clip(start, limit).orElse(start);
        if (!FamiliarBookSpells.hit(familiar, struck, damage)) return false;
        spend(familiar, FamiliarBookSkill.SPIRIT_BOLT);
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.familiarAction(
                        AkaishiForbiddenSounds.FAMILIAR_SKILL_SPIRIT_BOLT.get(), familiar.position(), 0.72F, 1.0F));
        FamiliarBookSpells.afterCast(familiar, struck);
        new AncientCastFx(AncientCastFx.Kind.TRACE, start, impact, .09f, 0xC6A5FF, 5).send(level);
        return true;
    }

    static boolean spellTargetAllowed(Player owner, LivingEntity target) {
        if (owner.isSpectator() || target.isSpectator() || MagicResolvers.hidden(target)) return false;
        return !(target instanceof Player player) || canHarmPlayer(owner, player);
    }

    static boolean canHarmPlayer(Player owner, Player player) {
        return !owner.isSpectator() && !player.isSpectator() && !player.isCreative() && owner.level() instanceof ServerLevel level
                && level.getServer().isPvpAllowed() && owner.canHarmPlayer(player);
    }

    static void tryLilyCrossing(FamiliarEntity familiar, Player owner) {
        if (!familiar.hasEquippedSkill(FamiliarBookSkill.LILY_CROSSING) || !owner.isUnderWater() || owner.isSpectator()
                || owner.getAirSupply() * 2 >= owner.getMaxAirSupply()) return;
        long now = FamiliarSoulBudget.now(owner);
        if (owner.getPersistentData().getLong(OWNER_LILY_UNTIL) > now || !canRescue(familiar, owner)) return;
        MobEffectInstance existing = owner.getEffect(MobEffects.WATER_BREATHING);
        if (existing != null && (existing.isInfiniteDuration() || existing.getDuration() >= LILY_DURATION)) return;

        FamiliarEntity nearest = FamiliarSoulAbilityService.nearby(owner).stream()
                .filter(f -> canRescue(f, owner))
                .min(Comparator.comparingDouble((FamiliarEntity f) -> f.distanceToSqr(owner))
                        .thenComparing(FamiliarEntity::getUUID)).orElse(null);
        if (nearest == null || !owner.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, LILY_DURATION), nearest)) return;
        spend(nearest, FamiliarBookSkill.LILY_CROSSING);
        owner.getPersistentData().putLong(OWNER_LILY_UNTIL, now + FamiliarBookSkill.LILY_CROSSING.cooldownTicks());
    }

    private static boolean canRescue(FamiliarEntity familiar, Player owner) {
        return (familiar.mode() == FamiliarMode.FOLLOW || FamiliarTemplateSkillService.battleMode(familiar.mode()))
                && familiar.distanceToSqr(owner) <= 36 && ready(familiar, FamiliarBookSkill.LILY_CROSSING);
    }
}
