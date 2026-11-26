package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Server-side virtual carriers for 投 (2026-11-25, first projectile batch). No entity is registered or saved: a
 * carrier is a position/velocity advanced on the owner's server tick and dropped on reload, death, logout or a
 * dimension change. Payment is the released carrier's prepaid package 0; payload is consumed only at contact.
 *
 * <p>Supported now: effects 击/爆/愈 with 投 (explicit or default), and 扩/凝/散/叉/贯/弹/返/远/疾/滞/重 (爆+域 is a
 * synonym). Anything else is refused before payment. Each tick a carrier tests blocks before entities, never
 * reports a hit through a wall, never revisits a target, and touches only loaded chunks.
 *
 * <p>Rules confirmed by the user on 2026-11-25: 叉 fans out like 散 (three carriers at -15/0/+15 degrees, never nine);
 * 返 turns back on its first contact and may meet other targets on the way home within the purchased capacity;
 * 重 converts {@link ReworkCompiledPlan.Effect#impactBudgetShare()} of each contact's share into knockback along
 * the flight, never a stun. The knockback strength per HP of converted budget ({@link #KNOCKBACK_PER_HP}) is a
 * first-version constant pending tuning.
 */
public final class ReworkProjectiles {
    /** Half-angle between scatter/fork carriers (63词逐词定义: 散 default 3, half-angle 15 degrees). */
    static final double SCATTER_DEGREES = 15;
    /** Knockback strength per HP of budget converted by 重; vanilla knockback strength is clamped to [0, 1]. */
    static final double KNOCKBACK_PER_HP = .25;
    /** Air-side offset from a contact face (R05 and the 爆 contract). */
    static final double FACE_OFFSET = .01;
    private static final Set<String> SUPPORTED = Set.of(WordKey.STRIKE.label(), WordKey.BLAST.label(), WordKey.HEAL.label(),
            WordKey.PROJECT.label(), WordKey.EXPAND.label(), WordKey.FOCUS.label(), WordKey.SCATTER.label(), WordKey.FORK.label(),
            WordKey.PIERCE.label(), WordKey.BOUNCE.label(), WordKey.RETURN.label(), WordKey.REACH.label(), WordKey.HASTE.label(),
            WordKey.LINGER.label(), WordKey.WEIGHT.label(), WordKey.VOLUME.label(),
            WordKey.BIND.label(), WordKey.PRESS.label(), WordKey.PULL.label(), WordKey.PUSH.label(), WordKey.WEAKEN.label(),
            WordKey.ERODE.label(), WordKey.SEAL.label(), WordKey.MARK.label());
    private static final Map<UUID, List<Cast>> ACTIVE = new HashMap<>();

    public static final class Cast {
        private final ServerPlayer caster;
        private final InteractionHand hand;
        private final ReworkCompiledPlan[] plan;
        private ReworkCastSessions.Session session;
        private ReworkCastSessions.Released carrier;
        private final List<Flight> flights = new ArrayList<>();
        private boolean done;
        private long lastStep = -1;
        private ReworkPlanCompiler.Request request;
        /** The carrier's own visual stream: the session stream closes (STOP) at launch, before any contact. */
        private ReworkCastFx.Stream fx;
        /** R04: one control permit per cast and target, shared by every branch/contact of this cast. */
        private final ReworkControl.Permits permits = new ReworkControl.Permits();
        private Cast(ServerPlayer caster, InteractionHand hand, ReworkCompiledPlan[] plan) {
            this.caster = caster; this.hand = hand; this.plan = plan;
        }
        public ReworkCastSessions.Session session() { return session; }
        public ReworkCompiledPlan plan() { return plan[0]; }
        public ReworkCastSessions.Released carrier() { return carrier; }
        public boolean done() { return done; }
        public int launchedCarriers() { return flights.size(); }
        public int bounces() { int n = 0; for (Flight f : flights) n += f.bounces; return n; }
        public ReworkBudgetLedger.Snapshot budget(String effectId) { return carrier == null ? null : carrier.snapshot(effectId); }
    }

    private static final class Flight {
        final ReworkCompiledPlan.Effect effect;
        final int branch;
        Vec3 pos, vel;
        double traveled;
        int bounces, hits;
        boolean returning, finished;
        ExactValue factor = ExactValue.ONE;
        final Set<UUID> met = new HashSet<>();
        Flight(ReworkCompiledPlan.Effect effect, int branch, Vec3 pos, Vec3 vel) {
            this.effect = effect; this.branch = branch; this.pos = pos; this.vel = vel;
        }
    }

    private ReworkProjectiles() {}

    /**
     * Opens a detached 投 session. Returns null, before any payment, for unsupported plans, failed admission or an
     * unusable pose. The carrier launches on the session's ready tick from the real wand outlet.
     */
    public static Cast begin(ServerPlayer caster, InteractionHand hand, long intent, ReworkPlanCompiler.Request input,
                             ReworkServerSessions.Checks authority) {
        requireThread(caster); Objects.requireNonNull(hand); Objects.requireNonNull(input); Objects.requireNonNull(authority);
        if (ReworkWandExit.supported(caster) != ReworkWandExit.Rejection.NONE) return null;
        ReworkCompiledPlan[] accepted = {null};
        var gated = new ReworkServerSessions.Checks() {
            public boolean admitted(ServerPlayer player, ReworkCompiledPlan plan) {
                if (!supported(plan) || !authority.admitted(player, plan)) return false;
                accepted[0] = plan;
                return true;
            }
            public boolean target(ServerPlayer player, String effectId, UUID id) {
                var plan = accepted[0];
                if (plan == null) return false;
                var effect = plan.effects().stream().filter(e -> e.word().id().equals(effectId)).findFirst().orElse(null);
                if (effect == null) return false;
                if (!(player.serverLevel().getEntity(id) instanceof LivingEntity target))
                    // 投标 on a block: only the position key under reservation/delivery right now, and only for 标.
                    return effect.word().label().equals(WordKey.MARK.label()) && ReworkMarks.pending(id)
                            && authority.target(player, effectId, id);
                return legal(player, effect, target) && authority.target(player, effectId, id)
                        && legal(player, effect, target);
            }
        };
        ReworkCastSessions.Session session;
        try { session = ReworkServerSessions.beginDetached(caster, hand, intent, input, gated); }
        catch (IllegalArgumentException refused) { return null; } // Unsupported or invalid plan: nothing was paid.
        if (session == null || accepted[0] == null) return null;
        Cast cast = new Cast(caster, hand, accepted);
        cast.session = session;
        cast.request = input;
        ACTIVE.computeIfAbsent(caster.getUUID(), k -> new ArrayList<>()).add(cast);
        return cast;
    }

    /** Plans this batch can execute completely; everything else must be refused before payment. */
    static boolean supported(ReworkCompiledPlan plan) {
        if (plan.syntax().mainDelivery() != MainDelivery.PROJECT || plan.effects().size() != 1
                || !ReworkCastSessions.detached(plan)) return false;
        var effect = plan.effects().get(0);
        String label = effect.word().label();
        // 封首批 (2026-11-26, Q1=A): 续 is admitted only for 封; its declared 40 ticks double once to 80.
        boolean seal = label.equals(WordKey.SEAL.label()), mark = label.equals(WordKey.MARK.label());
        for (var word : plan.syntax().normalizedWords())
            if (!SUPPORTED.contains(word.label()) && !((seal || mark) && word.label().equals(WordKey.SUSTAIN.label()))) return false;
        if (mark)
            // 佑隐感标 (Q4=A): one entity or one block position, no damage; 续 doubles 200 to its own 400 cap.
            return effect.spatial().footprint() == ReworkSpatialPlan.Footprint.POINT && effect.spatial().targetCapacity() == 1
                    && effect.spatial().branches() == 1 && effect.impactBudgetShare().signum() == 0
                    && plan.syntax().normalizedWords().stream().noneMatch(w -> w.label().equals(WordKey.WEIGHT.label()));
        if (label.equals(WordKey.ERODE.label()))
            // 蚀补全 (2026-11-26, Q1=A): 叉/散/贯/弹/返 allowed; one state per caster per target, a later share of the same
            // cast merges into it. 重 gives erode no impact share (compiler: 击/爆 only), so it stays refused (Q2=A).
            return effect.spatial().footprint() == ReworkSpatialPlan.Footprint.POINT
                    && effect.impactBudgetShare().signum() == 0
                    && effect.schedule().topology() == ReworkSchedule.Topology.ERODE
                    && plan.syntax().normalizedWords().stream().noneMatch(w -> w.label().equals(WordKey.WEIGHT.label()));
        if (ReworkControl.supported(label) || seal)
            // 封首批: same single-target gate as control; Bosses and abilities outside the table resist at contact.
            // Control batch: single target only; 叉/散/贯 widen the target set and 重 adds impact, both refused here.
            // 重 gives control no impact share (compiler: 击/爆 only) but would still add gravity and a paid word.
            return effect.spatial().footprint() == ReworkSpatialPlan.Footprint.POINT && effect.spatial().targetCapacity() == 1
                    && effect.spatial().branches() == 1 && effect.impactBudgetShare().signum() == 0
                    && plan.syntax().normalizedWords().stream().noneMatch(w -> w.label().equals(WordKey.WEIGHT.label()));
        if (!Set.of(WordKey.STRIKE.label(), WordKey.BLAST.label(), WordKey.HEAL.label()).contains(label)) return false;
        var footprint = effect.spatial().footprint();
        return label.equals(WordKey.BLAST.label()) ? footprint == ReworkSpatialPlan.Footprint.BLAST
                : footprint == ReworkSpatialPlan.Footprint.POINT;
    }

    /** Owner tick, called from {@link ReworkServerSessions#advance} before released deadlines are checked. */
    static void step(ServerPlayer player, long now) {
        List<Cast> casts = ACTIVE.get(player.getUUID());
        if (casts == null) return;
        for (Cast cast : List.copyOf(casts)) {
            if (cast.lastStep == now || cast.done) continue;
            cast.lastStep = now;
            try { step(cast, now); }
            catch (RuntimeException error) { close(cast, now); throw error; }
        }
        casts.removeIf(c -> c.done);
        if (casts.isEmpty()) ACTIVE.remove(player.getUUID());
    }

    /** Drops every carrier of this owner (the engine has already closed their budgets). */
    static void forget(Player player) {
        List<Cast> casts = ACTIVE.remove(player.getUUID());
        if (casts != null) for (Cast cast : casts) { cast.done = true; endFx(cast, ReworkCastSessions.Stop.BINDING_INVALID); }
    }

    /** Test/consumer hook: one authoritative owner tick (flights, then deadlines and the session clock). */
    public static void tick(ServerPlayer player) { ReworkServerSessions.advance(player); }

    private static void step(Cast cast, long now) {
        var engine = MagicStates.state(cast.caster) == null ? null : MagicStates.state(cast.caster).reworkSessions();
        if (engine == null) { cast.done = true; return; }
        if (cast.carrier == null) {
            var session = cast.session;
            if (session.state() == ReworkCastSessions.State.ENDED || session.state() == ReworkCastSessions.State.QUARANTINED) {
                cast.done = true; return;
            }
            if (now < session.readyTick()) return;
            if (now > session.readyTick()) { engine.cancel(session, ReworkCastSessions.Stop.MISSED_TICK, now); cast.done = true; return; }
            if (!launch(cast, engine, now)) { cast.done = true; return; }
        }
        if (cast.carrier.closed()) { cast.done = true; endFx(cast, ReworkCastSessions.Stop.COMPLETE); return; }
        boolean active = false;
        for (Flight flight : cast.flights) {
            if (!flight.finished) advance(cast, engine, flight, now);
            active |= !flight.finished;
        }
        if (!active) close(cast, now);
    }

    private static boolean launch(Cast cast, ReworkCastSessions engine, long now) {
        var plan = cast.plan[0];
        var effect = plan.effects().get(0);
        double range = hp(effect.spatial().range()), speed = hp(effect.spatial().speed());
        var exit = ReworkWandExit.exit(cast.caster, cast.hand, range);
        if (exit == null || !(speed > 0)) {
            engine.cancel(cast.session, ReworkCastSessions.Stop.BINDING_INVALID, now); // Nothing paid yet.
            return false;
        }
        var carrier = ReworkServerSessions.launch(cast.caster, cast.session);
        if (carrier == null) return false;
        cast.carrier = carrier;
        cast.fx = new ReworkCastFx.Stream(cast.caster, cast.hand, cast.request);
        cast.fx.emit(ReworkCastFx.Phase.COMMIT, exit.outlet(), -1, 0, (short) 0);
        int branches = effect.spatial().branches();
        for (int branch = 0; branch < branches; branch++) {
            double degrees = branches == 1 ? 0 : SCATTER_DEGREES * (branch - (branches - 1) / 2.0);
            Vec3 direction = fan(exit.direction(), degrees);
            cast.flights.add(new Flight(effect, branch, exit.outlet(), direction.scale(speed)));
        }
        return true;
    }

    private static void advance(Cast cast, ReworkCastSessions engine, Flight f, long now) {
        var plan = cast.plan[0];
        ServerLevel level = cast.caster.serverLevel();
        double gravity = hp(plan.modifiers().gravityPerTickSquared());
        if (gravity > 0) f.vel = f.vel.add(0, -gravity, 0);
        double range = hp(f.effect.spatial().range());
        boolean returns = plan.modifiers().returnPathLimit().signum() > 0;
        double pathLimit = returns ? hp(plan.modifiers().returnPathLimit()) : range;
        double segmentLimit = (returns && !f.returning ? Math.min(range, pathLimit) : pathLimit) - f.traveled;
        double length = f.vel.length();
        if (segmentLimit <= 1e-9 || !Double.isFinite(length) || length < 1e-6) {
            if (returns && !f.returning && f.traveled < pathLimit && Double.isFinite(length) && length >= 1e-6) { turn(f); return; }
            f.finished = true; return;
        }
        Vec3 step = length > segmentLimit ? f.vel.scale(segmentLimit / length) : f.vel;
        Vec3 end = f.pos.add(step);
        if (!level.isLoaded(BlockPos.containing(end)) || !level.isLoaded(BlockPos.containing(f.pos))) { f.finished = true; return; }
        BlockHitResult block = level.clip(new ClipContext(f.pos, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cast.caster));
        boolean wall = block.getType() != HitResult.Type.MISS;
        Vec3 limit = wall ? block.getLocation() : end;
        Vec3 from = f.pos;
        for (int guard = 0; guard < 8; guard++) {
            final Vec3 start = from;
            EntityHitResult contact = ProjectileUtil.getEntityHitResult(level, cast.caster, start, limit,
                    new AABB(start, limit).inflate(1), e -> e != cast.caster && !e.isSpectator() && e.isPickable()
                            && !f.met.contains(e.getUUID()));
            if (contact == null) break;
            // The carrier meets the target where its path enters the 0.3-inflated box, not at the target's feet.
            Vec3 at = contact.getEntity().getBoundingBox().inflate(.3).clip(start, limit).orElse(start);
            f.traveled += start.distanceTo(at);
            from = at;
            Outcome outcome = contact(cast, engine, f, contact.getEntity(), from, now);
            if (outcome == Outcome.STOP) { f.finished = true; return; }
            if (outcome == Outcome.TURN) { f.pos = from; turn(f); return; }
        }
        f.traveled += from.distanceTo(limit);
        if (wall) {
            Vec3 normal = Vec3.atLowerCornerOf(block.getDirection().getNormal());
            Vec3 air = block.getLocation().add(normal.scale(FACE_OFFSET));
            if (f.effect.word().label().equals(WordKey.MARK.label())) {
                // 投标 that meets a block before any entity marks that block position and stops.
                markBlock(cast, engine, f, block.getBlockPos(), now);
                f.finished = true; return;
            }
            if (f.effect.word().label().equals(WordKey.BLAST.label())) {
                if (open(level, air)) explode(cast, engine, f, air, now);
                f.finished = true; return;
            }
            if (f.bounces < plan.modifiers().maximumBounces() && open(level, air)) {
                // R05: v' = v - 2(v.n)n at speed factor 1; remaining shares x0.85; path and deadline continue.
                Vec3 reflected = f.vel.subtract(normal.scale(2 * f.vel.dot(normal)));
                if (!finite(reflected) || reflected.lengthSqr() < 1e-12) { f.finished = true; return; }
                f.vel = reflected; f.pos = air; f.bounces++;
                f.factor = f.factor.multiply(plan.modifiers().bounceRemainingFactor());
                return;
            }
            if (returns && !f.returning && open(level, air)) { f.pos = air; turn(f); return; }
            f.finished = true; return;
        }
        f.pos = end;
        if (f.traveled >= pathLimit - 1e-9) f.finished = true;
        else if (returns && !f.returning && f.traveled >= range - 1e-9) turn(f);
    }

    /** 标 on a block position: same admission/reserve/deliver order as an entity contact, keyed by the position. */
    private static void markBlock(Cast cast, ReworkCastSessions engine, Flight f, BlockPos pos, long now) {
        var state = MagicStates.state(cast.caster);
        if (state == null) return;
        var marks = state.reworkMarks();
        int ticks = f.effect.output().finalDurationTicks();
        Vec3 at = Vec3.atCenterOf(pos);
        if (!marks.canMark(cast.caster, null, pos, ticks, now)) {
            if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.RESISTED, at, -1, 0f, (short) 0);
            return;
        }
        UUID key = ReworkMarks.positionKey(cast.caster.level().dimension(), pos);
        boolean[] landed = {false};
        ReworkMarks.begin(key);
        try {
            var ticket = engine.reserveContact(cast.carrier, f.effect.word().id(), f.branch, key, branchShare(cast, f), now);
            if (ticket == null) return;
            engine.deliverContact(ticket, now, () ->
                    landed[0] = marks.mark(cast.caster, null, pos, cast.carrier.intent(), ticks, now));
        } finally { ReworkMarks.end(key); }
        if (cast.fx != null)
            cast.fx.emit(landed[0] ? ReworkCastFx.Phase.APPLIED : ReworkCastFx.Phase.RESISTED, at, -1, landed[0] ? 1f : 0f, (short) 0);
    }

    private enum Outcome { CONTINUE, TURN, STOP }

    private static Outcome contact(Cast cast, ReworkCastSessions engine, Flight f, Entity entity, Vec3 at, long now) {
        f.met.add(entity.getUUID());
        if (!(entity instanceof LivingEntity target)) return Outcome.STOP; // A non-living body still blocks the carrier.
        String label = f.effect.word().label();
        if (label.equals(WordKey.BLAST.label())) { explode(cast, engine, f, at, now); return Outcome.STOP; }
        if (!legal(cast.caster, f.effect, target)) return Outcome.STOP; // An ally/protected body stops it, no effect.
        var plan = cast.plan[0];
        boolean pierce = plan.syntax().normalizedWords().stream().anyMatch(w -> w.label().equals(WordKey.PIERCE.label()));
        int capacity = f.effect.spatial().targetCapacity();
        ExactValue amount = branchShare(cast, f);
        if (pierce) amount = amount.divide(capacity);
        Vec3 direction = f.vel.lengthSqr() > 1e-12 ? f.vel.normalize() : Vec3.ZERO;
        apply(cast, engine, f, target, amount, direction, now);
        f.hits++;
        if (pierce && f.hits < capacity) return Outcome.CONTINUE;
        boolean returns = plan.modifiers().returnPathLimit().signum() > 0;
        if (returns && !f.returning) return Outcome.TURN;
        return Outcome.STOP;
    }

    /** 爆 (matrix section 3): nearest-box distance d, w=max(0,1-d/R), damage_i = B*w_i/max(1,sum w); walls occlude. */
    private static void explode(Cast cast, ReworkCastSessions engine, Flight f, Vec3 center, long now) {
        ServerLevel level = cast.caster.serverLevel();
        double radius = hp(f.effect.spatial().radius());
        int capacity = f.effect.spatial().targetCapacity();
        if (!(radius > 0)) return;
        if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.HIT, center, -1, 1f, (short) 0);
        record Candidate(LivingEntity target, double distance, ExactValue weight) {}
        List<Candidate> candidates = new ArrayList<>();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius + 1),
                e -> e != cast.caster && !e.isSpectator())) {
            AABB box = target.getBoundingBox();
            Vec3 nearest = new Vec3(clamp(center.x, box.minX, box.maxX), clamp(center.y, box.minY, box.maxY), clamp(center.z, box.minZ, box.maxZ));
            double distance = center.distanceTo(nearest);
            if (distance > radius) continue;
            Vec3 sample = box.getCenter();
            if (center.distanceToSqr(sample) > 1e-8 && level.clip(new ClipContext(center, sample, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, cast.caster)).getType() != HitResult.Type.MISS) continue;
            if (!legal(cast.caster, f.effect, target)) continue; // Excluded entirely, never counted in the split.
            double w = Math.max(0, 1 - distance / radius);
            if (w <= 0) continue;
            candidates.add(new Candidate(target, distance, ReworkWorldAmounts.binary((float) w)));
        }
        candidates.sort(Comparator.comparingDouble(Candidate::distance).thenComparing(c -> c.target().getUUID()));
        if (candidates.size() > capacity) candidates = new ArrayList<>(candidates.subList(0, capacity));
        ExactValue sum = ExactValue.ZERO;
        for (var c : candidates) sum = sum.add(c.weight());
        ExactValue denominator = sum.max(ExactValue.ONE);
        ExactValue share = branchShare(cast, f);
        for (var c : candidates) {
            if (c.weight().signum() <= 0) continue;
            ExactValue amount = share.multiply(c.weight()).divide(denominator);
            if (amount.signum() <= 0) continue;
            Vec3 away = c.target().getBoundingBox().getCenter().subtract(center);
            apply(cast, engine, f, c.target(), amount, away.lengthSqr() > 1e-12 ? away.normalize() : Vec3.ZERO, now);
        }
    }

    /** One reserved contact node: commit first, then the native hurt/heal; 重 splits the share into knockback. */
    private static void apply(Cast cast, ReworkCastSessions engine, Flight f, LivingEntity target, ExactValue amount,
                              Vec3 direction, long now) {
        String id = f.effect.word().id();
        boolean erode = f.effect.word().label().equals(WordKey.ERODE.label());
        ReworkErode.Origin origin = erode ? new ReworkErode.Origin(cast.carrier.intent(), cast.carrier.start()) : null;
        if (erode && ReworkErode.preview(cast.caster.getUUID(), origin, target, hp(amount), now) != ReworkErode.Outcome.APPLIED) {
            // Instance limit / weaker replacement: resisted before the node is reserved, so nothing is spent.
            if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.RESISTED, target.getBoundingBox().getCenter(), target.getId(), 0f, (short) 0);
            return;
        }
        boolean seal = f.effect.word().label().equals(WordKey.SEAL.label());
        int sealTicks = f.effect.output().finalDurationTicks();
        // 封 (Q1=A): only the ability threshold is reserved; surplus points stay unreserved and return with the ledger.
        // Outside the table, Boss, too few points or a no-later re-seal: resisted before reservation, nothing spent.
        ExactValue sealCost = seal ? ReworkSeal.preview(cast.caster, target, amount, sealTicks, now) : null;
        if (seal && sealCost == null) {
            if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.RESISTED, target.getBoundingBox().getCenter(), target.getId(), 0f, (short) 0);
            return;
        }
        // 标 (Q4=A): a 9th live mark, or a re-mark that would not end later, resists before reservation.
        boolean mark = f.effect.word().label().equals(WordKey.MARK.label());
        int markTicks = f.effect.output().finalDurationTicks();
        var marks = mark ? MagicStates.state(cast.caster).reworkMarks() : null;
        if (mark && !marks.canMark(cast.caster, target.getUUID(), null, markTicks, now)) {
            if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.RESISTED, target.getBoundingBox().getCenter(), target.getId(), 0f, (short) 0);
            return;
        }
        var ticket = engine.reserveContact(cast.carrier, id, f.branch, target.getUUID(), seal ? sealCost : amount, now);
        if (ticket == null) return;
        boolean heal = f.effect.word().label().equals(WordKey.HEAL.label());
        boolean control = ReworkControl.supported(f.effect.word().label());
        boolean[] landed = {false};
        ExactValue impact = heal || control || erode || seal || mark ? ExactValue.ZERO : f.effect.impactBudgetShare();
        engine.deliverContact(ticket, now, () -> {
            if (mark) {
                landed[0] = marks.mark(cast.caster, target.getUUID(), null, cast.carrier.intent(), markTicks, now);
                return;
            }
            if (seal) {
                landed[0] = ReworkSeal.apply(cast.caster, target, amount, sealTicks, now) == ReworkSeal.Outcome.APPLIED;
                return;
            }
            if (erode) {
                landed[0] = ReworkErode.apply(cast.caster, origin, target, amount, f.effect.context().wordInk().id(),
                        f.effect.schedule().windowTicks(), now) == ReworkErode.Outcome.APPLIED;
                return;
            }
            if (control) {
                // 投: 斥 follows the carrier's flight direction at contact (Q2=A).
                landed[0] = ReworkControl.apply(cast.caster, f.effect, target, amount, direction, cast.permits, now)
                        == ReworkControl.Outcome.APPLIED;
                return;
            }
            if (heal) { float before = target.getHealth(); target.heal(hp(amount)); landed[0] = target.getHealth() > before; return; }
            float damage = hp(amount.multiply(ExactValue.ONE.subtract(impact)));
            var source = ReworkDamageTypes.source(cast.caster.serverLevel(), cast.caster, f.effect.context().wordInk().id());
            boolean hurt = damage > 0 && target.hurt(source, damage);
            landed[0] = hurt;
            if (hurt && impact.signum() > 0 && direction.horizontalDistanceSqr() > 1e-12) {
                double strength = Math.min(1, hp(amount.multiply(impact)) * KNOCKBACK_PER_HP);
                Vec3 flat = new Vec3(direction.x, 0, direction.z).normalize();
                target.knockback(strength, -flat.x, -flat.z);
            }
        });
        if (cast.fx != null) {
            // Same convention as the direct executor: strike/blast HIT, heal APPLIED, a refused native hurt RESISTED.
            var phase = control || erode || seal || mark ? (landed[0] ? ReworkCastFx.Phase.APPLIED : ReworkCastFx.Phase.RESISTED)
                    : heal ? ReworkCastFx.Phase.APPLIED : landed[0] ? ReworkCastFx.Phase.HIT : ReworkCastFx.Phase.RESISTED;
            cast.fx.emit(phase, target.getBoundingBox().getCenter(), target.getId(), landed[0] ? 1f : 0f, (short) 0);
        }
    }

    /** The branch's equal part of the paid budget, after bounce attenuation. Never more than B in total. */
    private static ExactValue branchShare(Cast cast, Flight f) {
        ExactValue initial = cast.carrier.snapshot(f.effect.word().id()).initial();
        return initial.divide(f.effect.spatial().branches()).multiply(f.factor);
    }

    /** Same relationship rules as {@code ReworkDirectCasts.legalTarget}; physical contact replaces range/LOS. */
    static boolean legal(ServerPlayer caster, ReworkCompiledPlan.Effect effect, LivingEntity target) {
        if (!caster.isAlive() || caster.isSpectator() || target == caster || target.isRemoved() || !target.isAlive()
                || target.isSpectator() || target.level() != caster.level()
                || caster.serverLevel().getEntity(target.getUUID()) != target) return false;
        boolean heal = effect.word().label().equals(WordKey.HEAL.label());
        boolean mark = effect.word().label().equals(WordKey.MARK.label());
        boolean allied = ReworkDirectCasts.allied(caster, target);
        // 感 (Q3=A): a concealment this caster's live 感 sees through does not hide the target from its new spells.
        if (heal ? !allied : allied || MagicResolvers.hidden(target) && !ReworkStealth.revealedTo(caster, target)) return false;
        if (!heal) {
            Entity owner = ReworkDirectCasts.owner(caster, target);
            if (ReworkDirectCasts.owned(target) && !(owner instanceof Player)) return false;
            if (owner instanceof Player player && (!caster.getServer().isPvpAllowed() || !caster.canHarmPlayer(player))) return false;
            // 标 carries no damage, so damage invulnerability does not refuse it.
            if (!mark && target.isInvulnerableTo(ReworkDamageTypes.source(caster.serverLevel(), caster, effect.context().wordInk().id()))) return false;
        }
        return true;
    }

    /** Terminal receipt for the carrier stream; idempotent because the stream ignores events after STOP. */
    private static void endFx(Cast cast, ReworkCastSessions.Stop reason) {
        if (cast.fx == null) return;
        if (reason != ReworkCastSessions.Stop.COMPLETE) cast.fx.origin(ReworkCastFx.Phase.FAIL, (short) reason.ordinal());
        cast.fx.origin(ReworkCastFx.Phase.STOP, (short) reason.ordinal());
    }

    private static void turn(Flight f) { f.returning = true; f.vel = f.vel.scale(-1); }

    private static void close(Cast cast, long now) {
        cast.done = true;
        endFx(cast, ReworkCastSessions.Stop.COMPLETE);
        var state = MagicStates.state(cast.caster);
        if (cast.carrier != null && state != null && !cast.carrier.closed()) state.reworkSessions().finish(cast.carrier, now);
    }

    /** Rotates {@code direction} about the carrier's local up axis by {@code degrees} (Rodrigues). */
    static Vec3 fan(Vec3 direction, double degrees) {
        if (degrees == 0) return direction;
        Vec3 right = direction.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-8) right = new Vec3(1, 0, 0);
        Vec3 axis = right.normalize().cross(direction).normalize();
        double t = Math.toRadians(degrees), cos = Math.cos(t), sin = Math.sin(t);
        return direction.scale(cos).add(axis.cross(direction).scale(sin)).add(axis.scale(axis.dot(direction) * (1 - cos))).normalize();
    }

    private static boolean open(ServerLevel level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        return level.isLoaded(pos) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static double clamp(double v, double min, double max) { return v < min ? min : v > max ? max : v; }
    private static boolean finite(Vec3 v) { return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z); }
    private static float hp(ExactValue value) { return ReworkWorldAmounts.hp(value); }
    private static void requireThread(ServerPlayer caster) {
        if (caster == null || caster.getServer() == null || !caster.getServer().isSameThread())
            throw new IllegalStateException("Projectiles require the authoritative server thread");
    }
}
