package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime;
import com.example.akaishi.forbidden.magic.cast.MagicCastManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Witch;

/**
 * 封 first batch (2026-11-26), 投封 single target only.
 *
 * <p>User decisions 2026-11-26 18:28 (all A): seal level points are a per-ability threshold. A contact lands only when
 * its points reach the threshold and then spends exactly the threshold; surplus points are never reserved and return
 * with the ledger. Duration is the compiled window (40 ticks, 80 with 续), never grown by surplus points. Players are
 * legal targets through the executors' existing hostility/authority gate. Bosses resist in this batch (no declared
 * interruptible nodes yet). Anything outside the table resists before reservation, so it spends nothing.
 *
 * <p>Table: Enderman teleport 1 point (Forge EnderEntity teleport hook); player casting 2 points (interrupts ancient,
 * legacy and rework casts, then {@code AncientStatuses.castBlocked} refuses new casts until expiry).
 * A re-seal only lands when it would end later; it replaces the end tick, it never adds. The state lives in the
 * target's persistent data with an absolute end tick on the server overworld clock, so it survives reload.
 *
 * <p>封补全 (2026-11-27, user Q3=B, Q4=A): witch potion throw 1 point, blaze small-fireball shot 1 point, witch
 * self-drinking 2 points as the witch's second ability. A witch is sealed at the highest threshold the points reach:
 * 1 point seals the throw only, 2 or more seal the throw and the drink; exactly that threshold is spent, surplus is
 * never reserved. Only the ranged step is cut (mixins on Witch.performRangedAttack, the potion choice in Witch.aiStep
 * and the fireball spawn in Blaze$BlazeAttackGoal.tick); melee, movement and the rest of the AI keep running.
 * Bosses still resist before payment.
 */
public final class ReworkSeal {
    public static final String KEY = "ForbiddenHexReworkSeal";

    public enum Ability {
        ENDER_TELEPORT(1), PLAYER_CAST(2), WITCH_THROW(1), WITCH_DRINK(2), BLAZE_SHOOT(1);
        private final ExactValue threshold;
        Ability(long points) { threshold = ExactValue.of(points); }
        public ExactValue threshold() { return threshold; }
    }
    public enum Outcome { APPLIED, RESISTED }

    private ReworkSeal() {}

    /** The lowest sealable ability of this target, or null (outside the table, or a Boss). */
    public static Ability ability(LivingEntity target) {
        if (target == null || ReworkControl.boss(target)) return null;
        if (target instanceof ServerPlayer) return Ability.PLAYER_CAST;
        if (target instanceof EnderMan) return Ability.ENDER_TELEPORT;
        if (target instanceof Witch) return Ability.WITCH_THROW;
        if (target instanceof Blaze) return Ability.BLAZE_SHOOT;
        return null;
    }

    /** The ability these points seal: a witch reaches WITCH_DRINK (throw + drink) at 2 points, else its lowest one. */
    public static Ability ability(LivingEntity target, ExactValue points) {
        Ability lowest = ability(target);
        if (lowest == Ability.WITCH_THROW && points != null && points.compareTo(Ability.WITCH_DRINK.threshold()) >= 0)
            return Ability.WITCH_DRINK;
        return lowest;
    }

    /** Points this contact would spend, or null when it would not land. Pure: no state is touched. */
    public static ExactValue preview(LivingEntity caster, LivingEntity target, ExactValue points, int ticks, long now) {
        if (target == null || target == caster || !target.isAlive() || points == null || ticks < 1) return null;
        Ability ability = ability(target, points);
        if (ability == null || points.compareTo(ability.threshold()) < 0) return null;
        var data = target.getPersistentData();
        if (data.contains(KEY, 10) && data.getCompound(KEY).getLong("Until") >= now + ticks) return null;
        return ability.threshold();
    }

    public static Outcome apply(LivingEntity caster, LivingEntity target, ExactValue points, int ticks, long now) {
        if (preview(caster, target, points, ticks, now) == null) return Outcome.RESISTED;
        Ability ability = ability(target, points);
        CompoundTag s = new CompoundTag();
        s.putLong("Until", now + ticks);
        s.putString("Ability", ability.name());
        target.getPersistentData().put(KEY, s);
        if (ability == Ability.PLAYER_CAST) interrupt((ServerPlayer) target);
        return Outcome.APPLIED;
    }

    public static boolean sealed(LivingEntity entity, Ability ability) {
        if (entity == null || !entity.getPersistentData().contains(KEY, 10)) return false;
        CompoundTag s = entity.getPersistentData().getCompound(KEY);
        String stored = s.getString("Ability");
        // A witch sealed at WITCH_DRINK has its throw sealed as well (Q3=B: the higher threshold covers both).
        if (!ability.name().equals(stored) && !(ability == Ability.WITCH_THROW && Ability.WITCH_DRINK.name().equals(stored)))
            return false;
        Long now = now(entity);
        return now != null && s.getLong("Until") > now;
    }

    public static boolean castSealed(LivingEntity entity) { return sealed(entity, Ability.PLAYER_CAST); }

    /** 断: true while a live seal of any ability sits on {@code entity}. */
    public static boolean active(LivingEntity entity) {
        if (entity == null || !entity.getPersistentData().contains(KEY, 10)) return false;
        Long now = now(entity);
        return now != null && entity.getPersistentData().getCompound(KEY).getLong("Until") > now;
    }

    /** 断: lifts the seal at once; true when a live one ended. An expired leftover is dropped too. */
    public static boolean lift(LivingEntity entity) {
        boolean was = active(entity);
        if (entity != null) entity.getPersistentData().remove(KEY);
        return was;
    }

    /** Expired state is cleared once on the target's own server tick. */
    public static void tick(LivingEntity entity) {
        if (!entity.getPersistentData().contains(KEY, 10)) return;
        Long now = now(entity);
        if (now != null && entity.getPersistentData().getCompound(KEY).getLong("Until") <= now)
            entity.getPersistentData().remove(KEY);
    }

    private static Long now(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level) || level.getServer() == null) return null;
        return level.getServer().overworld().getGameTime();
    }

    /** Same interruption set as the ancient silence status. */
    private static void interrupt(ServerPlayer player) {
        AncientCastRuntime.interrupt(player);
        MagicCastManager.stop(player);
        ReworkServerSessions.cancel(player, ReworkCastSessions.Stop.RELEASED);
        player.stopUsingItem();
    }
}
