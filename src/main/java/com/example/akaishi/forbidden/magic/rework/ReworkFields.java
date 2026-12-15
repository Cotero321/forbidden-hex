package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkSchedule.Anchor;
import com.example.akaishi.forbidden.magic.rework.ReworkSchedule.Topology;
import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 旋/涛/雨 (batch 3, 2026-11-27, Q1=A/Q2=A/Q3=A): prepaid field carriers for 击/蚀/愈/汲/缚.
 * The whole B is bought at the ready tick and handed to a released carrier (as 延/坠); the caster is then free.
 * <ul>
 * <li>旋: every frozen pulse re-selects inside the cylinder (radius, height 3, anchor LOS, nearest first, at most C,
 *     你 = 1) and splits that pulse's own share; an empty pulse's share is discarded, never lent to a later one.</li>
 * <li>雨 (Q3=A): centre + five points on a 1.4 ring, rotated by the frozen facing; drop k uses point k%6, starts at most
 *     maximumDropHeight above the anchor (cut by a ceiling, clearance below 1 block misses), falls 0.5/tick and settles
 *     on the first legal body or the ground: legal bodies within 0.75 split that drop's B/n.</li>
 * <li>涛 (Q2=A): a ground-following band (half width = radius, height 2) advancing along the frozen facing at the
 *     compiled speed (疾/滞), at most min(travelDistance, speed x window); each legal body is touched once for B/C.</li>
 * </ul>
 * 缚 (R03): each body's slice is min(share, 0.65 x slice ticks), strength = that / slice x Boss x DR, one DR permit per
 * body per field; a weaker slice never replaces a stronger one; leaving the 旋 ends this field's slice.
 * 蚀: each share is direct damage plus 20% heal suppression until the next pulse / slice end (no ReworkErode state).
 * 汲: hurt, then the caster restores from the life actually lost under the one per-session cap.
 * Server-only; no packet/command endpoint.
 */
final class ReworkFields {
    static final Set<String> EFFECTS = Set.of(WordKey.STRIKE.label(), WordKey.ERODE.label(), WordKey.HEAL.label(),
            WordKey.SIPHON.label(), WordKey.BIND.label());
    /** 场内蚀: overworld game time until which this body's healing is suppressed (never multiplied with ReworkErode). */
    static final String SUPPRESS_KEY = "ForbiddenHexReworkFieldErode";
    static final double RAIN_RING = 1.4, RAIN_REACH = .75, RAIN_MIN_CLEARANCE = 1;
    static final double WAVE_DEPTH = .5, WAVE_HEIGHT = 2;
    private static final double LIFT = .1;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private ReworkFields() {}

    static boolean field(ReworkCompiledPlan plan) {
        if (plan.effects().size() != 1) return false;
        var footprint = plan.effects().get(0).spatial().footprint();
        return footprint == Footprint.VORTEX || footprint == Footprint.WAVE || footprint == Footprint.RAIN;
    }

    static boolean rampedField(ReworkCompiledPlan plan) {
        if (!field(plan)) return false;
        var schedule = plan.effects().get(0).schedule();
        return schedule.rampBound() && (schedule.topology() == Topology.VORTEX || schedule.topology() == Topology.RAIN);
    }

    /** Field plans this executor runs completely; everything else is refused before payment. */
    static boolean supported(ReworkCompiledPlan plan) {
        if (!field(plan) || plan.price().packages().size() != 1) return false;
        var effect = plan.effects().get(0);
        if (!EFFECTS.contains(effect.word().label())) return false;
        var footprint = effect.spatial().footprint();
        // 疾/滞 only change the 涛 advance; on 旋/雨 they would buy nothing, so they are refused before payment.
        if (footprint != Footprint.WAVE && (has(plan, WordKey.HASTE) || has(plan, WordKey.LINGER))) return false;
        var s = effect.schedule();
        int window = s.windowTicks();
        boolean table = switch (footprint) {
            case VORTEX -> s.topology() == Topology.VORTEX && s.pulses().size() == window / 10;
            case RAIN -> s.topology() == Topology.RAIN && s.pulses().size() == window / 10;
            default -> s.pulses().size() == 1 && (s.topology() == Topology.ONCE || s.topology() == Topology.STATE_ONCE);
        };
        // The carrier bound is checked here so an over-long field is refused before payment, never thrown at launch.
        return table && window >= 10 && lifetime(plan) <= ReworkCastSessions.MAX_CARRIER_TICKS
                && effect.stage() == 0 && effect.spatial().branches() == 1
                && effect.spatial().radius().signum() > 0
                && s.anchor() == Anchor.CAST_COMMIT && s.startOffsetTicks() == 0 // 延+场 is refused (no shifted field).
                && effect.impactBudgetShare().signum() == 0 && effect.output().components().size() == 1
                && (footprint != Footprint.WAVE || effect.spatial().speed().signum() > 0);
    }

