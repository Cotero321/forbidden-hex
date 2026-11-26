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
 * 蚀 on 投, single target (2026-11-26). Matrix row "单体投+蚀": the contact commits the whole frozen B once and attaches
 * ONE erode state; it deals B/4 at t=0/20/40/60 (window/4 steps, 续 doubles the window) and lives for the window.
 * While live it suppresses healing by 20%, never multiplied by further layers. Instances (组合边界 §143): one per
 * caster per target, replaced only by a larger remaining amount (consumed parts are never refunded, a weaker one does
 * not refresh a stronger one); different casters may each keep one, at most 3 per target, the 4th is resisted.
 * Persistence (matrix 144): absolute start/end ticks, owner, ink, per-pulse amount and next pulse index are stored on
 * the target. Pulses missed while unloaded are skipped and consumed, never caught up or moved to later pulses.
 */
public final class ReworkErode {
    public static final String KEY = "ForbiddenHexReworkErode";
    public static final int PULSES = 4, MAX_INSTANCES = 3;
    public static final float HEAL_SUPPRESSION = .20f;
    /** A pulse may run on its own tick or one tick late (dimension tick order); later than that it was missed. */
    static final int LATE_TOLERANCE_TICKS = 1;
    public enum Outcome { APPLIED, RESISTED }
    private ReworkErode() {}

    /** Side-effect free admission, evaluated before the contact node is reserved. */
    public static Outcome preview(UUID owner, LivingEntity target, float total, long now) {
        if (!(total > 0) || !Float.isFinite(total)) return Outcome.RESISTED;
        int live = 0;
        for (CompoundTag inst : instances(target)) {
            if (inst.getLong("End") <= now) continue;
            if (inst.getUUID("Owner").equals(owner)) return total > remaining(inst) ? Outcome.APPLIED : Outcome.RESISTED;
            live++;
        }
        return live >= MAX_INSTANCES ? Outcome.RESISTED : Outcome.APPLIED;
    }

    public static Outcome apply(ServerPlayer caster, LivingEntity target, ExactValue total, String ink, int window, long now) {
        return attach(caster.getUUID(), caster, target, total, ink, window, now);
    }

    /** Creates the state and runs pulse 0 now. {@code caster} may be null (only credit changes). */
    public static Outcome attach(UUID owner, ServerPlayer caster, LivingEntity target, ExactValue total, String ink,
                                 int window, long now) {
        if (window <= 0 || window % PULSES != 0) throw new IllegalArgumentException("Erode window must split into four pulses");
        float pulse = ReworkWorldAmounts.hp(total.divide(PULSES));
        if (preview(owner, target, pulse * PULSES, now) != Outcome.APPLIED || !(pulse > 0)) return Outcome.RESISTED;
        ListTag kept = new ListTag();
        for (CompoundTag inst : instances(target))
            if (inst.getLong("End") > now && !inst.getUUID("Owner").equals(owner)) kept.add(inst);
        CompoundTag inst = new CompoundTag();
        inst.putUUID("Owner", owner);
        inst.putLong("Start", now);
        inst.putInt("Interval", window / PULSES);
        inst.putLong("End", now + window);
        inst.putFloat("Pulse", pulse);
        inst.putInt("Next", 0);
        inst.putString("Ink", ink);
        kept.add(inst);
        target.getPersistentData().put(KEY, kept);
        tick(target, now, caster);
        return Outcome.APPLIED;
    }

    public static void tick(LivingEntity target) {
        if (!target.getPersistentData().contains(KEY, Tag.TAG_LIST)) return;
        if (!(target.level() instanceof ServerLevel level) || level.getServer() == null) return;
        tick(target, level.getServer().overworld().getGameTime(), null);
    }

    private static void tick(LivingEntity target, long now, ServerPlayer known) {
        if (!(target.level() instanceof ServerLevel level)) return;
        List<CompoundTag> due = new ArrayList<>();
        ListTag kept = new ListTag();
        for (CompoundTag inst : instances(target)) {
            int next = inst.getInt("Next");
            while (next < PULSES) {
                long at = inst.getLong("Start") + (long) next * inst.getInt("Interval");
                if (at > now) break;
                if (now - at <= LATE_TOLERANCE_TICKS) due.add(inst);
                next++; // Run or missed: either way this pulse's share is consumed.
            }
            inst.putInt("Next", next);
            if (inst.getLong("End") > now) kept.add(inst);
        }
        if (kept.isEmpty()) target.getPersistentData().remove(KEY);
        else target.getPersistentData().put(KEY, kept);
        for (CompoundTag inst : due) {
            if (!target.isAlive() || target.isRemoved()) return;
            UUID owner = inst.getUUID("Owner");
            ServerPlayer caster = known != null && known.getUUID().equals(owner) ? known
                    : level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(owner);
            try { target.hurt(ReworkDamageTypes.source(level, caster, inst.getString("Ink")), inst.getFloat("Pulse")); }
            catch (IllegalArgumentException unknownInk) { /* A stale ink id never deals untyped damage. */ }
        }
    }

    /** 1 - 20% while any erode state is live; several instances never multiply the suppression. */
    public static float healFactor(LivingEntity target) {
        if (!target.getPersistentData().contains(KEY, Tag.TAG_LIST)) return 1f;
        if (!(target.level() instanceof ServerLevel level) || level.getServer() == null) return 1f;
        long now = level.getServer().overworld().getGameTime();
        for (CompoundTag inst : instances(target)) if (inst.getLong("End") > now) return 1f - HEAL_SUPPRESSION;
        return 1f;
    }

    public static int instanceCount(LivingEntity target, long now) {
        int n = 0;
        for (CompoundTag inst : instances(target)) if (inst.getLong("End") > now) n++;
        return n;
    }

    static float remaining(CompoundTag inst) { return inst.getFloat("Pulse") * Math.max(0, PULSES - inst.getInt("Next")); }

    private static List<CompoundTag> instances(LivingEntity target) {
        List<CompoundTag> out = new ArrayList<>();
        ListTag list = target.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag inst = list.getCompound(i);
            if (inst.hasUUID("Owner")) out.add(inst.copy());
        }
        return out;
    }
}