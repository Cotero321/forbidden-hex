package com.example.akaishi.forbidden.magic.rework;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * 蚀 on 投 and 附 (2026-11-26). Matrix row "单体投+蚀": the contact (投) or pulse 0 (附) commits the frozen share once and
 * attaches ONE erode state; it deals four shares at t=0/20/40/60 (equal unless 渐, 续 doubles the window) and lives for the
 * window. While live it suppresses healing by 20%, never multiplied by further layers. Instances (组合边界 §143): one per
 * caster per target, replaced only by a larger remaining amount (consumed parts are never refunded, a weaker one does
 * not refresh a stronger one); different casters may each keep one, at most 3 per target, the 4th is resisted.
 *
 * <p>Same cast (蚀补全 Q1=A): a later share of the SAME cast ({@link Origin}: session intent + frozen start tick) on the
 * same target merges into that cast's state. The pulse due on this tick is settled at its old amount first, then the
 * share is spread over the remaining pulse weights; the window is never reset. With no pulse left it is resisted
 * before the node is reserved, so nothing is spent. A different cast of the same caster keeps the replacement rule.
 *
 * <p>Persistence (matrix 144): absolute start/end ticks, owner, cast origin, ink, per-pulse amount and next pulse index
 * are stored on the target. Pulses missed while unloaded are skipped and consumed, never caught up or moved to later pulses.
 */
public final class ReworkErode {
    public static final String KEY = "ForbiddenHexReworkErode";
    public static final int PULSES = 4, MAX_INSTANCES = 3;
    public static final float HEAL_SUPPRESSION = .20f;
    /** A pulse may run on its own tick or one tick late (dimension tick order); later than that it was missed. */
    static final int LATE_TOLERANCE_TICKS = 1;
    public enum Outcome { APPLIED, RESISTED }
    /** One cast: the session intent plus its frozen start tick, so a reset intent counter never merges into an old state. */
    public record Origin(long intent, long start) {}
    private ReworkErode() {}

    static boolean ramped(ReworkCompiledPlan.Effect effect) {
        return effect.schedule().topology() == ReworkSchedule.Topology.ERODE && effect.schedule().rampBound();
    }

    static Outcome apply(ServerPlayer caster, Origin origin, LivingEntity target, ExactValue total,
                         ReworkCompiledPlan.Effect effect, long now, ExactValue armorIgnore) {
        return attach(caster.getUUID(), origin, caster, target, total, effect.context().wordInk().id(),
                effect.schedule().windowTicks(), now, armorIgnore, ramped(effect) ? effect.schedule() : null);
    }

    /** Side-effect free admission, evaluated before the contact node is reserved. No origin: never merges. */
    public static Outcome preview(UUID owner, LivingEntity target, float total, long now) {
        return preview(owner, null, target, total, now);
    }

    public static Outcome preview(UUID owner, Origin origin, LivingEntity target, float total, long now) {
        if (!(total > 0) || !Float.isFinite(total)) return Outcome.RESISTED;
        int live = 0;
        for (CompoundTag inst : instances(target)) {
            if (inst.getLong("End") <= now) continue;
            if (inst.getUUID("Owner").equals(owner)) {
                if (sameCast(inst, origin)) return futurePulses(inst, now) > 0 ? Outcome.APPLIED : Outcome.RESISTED;
                return total > remaining(inst, now) ? Outcome.APPLIED : Outcome.RESISTED;
            }
            live++;
        }
        return live >= MAX_INSTANCES ? Outcome.RESISTED : Outcome.APPLIED;
    }

    public static Outcome apply(ServerPlayer caster, Origin origin, LivingEntity target, ExactValue total, String ink,
                                int window, long now) {
        return apply(caster, origin, target, total, ink, window, now, ExactValue.ZERO);
    }

    static Outcome apply(ServerPlayer caster, Origin origin, LivingEntity target, ExactValue total, String ink,
                         int window, long now, ExactValue armorIgnore) {
        return attach(caster.getUUID(), origin, caster, target, total, ink, window, now, armorIgnore, null);
    }

    /** No cast origin: a fresh state that never merges. {@code caster} may be null (only credit changes). */
    public static Outcome attach(UUID owner, ServerPlayer caster, LivingEntity target, ExactValue total, String ink,
                                 int window, long now) {
        return attach(owner, null, caster, target, total, ink, window, now);
    }

    /** Creates the state and runs pulse 0 now, or merges a later share of the same cast into its remaining pulses. */
    public static Outcome attach(UUID owner, Origin origin, ServerPlayer caster, LivingEntity target, ExactValue total,
                                 String ink, int window, long now) {
        return attach(owner, origin, caster, target, total, ink, window, now, ExactValue.ZERO, null);
    }