    /**
     * Frozen carrier lifetime. Contacts are legal while now < start + lifetime, so 旋/涛 need exactly the window
     * (last pulse/advance at start+window-1). 雨's last drop leaves at window-10 and may fall from max above to max
     * below the anchor, plus two settle ticks.
     */
    static long lifetime(ReworkCompiledPlan plan) {
        var effect = plan.effects().get(0);
        long window = effect.schedule().windowTicks();
        if (effect.spatial().footprint() == Footprint.RAIN) {
            var drop = effect.spatial().dimensions().get("maximumDropHeight");
            double max = drop == null ? 4 : ReworkWorldAmounts.hp(drop);
            return window + (long) Math.ceil(2 * max / ReworkPlacements.FALL_SPEED) + 2L;
        }
        return window;
    }

    // ---------------- carrier state ----------------

    private static final class Drop {
        final int pulse; final double floor; Vec3 at;
        Drop(int pulse, Vec3 at, double floor) { this.pulse = pulse; this.at = at; this.floor = floor; }
    }

    static final class State {
        final ServerPlayer caster; final ReworkCompiledPlan plan; final ReworkCompiledPlan.Effect effect;
        final Vec3 anchor; final BlockPos support; final Vec3 facing;
        /** 附旋: the attached body the field follows; null for every 置 field. */
        final LivingEntity follow;
        final ReworkCastSessions.Released carrier; final ReworkCastFx.Stream fx;
        final long start, end; final boolean single; final double travelMax;
        final ReworkControl.Permits permits = new ReworkControl.Permits();
        /** 缚: this field's live slice end per body (the 旋 leave rule). */
        final Map<UUID, Long> slices = new HashMap<>();
        final Set<UUID> waved = new HashSet<>();
        final List<Drop> drops = new ArrayList<>();
        int nextPulse, landed, waveHits; ExactValue spent = ExactValue.ZERO; float healed;
        Vec3 front; double travelled;
        private State(ServerPlayer caster, ReworkCompiledPlan plan, Vec3 anchor, BlockPos support, Vec3 facing,
                      LivingEntity follow, ReworkCastSessions.Released carrier, ReworkCastFx.Stream fx) {
            this.caster = caster; this.plan = plan; this.effect = plan.effects().get(0);
            this.anchor = anchor; this.support = support; this.follow = follow;
            this.facing = facing == null || facing.horizontalDistanceSqr() < 1e-12 ? new Vec3(0, 0, 1)
                    : new Vec3(facing.x, 0, facing.z).normalize();
            this.carrier = carrier; this.fx = fx;
            this.start = carrier.start(); this.end = carrier.start() + effect.schedule().windowTicks();
            this.single = plan.syntax().single();
            if (effect.spatial().footprint() == Footprint.WAVE) {
                var distance = effect.spatial().dimensions().get("travelDistance");
                double speed = ReworkWorldAmounts.hp(effect.spatial().speed());
                // Conservative reading: 滞 does not lengthen the window, so a slow wave stops short unless 续 doubles it.
                travelMax = Math.min(distance == null ? 8 : ReworkWorldAmounts.hp(distance), speed * effect.schedule().windowTicks());
            } else travelMax = 0;
        }
        /** Current anchor; null once a followed body is gone, left the level or sits in an unloaded chunk. */
        Vec3 anchor() {
            if (follow == null) return anchor;
            if (!follow.isAlive() || follow.isRemoved() || follow.level() != caster.level()
                    || !caster.serverLevel().hasChunkAt(follow.blockPosition())) return null;
            return follow.position();
        }
        ReworkPlacements.Result result() {
            return new ReworkPlacements.Result(spent.signum() > 0 ? ReworkPlacements.Status.APPLIED : ReworkPlacements.Status.EMPTY,
                    landed, spent);
        }
        public ExactValue spent() { return spent; }
        public int landed() { return landed; }
    }

