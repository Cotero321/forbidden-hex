package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Control effects 缚/压/牵/斥 and 削 (2026-11-26, first control batch).
 *
 * <p>R04 state machine: 缚/牵/斥/压 share ONE diminishing-returns family per target, across players, cores, hands
 * and sources. New cast-target permits get 1 / 0.60 / 0.35; the 4th is refused and the target becomes immune for
 * 60 ticks, which bumps controlEpoch and revokes every older permit and active control. An unexpired immunity wins
 * over the 200 tick window reset. windowStart/immuneUntil carry explicit presence flags (tick 0 is a legal start).
 * The state lives in the target's persistent data, so it survives reload and dimension change.
 * A control that could not actually land (no free space, no direction, a stronger slow already present) takes no
 * permit: "无权限、无合法目标、未实际到达的控制不占DR".
 *
 * <p>User decisions 2026-11-26 13:07: 牵 pulls toward the caster; 斥 pushes away from the caster, or along the
 * carrier's flight with 投; Bosses take half strength (not immunity); slow and armor reduction are stored as an
 * absolute end tick on the server overworld clock and re-applied with the remaining time after reload, or cleared
 * when expired. Displacement in progress is not persisted: a reload ends it and missed segments are never caught up.
 *
 * <p>Strength never adds up: one slow slot (shared by 缚 and 压) and one armor slot per target, the stronger
 * instance replaces the weaker one. 削 is not part of the DR family. Targets are always hostile-legal (the
 * executors' relationship gate), so friendly displacement cannot occur in this batch.
 */
public final class ReworkControl {
    public static final String KEY = "ForbiddenHexReworkControl";
    public static final UUID SLOW_ID = UUID.fromString("5f3c1d2e-8a47-4b6e-9c21-7d0e4a6b9f13");
    public static final UUID WEAKEN_ID = UUID.fromString("a2d94e61-3b7c-4f08-8e5a-1c6f2b9d7e40");
    public static final int WINDOW_TICKS = 200, IMMUNE_TICKS = 60;
    private static final double[] FACTORS = {1, .60, .35};
    /** Q3=B: Bosses take half strength, they are not immune. */
    public static final double BOSS_FACTOR = .5;
    /** Displacement is applied in segments of at most this many blocks per server tick, each collision-checked. */
    public static final double STEP_BLOCKS = .5;
    /** 牵 never drags a target into the caster: it stops this far away (horizontal). First-version constant. */
    public static final double PULL_STANDOFF = 1.5;
    public static final double MAX_DISPLACEMENT_PER_TARGET = 4, MAX_DOWNWARD_PER_TARGET = 1.5;
    private static final Vec3 DOWN = new Vec3(0, -1, 0);
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("forge", "bosses"));

    public enum Outcome { APPLIED, RESISTED, IMMUNE }
    public record Permit(UUID target, double factor, int epoch, boolean rejected) {}
    /** One cast's permits. R04 step 1: a cast-target pair registers at most once and never re-acquires. */
    public static final class Permits {
        private final Map<UUID, Permit> byTarget = new HashMap<>();
        public Permit get(UUID target) { return byTarget.get(target); }
    }
    private static final class Move {
        final LivingEntity caster; final boolean pull; final Permit permit; Vec3 dir; double remaining;
        Move(LivingEntity caster, boolean pull, Permit permit, Vec3 dir, double remaining) {
            this.caster = caster; this.pull = pull; this.permit = permit; this.dir = dir; this.remaining = remaining;
        }
    }
    private static final Map<LivingEntity, Move> MOVES = new IdentityHashMap<>();

    static void clearServerState() {
        MOVES.clear();
    }

    private ReworkControl() {}

    public static boolean family(String label) {
        return label.equals(WordKey.BIND.label()) || label.equals(WordKey.PRESS.label())
                || label.equals(WordKey.PULL.label()) || label.equals(WordKey.PUSH.label());
    }
    public static boolean supported(String label) { return family(label) || label.equals(WordKey.WEAKEN.label()); }
    /** Every effect has one component, except 压 which owns exactly two (downward, slow). */
    public static boolean components(ReworkCompiledPlan.Effect effect) {
        int n = effect.output().components().size();
        return n == 1 || n == 2 && effect.word().label().equals(WordKey.PRESS.label());
    }

    public static boolean boss(LivingEntity target) {
        return target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon
                || target instanceof net.minecraft.world.entity.boss.wither.WitherBoss
                || target instanceof com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity
                || target instanceof com.example.akaishi.forbidden.boss.chimera.ChimeraEntity
                || target.getType().is(BOSSES);
    }

    // ---------------- R04 diminishing-returns state ----------------

    /** The target's persisted control compound, attached to its persistent data. */
    static CompoundTag state(LivingEntity target) {
        CompoundTag data = target.getPersistentData();
        if (!data.contains(KEY, 10)) data.put(KEY, new CompoundTag());
        return data.getCompound(KEY);
    }

    /** What {@link #permit} would hand out now, without changing any state. */
    public static Permit preview(Permits permits, LivingEntity target, long now) {
        UUID id = target.getUUID();
        Permit old = permits.byTarget.get(id);
        if (old != null) return old;
        CompoundTag s = target.getPersistentData().getCompound(KEY);
        int epoch = s.getInt("Epoch");
        if (s.getBoolean("HasImmune") && now < s.getLong("ImmuneUntil")) return new Permit(id, 0, epoch, true);
        int count = s.getBoolean("HasImmune") || s.getBoolean("HasWindow") && now - s.getLong("WindowStart") >= WINDOW_TICKS
                ? 0 : s.getInt("Count");
        return count < FACTORS.length ? new Permit(id, FACTORS[count], epoch, false) : new Permit(id, 0, epoch + 1, true);
    }

    /** R04 steps 1-4 for a new legal, executable control submission. */
    public static Permit permit(Permits permits, LivingEntity target, long now) {
        UUID id = target.getUUID();
        Permit old = permits.byTarget.get(id);
        if (old != null) return old;
        CompoundTag s = state(target);
        Permit permit;
        if (s.getBoolean("HasImmune") && now < s.getLong("ImmuneUntil")) {
            permit = new Permit(id, 0, s.getInt("Epoch"), true); // Consumes this cast's eligibility, no DR count.
        } else {
            if (s.getBoolean("HasImmune")) { // Expired immunity: cleared exactly once, together with count/window.
                s.remove("HasImmune"); s.remove("ImmuneUntil"); s.putInt("Count", 0); s.remove("HasWindow"); s.remove("WindowStart");
            } else if (s.getBoolean("HasWindow") && now - s.getLong("WindowStart") >= WINDOW_TICKS) {
                s.putInt("Count", 0); s.remove("HasWindow"); s.remove("WindowStart");
            }
            if (!s.getBoolean("HasWindow")) { s.putBoolean("HasWindow", true); s.putLong("WindowStart", now); }
            int count = s.getInt("Count");
            if (count < FACTORS.length) {
                permit = new Permit(id, FACTORS[count], s.getInt("Epoch"), false);
                s.putInt("Count", count + 1);
            } else {
                int epoch = s.getInt("Epoch") + 1;
                s.putBoolean("HasImmune", true); s.putLong("ImmuneUntil", now + IMMUNE_TICKS); s.putInt("Epoch", epoch);
                s.putInt("Count", 0); s.remove("HasWindow"); s.remove("WindowStart");
                revoke(target);
                permit = new Permit(id, 0, epoch, true);
            }
        }
        permits.byTarget.put(id, permit);
        return permit;
    }

    /** Every later tick/pulse re-checks immunity and epoch; an invalid share is dropped, never refunded. */
    public static boolean valid(LivingEntity target, Permit permit, long now) {
        if (permit == null || permit.rejected()) return false;
        CompoundTag s = target.getPersistentData().getCompound(KEY);
        if (s.getBoolean("HasImmune") && now < s.getLong("ImmuneUntil")) return false;
        return s.getInt("Epoch") == permit.epoch();
    }

    /** Entering immunity stops every active family control on the target. Done displacement is not rolled back. */
    private static void revoke(LivingEntity target) {
        MOVES.remove(target);
        state(target).remove("Slow");
        var speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(SLOW_ID);
    }

    // ---------------- application ----------------

    /** Planned per-target quantities for one share at a given DR factor. */
    private record Plan(double strength, int ticks, double down, double blocks, Vec3 dir, double firstStep) {}

    /**
     * Applies one committed control share. {@code share} is the reserved amount in the effect's primary unit;
     * {@code flight} is the carrier's normalized flight direction for 投, or null for 附.
     */
    public static Outcome apply(ServerPlayer caster, ReworkCompiledPlan.Effect effect, LivingEntity target, ExactValue share,
                                Vec3 flight, Permits permits, long now) {
        String label = effect.word().label();
        var output = effect.output();
        ExactValue ledger = output.ledgerBudget();
        if (ledger.signum() <= 0 || share.signum() <= 0) return Outcome.RESISTED;
        int capacity = effect.spatial().targetCapacity();
        // Fraction of one target's planned allocation that this share represents (never more than one).
        double perTarget = Math.min(1, number(share.multiply(capacity).divide(ledger)));
        double boss = boss(target) ? BOSS_FACTOR : 1;
        if (label.equals(WordKey.WEAKEN.label())) {
            double points = number(output.parameters().get("planned_armor_points_per_target")) * boss;
            int ticks = (int) Math.floor(output.finalDurationTicks() * perTarget);
            return weaken(target, caster.getUUID(), points, ticks, now) ? Outcome.APPLIED : Outcome.RESISTED;
        }
        if (!family(label)) return Outcome.RESISTED;
        double downUsable = 0, slowUsable = 0;
        for (var c : output.components()) {
            if (c.id().equals("downward")) downUsable = number(c.usable());
            if (c.id().equals("slow")) slowUsable = number(c.usable());
        }
        double strength = label.equals(WordKey.BIND.label()) ? number(output.parameters().get("planned_strength_ratio")) * boss
                : label.equals(WordKey.PRESS.label()) && output.finalDurationTicks() > 0
                ? Math.min(.35, slowUsable / capacity / output.finalDurationTicks()) * boss : 0;
        double fraction = number(share.divide(ledger));
        Permit preview = preview(permits, target, now);
        // Feasibility uses the factor the permit would carry; a refused 4th submission is checked at full strength.
        Plan dry = plan(caster, label, target, output.finalDurationTicks(), perTarget, fraction, downUsable, strength, boss,
                share, flight, preview.rejected() ? 1 : preview.factor());
        if (!lands(target, label, dry, now)) return Outcome.RESISTED; // Did not arrive: no DR is taken.
        Permit permit = permit(permits, target, now);
        if (!valid(target, permit, now)) return Outcome.IMMUNE;
        Plan p = plan(caster, label, target, output.finalDurationTicks(), perTarget, fraction, downUsable, strength, boss,
                share, flight, permit.factor());
        if (label.equals(WordKey.BIND.label()))
            return slow(target, caster.getUUID(), p.strength(), p.ticks(), now) ? Outcome.APPLIED : Outcome.RESISTED;
        if (label.equals(WordKey.PRESS.label())) {
            boolean slowed = slow(target, caster.getUUID(), p.strength(), p.ticks(), now);
            double moved = p.down() > 0 ? displace(target, DOWN, p.down()) : 0;
            return slowed || moved > 0 ? Outcome.APPLIED : Outcome.RESISTED;
        }
        if (p.dir() == null || !(p.blocks() > 0)) return Outcome.RESISTED;
        Move move = new Move(caster, label.equals(WordKey.PULL.label()), permit, p.dir(), p.blocks());
        MOVES.put(target, move);
        return step(target, move, now) > 0 ? Outcome.APPLIED : Outcome.RESISTED;
    }

    private static Plan plan(ServerPlayer caster, String label, LivingEntity target, int finalTicks, double perTarget,
                             double fraction, double downUsable, double strength, double boss, ExactValue share,
                             Vec3 flight, double dr) {
        double resist = 1 - clamp01(target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        int ticks = (int) Math.floor(finalTicks * perTarget * dr);
        if (label.equals(WordKey.BIND.label())) return new Plan(strength, ticks, 0, 0, null, 0);
        if (label.equals(WordKey.PRESS.label()))
            return new Plan(strength, ticks, Math.min(MAX_DOWNWARD_PER_TARGET, downUsable * fraction * dr * boss * resist), 0, null, 0);
        boolean pull = label.equals(WordKey.PULL.label());
        double blocks = Math.min(MAX_DISPLACEMENT_PER_TARGET, number(share) * dr * boss * resist);
        Vec3 dir;
        if (pull) dir = flat(caster.position().subtract(target.position()));
        else dir = flight != null && flat(flight) != null ? flat(flight) : flat(target.position().subtract(caster.position()));
        double first = Math.min(STEP_BLOCKS, blocks);
        if (pull) first = Math.min(first, gap(caster, target));
        return new Plan(0, 0, 0, blocks, dir, first);
    }

    /** Dry run: would this plan change anything on the target right now? */
    private static boolean lands(LivingEntity target, String label, Plan p, long now) {
        if (label.equals(WordKey.BIND.label())) return canSlow(target, p.strength(), p.ticks(), now);
        if (label.equals(WordKey.PRESS.label()))
            return canSlow(target, p.strength(), p.ticks(), now) || p.down() > 0 && free(target, DOWN, p.down()) > 0;
        return p.dir() != null && p.blocks() > 0 && p.firstStep() > 1e-6 && free(target, p.dir(), p.firstStep()) > 0;
    }

    private static boolean canSlow(LivingEntity target, double strength, int ticks, long now) {
        if (target.getAttribute(Attributes.MOVEMENT_SPEED) == null || !(strength > 0) || ticks < 1) return false;
        CompoundTag s = target.getPersistentData().getCompound(KEY);
        if (!s.contains("Slow", 10)) return true;
        CompoundTag cur = s.getCompound("Slow");
        return cur.getLong("End") <= now || cur.getDouble("Strength") < strength
                || cur.getDouble("Strength") == strength && now + ticks > cur.getLong("End");
    }

    /** Shared slow slot: the stronger slow replaces the weaker one; equal strength keeps the later end. */
    public static boolean slow(LivingEntity target, UUID owner, double strength, int ticks, long now) {
        var speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || !(strength > 0) || ticks < 1) return false;
        CompoundTag s = state(target);
        long end = now + ticks;
        if (s.contains("Slow", 10)) {
            CompoundTag cur = s.getCompound("Slow");
            if (cur.getLong("End") > now) {
                double old = cur.getDouble("Strength");
                if (old > strength) return false;
                if (old == strength) end = Math.max(end, cur.getLong("End"));
            }
        }
        CompoundTag slot = new CompoundTag();
        slot.putDouble("Strength", strength); slot.putLong("End", end); slot.putUUID("Owner", owner);
        s.put("Slow", slot);
        speed.removeModifier(SLOW_ID);
        speed.addTransientModifier(new AttributeModifier(SLOW_ID, "forbidden_hex rework control slow", -strength, AttributeModifier.Operation.MULTIPLY_TOTAL));
        return true;
    }

    /** 削: flat armor reduction, at most 50% of the target's armor without this modifier, never negative. */
    public static boolean weaken(LivingEntity target, UUID owner, double points, int ticks, long now) {
        var armor = target.getAttribute(Attributes.ARMOR);
        if (armor == null || !(points > 0) || ticks < 1) return false;
        double cap = .5 * originalArmor(target);
        double applied = Math.min(points, cap);
        if (!(applied > 0)) return false;
        CompoundTag s = state(target);
        long end = now + ticks;
        if (s.contains("Weaken", 10)) {
            CompoundTag cur = s.getCompound("Weaken");
            if (cur.getLong("End") > now) {
                double old = cur.getDouble("Points");
                if (old > applied) return false;
                if (old == applied) end = Math.max(end, cur.getLong("End"));
            }
        }
        CompoundTag slot = new CompoundTag();
        slot.putDouble("Points", applied); slot.putLong("End", end); slot.putUUID("Owner", owner);
        s.put("Weaken", slot);
        armor.removeModifier(WEAKEN_ID);
        armor.addTransientModifier(new AttributeModifier(WEAKEN_ID, "forbidden_hex rework weaken", -applied, AttributeModifier.Operation.ADDITION));
        return true;
    }

    static double originalArmor(LivingEntity target) {
        var armor = target.getAttribute(Attributes.ARMOR);
        if (armor == null) return 0;
        if (armor.getModifier(WEAKEN_ID) == null) return armor.getValue();
        double base = armor.getBaseValue();
        for (var modifier : armor.getModifiers(AttributeModifier.Operation.ADDITION))
            if (!modifier.getId().equals(WEAKEN_ID)) base += modifier.getAmount();
        double value = base;
        for (var modifier : armor.getModifiers(AttributeModifier.Operation.MULTIPLY_BASE))
            value += base * modifier.getAmount();
        for (var modifier : armor.getModifiers(AttributeModifier.Operation.MULTIPLY_TOTAL))
            value *= 1 + modifier.getAmount();
        return armor.getAttribute().sanitizeValue(value);
    }

    // ---------------- per-entity tick (expiry, reload re-apply, displacement) ----------------

    /** Called from the target's own server tick. */
    public static void tick(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level) || level.getServer() == null) return;
        Move move = MOVES.get(target);
        boolean persisted = target.getPersistentData().contains(KEY, 10);
        if (move == null && !persisted) return;
        long now = level.getServer().overworld().getGameTime();
        if (persisted) {
            CompoundTag s = target.getPersistentData().getCompound(KEY);
            restore(target, s, "Slow", "Strength", Attributes.MOVEMENT_SPEED, SLOW_ID, AttributeModifier.Operation.MULTIPLY_TOTAL, now);
            restore(target, s, "Weaken", "Points", Attributes.ARMOR, WEAKEN_ID, AttributeModifier.Operation.ADDITION, now);
        }
        if (move != null) {
            if (target.isRemoved() || !target.isAlive()) { MOVES.remove(target); return; }
            step(target, move, now);
        }
    }

    /** Expired slot: clear it. Live slot whose transient modifier is missing (reload, rejoin): re-apply it. */
    private static void restore(LivingEntity target, CompoundTag s, String slotKey, String amountKey,
                                net.minecraft.world.entity.ai.attributes.Attribute attribute, UUID id,
                                AttributeModifier.Operation op, long now) {
        var instance = target.getAttribute(attribute);
        if (!s.contains(slotKey, 10)) return;
        CompoundTag slot = s.getCompound(slotKey);
        if (slot.getLong("End") <= now) {
            s.remove(slotKey);
            if (instance != null) instance.removeModifier(id);
            return;
        }
        if (instance == null || instance.getModifier(id) != null) return;
        double amount = slot.getDouble(amountKey);
        if (slotKey.equals("Weaken")) amount = Math.min(amount, .5 * originalArmor(target));
        if (!(amount > 0)) { s.remove(slotKey); return; }
        String name = slotKey.equals("Slow") ? "forbidden_hex rework control slow" : "forbidden_hex rework weaken";
        instance.addTransientModifier(new AttributeModifier(id, name, -amount, op));
    }

    /** One collision-checked segment. Returns blocks moved; a wall, immunity or epoch change ends the move. */
    private static double step(LivingEntity target, Move move, long now) {
        if (!valid(target, move.permit, now)) { MOVES.remove(target); return 0; }
        double want = Math.min(STEP_BLOCKS, move.remaining);
        if (move.pull) {
            LivingEntity caster = move.caster;
            if (caster.isRemoved() || caster.level() != target.level()) { MOVES.remove(target); return 0; }
            double gap = gap(caster, target);
            Vec3 dir = flat(caster.position().subtract(target.position()));
            if (dir == null || gap <= 1e-6) { MOVES.remove(target); return 0; }
            move.dir = dir;
            want = Math.min(want, gap);
        }
        double moved = displace(target, move.dir, want);
        move.remaining -= want;
        if (moved + 1e-6 < want || move.remaining <= 1e-6) MOVES.remove(target); // Wall: the rest is discarded.
        return moved;
    }

    private static double gap(LivingEntity caster, LivingEntity target) {
        Vec3 d = caster.position().subtract(target.position());
        return Math.sqrt(d.x * d.x + d.z * d.z) - PULL_STANDOFF;
    }

    /** How far the target could move along {@code dir}, up to {@code distance}, in 1/16 block probes through free space. */
    static double free(LivingEntity target, Vec3 dir, double distance) {
        var level = target.level();
        AABB box = target.getBoundingBox();
        double moved = 0, probe = 1 / 16.0;
        while (moved + 1e-9 < distance) {
            double next = Math.min(distance, moved + probe);
            AABB shifted = box.move(dir.scale(next));
            if (!level.isLoaded(BlockPos.containing(shifted.getCenter())) || !level.noCollision(target, shifted)) break;
            moved = next;
        }
        return moved;
    }

    /** Moves the target along {@code dir} by up to {@code distance}, only through free space. */
    static double displace(LivingEntity target, Vec3 dir, double distance) {
        double moved = free(target, dir, distance);
        if (moved <= 0) return 0;
        Vec3 to = target.position().add(dir.scale(moved));
        target.teleportTo(to.x, to.y, to.z);
        return moved;
    }

    /** Entity left the level: in-flight displacement ends. Persisted DR/slot state stays with the entity. */
    public static void forget(LivingEntity target) { MOVES.remove(target); }

    public static boolean moving(LivingEntity target) { return MOVES.containsKey(target); }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-10 ? null : f.normalize();
    }
    private static double number(ExactValue v) {
        if (v == null) return 0;
        return new java.math.BigDecimal(v.numerator()).divide(new java.math.BigDecimal(v.denominator()), java.math.MathContext.DECIMAL64).doubleValue();
    }
    private static double clamp01(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
}