    private static Outcome attach(UUID owner, Origin origin, ServerPlayer caster, LivingEntity target, ExactValue total,
                                  String ink, int window, long now, ExactValue armorIgnore, ReworkSchedule.Schedule ramp) {
        if (window <= 0 || window % PULSES != 0) throw new IllegalArgumentException("Erode window must split into four pulses");
        if (origin != null && liveSameCast(target, owner, origin, now)) {
            float share = ReworkWorldAmounts.hp(total);
            if (preview(owner, origin, target, share, now) != Outcome.APPLIED) return Outcome.RESISTED;
            return merge(owner, origin, caster, target, total, now);
        }
        float pulse = ReworkWorldAmounts.hp(total.divide(PULSES));
        if (preview(owner, origin, target, pulse * PULSES, now) != Outcome.APPLIED || !(pulse > 0)) return Outcome.RESISTED;
        ListTag kept = new ListTag();
        for (CompoundTag inst : instances(target))
            if (inst.getLong("End") > now && !inst.getUUID("Owner").equals(owner)) kept.add(inst);
        CompoundTag inst = new CompoundTag();
        inst.putUUID("Owner", owner);
        if (origin != null) { inst.putLong("Intent", origin.intent()); inst.putLong("CastStart", origin.start()); }
        inst.putLong("Start", now);
        inst.putInt("Interval", window / PULSES);
        inst.putLong("End", now + window);
        inst.putFloat("Pulse", pulse);
        // Preserve the legacy equal-pulse representation. Only a ramp needs a frozen per-index table.
        if (ramp != null) {
            for (var part : ramp.pulses())
                inst.putFloat("Pulse" + part.index(), ReworkWorldAmounts.hp(total.multiply(part.withinPackageFactor())));
        }
        inst.putInt("Next", 0);
        inst.putString("Ink", ink);
        if (armorIgnore.signum() > 0) inst.putFloat("ArmorIgnore", ReworkWorldAmounts.hp(armorIgnore));
        kept.add(inst);
        target.getPersistentData().put(KEY, kept);
        tick(target, now, caster);
        return Outcome.APPLIED;
    }