    static State open(ServerPlayer caster, ReworkCompiledPlan plan, Vec3 anchor, BlockPos support, Vec3 facing,
                      LivingEntity follow, ReworkCastSessions.Released carrier, ReworkCastFx.Stream fx) {
        return new State(caster, plan, anchor, support, facing, follow, carrier, fx);
    }

    /** One owner tick; false once the field has nothing left to do (the caller then finishes the carrier). */
    static boolean tick(State f, ReworkCastSessions engine, long now) {
        if (f.carrier.closed()) return false;
        Vec3 anchor = f.anchor();
        if (anchor == null) return false; // 附旋: the attached body is gone; the unspent budget is discarded.
        var footprint = f.effect.spatial().footprint();
        // 置旋/置雨 stand on the frozen anchor block; 涛 leaves it on its first tick and follows the ground.
        if (f.follow == null && footprint != Footprint.WAVE && !ReworkPlacements.anchorStillValid(f.caster, f.support)) return false;
        return switch (footprint) {
            case VORTEX -> vortex(f, engine, anchor, now);
            case RAIN -> rain(f, engine, anchor, now);
            default -> wave(f, engine, now);
        };
    }

    // ---------------- 旋 ----------------

    private static boolean vortex(State f, ReworkCastSessions engine, Vec3 anchor, long now) {
        if (bind(f)) leave(f, anchor, now);
        int k = due(f, now);
        if (k >= 0) {
            if (f.follow == null || !f.follow.isInvisible() && !ReworkStealth.hiddenBySupportedConcealment(f.follow))
                f.fx.emit(ReworkCastFx.Phase.PULSE, anchor, f.follow == null ? -1 : f.follow.getId(), 1f, (short) k);
            var pulse = f.effect.schedule().pulses().get(k);
            int slice = (int) Math.max(1, Math.min(pulse.localWindowTicks(), f.end - now));
            var shares = ReworkPlacements.select(f.caster, anchor, f.effect, pulseShare(f, k), f.single, f.facing, null, f.carrier);
            for (var share : shares) settle(f, engine, k, share.target(), share.amount(), slice, now);
        }
        return now + 1 < f.end;
    }

    /** 缚 in 旋: a body that left the cylinder (or the level) loses this field's still-running slice. */
    private static void leave(State f, Vec3 anchor, long now) {
        if (f.slices.isEmpty()) return;
        ServerLevel level = f.caster.serverLevel();
        double r = ReworkWorldAmounts.hp(f.effect.spatial().radius());
        double h = ReworkWorldAmounts.hp(f.effect.spatial().dimensions().get("height"));
        for (var it = f.slices.entrySet().iterator(); it.hasNext();) {
            var e = it.next();
            if (e.getValue() <= now) { it.remove(); continue; }
            if (!(level.getEntity(e.getKey()) instanceof LivingEntity body)) { it.remove(); continue; }
            if (inside(body.getBoundingBox(), anchor, r, h)) continue;
            endSlice(body, f.caster.getUUID(), e.getValue());
            it.remove();
        }
    }

    private static boolean inside(AABB box, Vec3 base, double r, double h) {
        if (box.maxY < base.y || box.minY > base.y + h) return false;
        double nx = clamp(base.x, box.minX, box.maxX) - base.x, nz = clamp(base.z, box.minZ, box.maxZ) - base.z;
        return Math.sqrt(nx * nx + nz * nz) <= r;
    }

    // ---------------- 雨 ----------------

