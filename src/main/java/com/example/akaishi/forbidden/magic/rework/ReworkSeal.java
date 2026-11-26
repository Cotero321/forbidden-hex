package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime;
import com.example.akaishi.forbidden.magic.cast.MagicCastManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.EnderMan;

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
 */
public final class ReworkSeal {
    public static final String KEY = "ForbiddenHexReworkSeal";

    public enum Ability {
        ENDER_TELEPORT(1), PLAYER_CAST(2);
        private final ExactValue threshold;
        Ability(long points) { threshold = ExactValue.of(points); }
        public ExactValue threshold() { return threshold; }
    }
    public enum Outcome { APPLIED, RESISTED }

    private ReworkSeal() {}

    /** The sealable ability of this target, or null (not in the first table, or a Boss). */
    public static Ability ability(LivingEntity target) {
        if (target == null || ReworkControl.boss(target)) return null;
        if (target instanceof ServerPlayer) return Ability.PLAYER_CAST;
        if (target instanceof EnderMan) return Ability.ENDER_TELEPORT;
        return null;
    }

    /** Points this contact would spend, or null when it would not land. Pure: no state is touched. */
    public static ExactValue preview(LivingEntity caster, LivingEntity target, ExactValue points, int ticks, long now) {
        if (target == null || target == caster || !target.isAlive() || points == null || ticks < 1) return null;
        Ability ability = ability(target);
        if (ability == null || points.compareTo(ability.threshold()) < 0) return null;
        var data = target.getPersistentData();
        if (data.contains(KEY, 10) && data.getCompound(KEY).getLong("Until") >= now + ticks) return null;
        return ability.threshold();
    }

    public static Outcome apply(LivingEntity caster, LivingEntity target, ExactValue points, int ticks, long now) {
        if (preview(caster, target, points, ticks, now) == null) return Outcome.RESISTED;
        Ability ability = ability(target);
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
        if (!ability.name().equals(s.getString("Ability"))) return false;
        Long now = now(entity);
        return now != null && s.getLong("Until") > now;
    }

    public static boolean castSealed(LivingEntity entity) { return sealed(entity, Ability.PLAYER_CAST); }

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