    /** Settle this tick's due pulse at its old amount, then spread the share over the pulses still to come. */
    private static Outcome merge(UUID owner, Origin origin, ServerPlayer caster, LivingEntity target, ExactValue share, long now) {
        tick(target, now, caster);
        ListTag list = target.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag inst = list.getCompound(i);
            if (!inst.hasUUID("Owner") || !inst.getUUID("Owner").equals(owner) || !sameCast(inst, origin)
                    || inst.getLong("End") <= now) continue;
            int left = PULSES - inst.getInt("Next");
            if (left <= 0) return Outcome.RESISTED;
            if (inst.contains("Pulse0", Tag.TAG_FLOAT)) {
                ExactValue rest = ExactValue.ZERO;
                for (int k = inst.getInt("Next"); k < PULSES; k++)
                    rest = rest.add(ReworkWorldAmounts.binary(pulseAmount(inst, k)));
                if (rest.signum() <= 0) return Outcome.RESISTED;
                ExactValue scale = ExactValue.ONE.add(share.divide(rest));
                for (int k = inst.getInt("Next"); k < PULSES; k++) {
                    var amount = ReworkWorldAmounts.binary(pulseAmount(inst, k));
                    inst.putFloat("Pulse" + k, ReworkWorldAmounts.hp(amount.multiply(scale)));
                }
            } else {
                var amount = ReworkWorldAmounts.binary(inst.getFloat("Pulse")).add(share.divide(left));
                inst.putFloat("Pulse", ReworkWorldAmounts.hp(amount));
            }
            return Outcome.APPLIED;
        }
        return Outcome.RESISTED; // The state ended while its due pulse was settled (e.g. the target died).
    }

    public static void tick(LivingEntity target) {
        if (!target.getPersistentData().contains(KEY, Tag.TAG_LIST)) return;
        if (!(target.level() instanceof ServerLevel level) || level.getServer() == null) return;
        tick(target, level.getServer().overworld().getGameTime(), null);
    }

    private static void tick(LivingEntity target, long now, ServerPlayer known) {
        if (!(target.level() instanceof ServerLevel level)) return;
        record Due(CompoundTag state, float amount, int index) {}
        List<Due> due = new ArrayList<>();
        ListTag kept = new ListTag();
        for (CompoundTag inst : instances(target)) {
            int next = inst.getInt("Next");
            while (next < PULSES) {
                long at = inst.getLong("Start") + (long) next * inst.getInt("Interval");
                if (at > now) break;
                if (now - at <= LATE_TOLERANCE_TICKS) due.add(new Due(inst, pulseAmount(inst, next), next));
                next++; // Run or missed: either way this pulse's share is consumed.
            }
            inst.putInt("Next", next);
            if (inst.getLong("End") > now) kept.add(inst);
        }
        if (kept.isEmpty()) target.getPersistentData().remove(KEY);
        else target.getPersistentData().put(KEY, kept);
        for (Due pulse : due) {
            CompoundTag inst = pulse.state();
            if (!target.isAlive() || target.isRemoved()) return;
            UUID owner = inst.getUUID("Owner");
            ServerPlayer caster = known != null && known.getUUID().equals(owner) ? known
                    : level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(owner);
            try {
                float saved = inst.getFloat("ArmorIgnore");
                ExactValue armorIgnore = Float.isFinite(saved) && saved > 0
                        ? ReworkWorldAmounts.binary(Math.min(.25f, saved)) : ExactValue.ZERO;
                String ink = inst.getString("Ink");
                if (target.hurt(ReworkDamageTypes.source(level, caster, ink, armorIgnore), pulse.amount()))
                    ReworkCastFx.erosion(level, target, ink, pulse.index());
            }
            catch (IllegalArgumentException unknownInk) { /* A stale ink id never deals untyped damage. */ }
        }
    }

    /** 1 - 20% while any erode state is live; several instances never multiply the suppression. */
    public static float healFactor(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level) || level.getServer() == null) return 1f;
        long now = level.getServer().overworld().getGameTime();
        // 场内蚀 (batch 3): the field marker and attached 蚀 instances share one 20% suppression; never multiplied.
        if (ReworkFields.suppressing(target, now)) return 1f - HEAL_SUPPRESSION;
        if (!target.getPersistentData().contains(KEY, Tag.TAG_LIST)) return 1f;
        for (CompoundTag inst : instances(target)) if (inst.getLong("End") > now) return 1f - HEAL_SUPPRESSION;
        return 1f;
    }

    public static int instanceCount(LivingEntity target, long now) {
        int n = 0;
        for (CompoundTag inst : instances(target)) if (inst.getLong("End") > now) n++;
        return n;
    }

    private static float pulseAmount(CompoundTag inst, int index) {
        String key = "Pulse" + index;
        return inst.getFloat(inst.contains(key, Tag.TAG_FLOAT) ? key : "Pulse");
    }

    // A target may have just loaded, before tick() gets to discard missed pulses.
    private static float remaining(CompoundTag inst, long now) {
        float total = 0;
        for (int k = inst.getInt("Next"); k < PULSES; k++) {
            long due = inst.getLong("Start") + (long) k * inst.getInt("Interval");
            if (due >= now - LATE_TOLERANCE_TICKS) total += pulseAmount(inst, k);
        }
        return total;
    }

    /** Pulses strictly after {@code now}: the one due on this tick is settled at its old amount before a merge. */
    static int futurePulses(CompoundTag inst, long now) {
        int n = 0;
        for (int k = inst.getInt("Next"); k < PULSES; k++)
            if (inst.getLong("Start") + (long) k * inst.getInt("Interval") > now) n++;
        return n;
    }

    private static boolean sameCast(CompoundTag inst, Origin origin) {
        return origin != null && inst.contains("Intent", Tag.TAG_LONG) && inst.contains("CastStart", Tag.TAG_LONG)
                && inst.getLong("Intent") == origin.intent() && inst.getLong("CastStart") == origin.start();
    }

    private static boolean liveSameCast(LivingEntity target, UUID owner, Origin origin, long now) {
        for (CompoundTag inst : instances(target))
            if (inst.getLong("End") > now && inst.getUUID("Owner").equals(owner) && sameCast(inst, origin)) return true;
        return false;
    }

    private static List<CompoundTag> instances(LivingEntity target) {
        List<CompoundTag> out = new ArrayList<>();
        ListTag list = target.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag inst = list.getCompound(i);
            int next = inst.getInt("Next");
            if (!inst.hasUUID("Owner") || next < 0 || next > PULSES || inst.getInt("Interval") <= 0) continue;
            boolean valid = true;
            for (int k = 0; k < PULSES; k++) {
                float amount = pulseAmount(inst, k);
                if (!Float.isFinite(amount) || amount < 0) { valid = false; break; }
            }
            if (valid) out.add(inst.copy());
        }
        return out;
    }
}