    private static boolean rain(State f, ReworkCastSessions engine, Vec3 anchor, long now) {
        ServerLevel level = f.caster.serverLevel();
        int k = due(f, now);
        if (k >= 0) {
            Vec3 point = rainPoint(f, anchor, k);
            double max = ReworkWorldAmounts.hp(f.effect.spatial().dimensions().get("maximumDropHeight"));
            BlockPos column = BlockPos.containing(point.x, point.y + LIFT, point.z);
            double clear = level.hasChunkAt(column) && !collides(level, column)
                    ? ReworkPlacements.reach(level, f.caster, point.add(0, LIFT, 0), UP, max) : 0;
            if (clear >= RAIN_MIN_CLEARANCE) {
                Vec3 top = point.add(0, Math.min(max, clear - ReworkPlacements.FALL_MARGIN), 0);
                f.drops.add(new Drop(k, top, anchor.y - max));
                // The warning marks support in this one clear column, never an assumed hit.
                // An intervening body or a changed block can still stop the actual fall sooner.
                Vec3 bottom = new Vec3(top.x, anchor.y - max, top.z);
                var support = level.clip(new ClipContext(top, bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, f.caster));
                Vec3 warning = support.getType() == HitResult.Type.BLOCK ? support.getLocation() : top;
                f.fx.emitFrom(warning, ReworkCastFx.Phase.PULSE, top, ReworkCastFx.FIELD_GEOMETRY, 0f, (short) k);
            } else f.fx.emit(ReworkCastFx.Phase.RESISTED, point, -1, 0f, (short) k); // Ceiling/wall: the drop misses.
        }
        for (var it = f.drops.iterator(); it.hasNext();) {
            Drop d = it.next();
            Vec3 from = d.at, to = new Vec3(from.x, Math.max(d.floor, from.y - ReworkPlacements.FALL_SPEED), from.z);
            if (!level.hasChunkAt(BlockPos.containing(to))) { it.remove(); continue; }
            var block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, f.caster));
            Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
            LivingEntity struck = null; double best = Double.MAX_VALUE;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(.25),
                    x -> x != f.caster && !x.isSpectator())) {
                if (!ReworkProjectiles.legal(f.caster, f.effect, e)) continue;
                double gap = from.y - Math.min(from.y, e.getBoundingBox().maxY);
                if (gap < best) { best = gap; struck = e; }
            }
            if (struck != null || block.getType() != HitResult.Type.MISS) {
                it.remove();
                Vec3 contact = struck != null ? new Vec3(from.x, clamp(struck.getBoundingBox().maxY, end.y, from.y), from.z) : end;
                f.fx.trace(from, contact, d.pulse);
                land(f, engine, d.pulse, contact, now);
            } else if (to.y <= d.floor + 1e-9) { // Fell the whole margin below the anchor without landing: missed.
                it.remove();
                f.fx.trace(from, end, d.pulse);
                f.fx.emit(ReworkCastFx.Phase.RESISTED, end, -1, 0f, (short) d.pulse);
            } else {
                f.fx.trace(from, end, d.pulse);
                d.at = end;
            }
        }
        return f.nextPulse < f.effect.schedule().pulses().size() || !f.drops.isEmpty();
    }

    /** Q3=A: drop k uses point k%6 of the frozen pattern (centre, then five points on the ring along the facing). */
    static Vec3 rainPoint(State f, Vec3 anchor, int k) {
        int i = k % 6;
        if (i == 0) return anchor;
        double angle = 2 * Math.PI * (i - 1) / 5;
        Vec3 l = new Vec3(-f.facing.z, 0, f.facing.x);
        double ring = RAIN_RING * rainScale(f);
        Vec3 offset = f.facing.scale(Math.cos(angle) * ring).add(l.scale(Math.sin(angle) * ring));
        return anchor.add(offset);
    }

    // Preserve the six-point pattern at radius 2 and scale the complete footprint with the bought radius.
    private static double rainScale(State f) {
        return ReworkWorldAmounts.hp(f.effect.spatial().radius()) / 2.0;
    }

    private static void land(State f, ReworkCastSessions engine, int k, Vec3 at, long now) {
        f.fx.emit(ReworkCastFx.Phase.PULSE, at, -1, 1f, (short) k);
        record Near(LivingEntity body, double distance) {}
        List<Near> near = new ArrayList<>();
        double reach = RAIN_REACH * rainScale(f);
        for (LivingEntity e : f.caster.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach),
                x -> x != f.caster && !x.isSpectator())) {
            AABB box = e.getBoundingBox();
            double dx = clamp(at.x, box.minX, box.maxX) - at.x, dy = clamp(at.y, box.minY, box.maxY) - at.y,
                    dz = clamp(at.z, box.minZ, box.maxZ) - at.z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d <= reach && ReworkProjectiles.legal(f.caster, f.effect, e)) near.add(new Near(e, d));
        }
        near.sort(Comparator.comparingDouble(Near::distance).thenComparing(n -> n.body().getUUID()));
        int cap = f.single ? 1 : f.effect.spatial().targetCapacity();
        near = f.carrier.eligibleTargets(near, cap, n -> n.body().getUUID());
        if (near.isEmpty()) { f.fx.emit(ReworkCastFx.Phase.RESISTED, at, -1, 0f, (short) k); return; } // Share discarded.
        ExactValue each = pulseShare(f, k).divide(near.size());
        int slice = (int) Math.max(1, Math.min(SpellReworkMath.CONTROL_SLICE_TICKS, f.end - now));
        for (var n : near) settle(f, engine, k, n.body(), each, slice, now);
    }

    // ---------------- 涛 ----------------

    private static boolean wave(State f, ReworkCastSessions engine, long now) {
        if (now >= f.end) return false;
        int cap = f.single ? 1 : f.effect.spatial().targetCapacity();
        if (f.front == null) { // Paid tick: the band starts on the anchor.
            f.front = f.anchor;
            f.fx.emitFrom(f.front.subtract(f.facing), ReworkCastFx.Phase.PULSE, f.front,
                    ReworkCastFx.FIELD_GEOMETRY, 1f, (short) 0);
            sweep(f, engine, f.front, f.front, cap, now);
            return f.waveHits < cap && f.travelMax > 1e-9;
        }
        double room = f.travelMax - f.travelled;
        if (!(room > 1e-9)) return false;
        double step = Math.min(ReworkWorldAmounts.hp(f.effect.spatial().speed()), room);
        Vec3 next = f.front.add(f.facing.scale(step));
        Double y = ground(f.caster.serverLevel(), f.front.y, next);
        if (y == null) {
            // A physical wall/cliff is distinct from an unloaded column. Both already stop this front.
            BlockPos feet = BlockPos.containing(next.x, f.front.y + LIFT, next.z);
            short reason = f.caster.serverLevel().hasChunkAt(feet.below(2)) && f.caster.serverLevel().hasChunkAt(feet.above(2))
                    ? ReworkCastFx.WAVE_OCCLUDED_REASON : (short) 0;
            f.fx.emit(ReworkCastFx.Phase.RESISTED, f.front, -1, 0f, reason);
            return false;
        } // Wall/cliff/unload: stop.
        Vec3 to = new Vec3(next.x, y, next.z);
        f.fx.trace(f.front, to, 0);
        sweep(f, engine, f.front, to, cap, now);
        f.front = to; f.travelled += step;
        return f.waveHits < cap && f.travelled + 1e-9 < f.travelMax;
    }

    /** 贴地: the band climbs or drops at most one block per column and stops at a wall, a cliff or an unloaded chunk. */
    private static Double ground(ServerLevel level, double y, Vec3 next) {
        BlockPos feet = BlockPos.containing(next.x, y + LIFT, next.z);
        if (!level.hasChunkAt(feet.below(2)) || !level.hasChunkAt(feet.above(2))) return null;
        if (collides(level, feet)) {
            BlockPos up = feet.above();
            return !collides(level, up) && !collides(level, up.above()) ? (double) up.getY() : null;
        }
        if (!collides(level, feet.below())) return collides(level, feet.below(2)) ? (double) feet.getY() - 1 : null;
        return y;
    }

    /** Q2=A: every legal body the band's swept rectangle reaches is touched once, nearest first, B/C each, at most C. */
    private static void sweep(State f, ReworkCastSessions engine, Vec3 from, Vec3 to, int cap, long now) {
        if (f.waveHits >= cap) return;
        ServerLevel level = f.caster.serverLevel();
        Vec3 d = f.facing, l = new Vec3(-d.z, 0, d.x);
        double half = ReworkWorldAmounts.hp(f.effect.spatial().radius());
        Vec3 mid = from.add(to).scale(.5);
        double halfLen = Math.sqrt(Math.pow(to.x - from.x, 2) + Math.pow(to.z - from.z, 2)) / 2 + WAVE_DEPTH;
        double floor = Math.min(from.y, to.y), ceil = Math.max(from.y, to.y) + WAVE_HEIGHT;
        double r = halfLen + half;
        record Hit(LivingEntity body, double distance) {}
        List<Hit> hits = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(mid.x - r, floor, mid.z - r, mid.x + r, ceil, mid.z + r), x -> x != f.caster && !x.isSpectator())) {
            if (f.waved.contains(e.getUUID())) continue;
            AABB box = e.getBoundingBox();
            if (box.maxY < floor || box.minY > ceil) continue;
            double cx = (box.minX + box.maxX) / 2 - mid.x, cz = (box.minZ + box.maxZ) / 2 - mid.z;
            double hx = (box.maxX - box.minX) / 2, hz = (box.maxZ - box.minZ) / 2;
            double along = cx * d.x + cz * d.z, across = cx * l.x + cz * l.z;
            // Exact 2D separating-axis test between the band rectangle and the body's footprint.
            if (Math.abs(along) > halfLen + hx * Math.abs(d.x) + hz * Math.abs(d.z)) continue;
            if (Math.abs(across) > half + hx * Math.abs(l.x) + hz * Math.abs(l.z)) continue;
            if (Math.abs(cx) > hx + half * Math.abs(l.x) + halfLen * Math.abs(d.x)) continue;
            if (Math.abs(cz) > hz + half * Math.abs(l.z) + halfLen * Math.abs(d.z)) continue;
            Vec3 eye = mid.add(0, .5, 0), sample = box.getCenter();
            if (eye.distanceToSqr(sample) > 1e-8 && level.clip(new ClipContext(eye, sample, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, f.caster)).getType() != HitResult.Type.MISS) continue;
            if (!ReworkProjectiles.legal(f.caster, f.effect, e)) continue;
            hits.add(new Hit(e, from.distanceToSqr(sample)));
        }
        hits.sort(Comparator.comparingDouble(Hit::distance).thenComparing(h -> h.body().getUUID()));
        ExactValue each = pulseShare(f, 0).divide(cap);
        int slice = (int) Math.max(1, Math.min(SpellReworkMath.CONTROL_SLICE_TICKS, f.end - now));
        for (var h : hits) {
            if (f.waveHits >= cap) break;
            f.waved.add(h.body().getUUID()); // Touched once: a resisted body is not retried on later ticks.
            if (settle(f, engine, 0, h.body(), each, slice, now)) f.waveHits++;
        }
    }

    // ---------------- settlement ----------------

    /** The pulse due exactly now, or -1. A pulse whose tick was missed is dropped, never made up (不补发). */
    private static int due(State f, long now) {
        var pulses = f.effect.schedule().pulses();
        while (f.nextPulse < pulses.size() && f.start + pulses.get(f.nextPulse).tickOffset() < now) f.nextPulse++;
        if (f.nextPulse < pulses.size() && f.start + pulses.get(f.nextPulse).tickOffset() == now) return f.nextPulse++;
        return -1;
    }

    /** Pulse k's frozen share: B / total factor x pulse factor (the same bound the contact ledger enforces). */
    static ExactValue pulseShare(State f, int k) {
        var s = f.effect.schedule();
        return f.effect.output().ledgerBudget().divide(s.totalAmountFactor()).multiply(s.pulses().get(k).amountFactor());
    }

    private static boolean bind(State f) { return f.effect.word().label().equals(WordKey.BIND.label()); }

    /** One body's share of pulse k through one contact node, committed before the irreversible effect. */
    private static boolean settle(State f, ReworkCastSessions engine, int k, LivingEntity target, ExactValue share,
                                  int slice, long now) {
        String label = f.effect.word().label();
        boolean bind = bind(f), heal = label.equals(WordKey.HEAL.label());
        boolean erode = label.equals(WordKey.ERODE.label()), siphon = label.equals(WordKey.SIPHON.label());
        double boss = ReworkControl.boss(target) ? ReworkControl.BOSS_FACTOR : 1;
        // R03: a slice never buys more than 0.65 x its own ticks; the rest of the share is discarded with the field.
        ExactValue cost = bind ? share.min(SpellReworkMath.BIND_STRENGTH_CAP.multiply(slice)) : share;
        if (bind) {
            var preview = ReworkControl.preview(f.permits, target, now);
            // As 附缚: a refused (immune / exhausted) submission is dry-run at full strength, then spent on its permit.
            double strength = number(cost.divide(slice)) * boss * (preview.rejected() ? 1 : preview.factor());
            if (!canSlow(target, strength, slice, now)) { // Weaker than a live slow: resisted before the node.
                f.fx.emit(ReworkCastFx.Phase.RESISTED, target.getBoundingBox().getCenter(), target.getId(), 0f, (short) k);
                return false;
            }
        }
        var ticket = engine.reserveContact(f.carrier, f.effect.word().id(), k, 0, target.getUUID(), cost, now);
        if (ticket == null) return false;
        boolean[] ok = {false};
        float previousHealing = f.healed;
        final ExactValue paid = cost;
        boolean committed = engine.deliverContact(ticket, now, () -> {
            float amount = ReworkWorldAmounts.hp(paid);
            if (bind) {
                var permit = ReworkControl.permit(f.permits, target, now); // One DR permit per body per field.
                if (ReworkControl.valid(target, permit, now)) {
                    double strength = number(paid.divide(slice)) * boss * permit.factor();
                    ok[0] = ReworkControl.slow(target, f.caster.getUUID(), strength, slice, now);
                    if (ok[0]) f.slices.put(target.getUUID(), slotEnd(target));
                }
            } else if (heal) {
                float before = target.getHealth();
                target.heal(amount);
                ok[0] = target.getHealth() > before;
            } else {
                float before = target.getHealth();
                ok[0] = amount > 0 && target.hurt(ReworkDamageTypes.source(f.caster.serverLevel(), f.caster,
                        f.effect.context().wordInk().id()), amount);
                float lost = Math.max(0, before - target.getHealth());
                if (siphon && ok[0]) f.healed += ReworkSiphon.restore(f.caster, f.effect, target, lost, f.healed);
                if (erode && ok[0]) suppress(target, slice);
            }
        });
        if (!committed) return false;
        f.spent = f.spent.add(cost);
        if (ok[0]) f.landed++;
        var phase = !ok[0] ? ReworkCastFx.Phase.RESISTED : bind || heal || erode ? ReworkCastFx.Phase.APPLIED : ReworkCastFx.Phase.HIT;
        short reason = siphon ? (f.healed > previousHealing ? ReworkCastFx.SIPHON_RESTORED : (short) 0) : (short) k;
        f.fx.emit(phase, target.getBoundingBox().getCenter(), target.getId(), ok[0] ? 1f : 0f, reason);
        return true;
    }

    // ---------------- 缚 slices ----------------

    /** ReworkControl's slow-slot rule without changing state: stronger replaces, equal extends, weaker is refused. */
    private static boolean canSlow(LivingEntity target, double strength, int ticks, long now) {
        if (target.getAttribute(Attributes.MOVEMENT_SPEED) == null || !(strength > 0) || ticks < 1) return false;
        CompoundTag s = target.getPersistentData().getCompound(ReworkControl.KEY);
        if (!s.contains("Slow", 10)) return true;
        CompoundTag cur = s.getCompound("Slow");
        return cur.getLong("End") <= now || cur.getDouble("Strength") < strength
                || cur.getDouble("Strength") == strength && now + ticks > cur.getLong("End");
    }

    private static long slotEnd(LivingEntity target) {
        return target.getPersistentData().getCompound(ReworkControl.KEY).getCompound("Slow").getLong("End");
    }

    /** Ends this field's slice only if the shared slot is still exactly the one it installed. */
    private static void endSlice(LivingEntity target, UUID owner, long end) {
        CompoundTag s = target.getPersistentData().getCompound(ReworkControl.KEY);
        if (!s.contains("Slow", 10)) return;
        CompoundTag cur = s.getCompound("Slow");
        if (!cur.hasUUID("Owner") || !cur.getUUID("Owner").equals(owner) || cur.getLong("End") != end) return;
        s.remove("Slow");
        var speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(ReworkControl.SLOW_ID);
    }

    // ---------------- 场内蚀 heal suppression ----------------

    private static void suppress(LivingEntity target, int ticks) {
        if (!(target.level() instanceof ServerLevel level) || level.getServer() == null) return;
        long end = level.getServer().overworld().getGameTime() + ticks;
        var data = target.getPersistentData();
        if (data.getLong(SUPPRESS_KEY) < end) data.putLong(SUPPRESS_KEY, end);
    }

    /** Read by {@link ReworkErode#healFactor}; an expired marker is removed. */
    static boolean suppressing(LivingEntity target, long gameTime) {
        var data = target.getPersistentData();
        if (!data.contains(SUPPRESS_KEY)) return false;
        if (data.getLong(SUPPRESS_KEY) > gameTime) return true;
        data.remove(SUPPRESS_KEY);
        return false;
    }

    // ---------------- helpers ----------------

    private static boolean has(ReworkCompiledPlan plan, WordKey key) {
        return plan.syntax().normalizedWords().stream().anyMatch(w -> w.label().equals(key.label()));
    }
    private static boolean collides(ServerLevel level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }
    private static double clamp(double v, double min, double max) { return v < min ? min : v > max ? max : v; }
    private static double number(ExactValue v) {
        if (v == null) return 0;
        return new BigDecimal(v.numerator()).divide(new BigDecimal(v.denominator()), MathContext.DECIMAL64).doubleValue();
    }
}
