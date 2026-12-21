package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.projectile.WandProjectileLaunch;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Server-side 流 (channel) consumer, first batch 2026-11-25: 流+击+线 with optional 续/渐/稳/远. Everything else is
 * refused before payment. The plain session engine owns packages, pulses, cooldown and release; this class only buys
 * each package exactly on its due tick, casts the frozen pulse along a wall-truncated capsule from the real wand
 * outlet, and settles every node through reserve/deliver.
 *
 * <p>Rules: a pulse's paid amount is split equally among the legal living targets touched by the capsule, nearest
 * first, up to the purchased target capacity (first-version split, pending tuning). A pulse with no target, or one
 * fired while the wand pose is unusable, spends nothing and the package's unused budget is discarded at its end;
 * there is no carry-over or delayed free hit.
 *
 * <p>稳 (user decision 2026-11-25): effective damage taken by the caster while this cast is live (wind-up included)
 * deflects the beam of the next pulse only, by min({@link #MAX_DEFLECT_DEGREES}, HP x {@link #DEFLECT_DEGREES_PER_HP})
 * x perturbationFactor (0.70 with 稳, otherwise 1) around a random azimuth. It never interrupts, drops a package or
 * changes what was paid. Several hits before one pulse keep the largest deflection, not the sum. Both constants are
 * first-version values pending tuning.
 */
public final class ReworkChannels {
    /** Upper bound of one hit's deflection before 稳 (temporary value). */
    static final double MAX_DEFLECT_DEGREES = 6;
    /** Deflection per HP of effective damage taken (temporary value). */
    static final double DEFLECT_DEGREES_PER_HP = 1.5;
    private static final Set<String> SUPPORTED = Set.of(WordKey.CHANNEL.label(), WordKey.STRIKE.label(), WordKey.LINE.label(),
            WordKey.SUSTAIN.label(), WordKey.RAMP.label(), WordKey.STEADY.label(), WordKey.REACH.label(),
            WordKey.BREACH.label(), WordKey.RESTRAIN.label());
    private static final Map<UUID, Cast> ACTIVE = new HashMap<>();

    static void clearServerState() {
        ACTIVE.clear();
    }

    public static final class Cast {
        private final ServerPlayer caster;
        private final InteractionHand hand;
        private final ReworkCompiledPlan[] plan;
        private ReworkCastSessions.Session session;
        private ReworkCastSessions.Grant grant;
        private int bought, pulses, hits;
        private long lastStep = -1;
        private boolean done;
        private boolean alarmed;
        private double pendingDegrees, pendingAzimuth, lastDeflection;
        private Cast(ServerPlayer caster, InteractionHand hand, ReworkCompiledPlan[] plan) {
            this.caster = caster; this.hand = hand; this.plan = plan;
        }
        public ReworkCastSessions.Session session() { return session; }
        public ReworkCompiledPlan plan() { return plan[0]; }
        public boolean done() { return done; }
        public int packagesBought() { return bought; }
        public int firedPulses() { return pulses; }
        public int hits() { return hits; }
        /** Deflection applied to the most recent pulse, in degrees (0 when none). */
        public double lastDeflectionDegrees() { return lastDeflection; }
        public ReworkBudgetLedger.Snapshot budget(String effectId) { return grant == null ? null : grant.snapshot(effectId); }
    }

    private ReworkChannels() {}

    /** Opens a plain channel session; null, before any payment, for unsupported plans, failed admission or pose. */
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
                if (plan == null || !(player.serverLevel().getEntity(id) instanceof LivingEntity target)) return false;
                var effect = plan.effects().get(0);
                return effect.word().id().equals(effectId) && ReworkProjectiles.legal(player, effect, target)
                        && authority.target(player, effectId, id) && ReworkProjectiles.legal(player, effect, target);
            }
        };
        ReworkCastSessions.Session session;
        try { session = ReworkServerSessions.begin(caster, hand, intent, input, gated); }
        catch (IllegalArgumentException refused) { return null; } // Unsupported or invalid plan: nothing was paid.
        if (session == null || accepted[0] == null) return null;
        Cast cast = new Cast(caster, hand, accepted);
        cast.session = session;
        ACTIVE.put(caster.getUUID(), cast);
        return cast;
    }

    /** Plans this batch can execute completely; everything else must be refused before payment. */
    static boolean supported(ReworkCompiledPlan plan) {
        if (plan.syntax().mainDelivery() != MainDelivery.CHANNEL || plan.effects().size() != 1) return false;
        for (var word : plan.syntax().normalizedWords()) if (!SUPPORTED.contains(word.label())) return false;
        var effect = plan.effects().get(0);
        return effect.word().label().equals(WordKey.STRIKE.label())
                && effect.spatial().footprint() == ReworkSpatialPlan.Footprint.LINE && effect.spatial().branches() == 1
                && effect.schedule().topology() == ReworkSchedule.Topology.CHANNEL
                && effect.impactBudgetShare().signum() == 0 && effect.output().components().size() == 1;
    }

    /** Owner tick, called from {@link ReworkServerSessions#advance} before the session clock advances. */
    static void step(ServerPlayer player, long now) {
        Cast cast = ACTIVE.get(player.getUUID());
        if (cast == null) return;
        if (!cast.done && cast.lastStep != now) {
            cast.lastStep = now;
            try { step(cast, now); }
            catch (RuntimeException error) {
                cast.done = true; ACTIVE.remove(player.getUUID(), cast);
                var state = MagicStates.state(player);
                if (state != null) state.reworkSessions().cancel(cast.session, ReworkCastSessions.Stop.ERROR, now);
                throw error; // A spent native event is never retried or refunded.
            }
        }
        if (cast.done) ACTIVE.remove(player.getUUID(), cast);
    }

    /** Drops this owner's channel bookkeeping (the engine closes budgets itself). */
    static void forget(Player player) {
        Cast cast = ACTIVE.remove(player.getUUID());
        if (cast != null) cast.done = true;
    }

    /** Test/consumer hook: one authoritative owner tick. */
    public static void tick(ServerPlayer player) { ReworkServerSessions.advance(player); }

    /** Effective damage taken by the caster (Forge LivingDamageEvent, after armor/absorption decisions). */
    public static void hurt(ServerPlayer player, float amount) {
        if (!(amount > 0) || !Float.isFinite(amount)) return;
        Cast cast = ACTIVE.get(player.getUUID());
        if (cast == null || cast.done) return;
        var s = cast.session.state();
        if (s == ReworkCastSessions.State.ENDED || s == ReworkCastSessions.State.QUARANTINED) return;
        double degrees = damageDeflection(amount, cast.plan[0].modifiers().perturbationFactor());
        if (degrees > cast.pendingDegrees) {
            cast.pendingDegrees = degrees;
            cast.pendingAzimuth = player.getRandom().nextDouble() * 360;
        }
    }

    private static void step(Cast cast, long now) {
        var state = MagicStates.state(cast.caster);
        if (state == null) { cast.done = true; return; }
        var engine = state.reworkSessions();
        var session = cast.session;
        if (engine.current() != session || session.state() == ReworkCastSessions.State.ENDED
                || session.state() == ReworkCastSessions.State.QUARANTINED) { cast.done = true; return; }
        if (now < session.readyTick()) return;
        int packages = cast.plan[0].price().packages().size();
        if (cast.bought < packages && now == session.readyTick() + cast.bought * 20L) {
            var grant = ReworkServerSessions.purchase(cast.caster, session);
            if (grant == null) { cast.done = true; return; } // Engine already ended it (resources/CD/binding).
            cast.grant = grant;
            cast.bought++;
        }
        if (cast.grant == null) { engine.cancel(session, ReworkCastSessions.Stop.MISSED_TICK, now); cast.done = true; return; }
        for (var due : engine.duePulses(cast.grant, now)) fire(cast, engine, due, now);
    }

    private static void fire(Cast cast, ReworkCastSessions engine, ReworkCastSessions.DuePulse due, long now) {
        var effect = due.effect();
        var spatial = effect.spatial();
        var stream = ReworkServerSessions.visuals(cast.session);
        cast.pulses++;
        double length = hp(spatial.dimensions().getOrDefault("lineLength", spatial.range()));
        var exit = ReworkWandExit.exit(cast.caster, cast.hand, length);
        double deflect = cast.pendingDegrees;
        cast.pendingDegrees = 0;
        cast.lastDeflection = 0;
        if (exit == null || !(length > 0)) {
            // No usable segment exists. Keep the paid pulse cue without inventing a beam from a fallback origin.
            Vec3 at = cast.caster.getEyePosition();
            if (stream != null) stream.emitFrom(at, ReworkCastFx.Phase.PULSE, at, -1, 0, (short) 0);
            return;
        }
        Vec3 direction = exit.direction();
        if (deflect > 0) { direction = deflect(direction, deflect, cast.pendingAzimuth); cast.lastDeflection = deflect; }
        ServerLevel level = cast.caster.serverLevel();
        Vec3 start = exit.outlet();
        if (!cast.alarmed) {
            cast.alarmed = true;
            ReworkRestraint.castAlarm(cast.caster, cast.plan[0], start);
        }
        Vec3 far = start.add(direction.scale(length));
        Vec3 end = WandProjectileLaunch.clipLoadedBlocks(level,
                new ClipContext(start, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cast.caster));
        double radius = hp(spatial.radius());
        record Candidate(LivingEntity target, double along) {}
        List<Candidate> candidates = new ArrayList<>();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(radius + 1),
                e -> e != cast.caster && !e.isSpectator())) {
            AABB box = target.getBoundingBox().inflate(radius);
            double along;
            if (box.contains(start)) along = 0;
            else {
                var hit = box.clip(start, end);
                if (hit.isEmpty()) continue;
                along = start.distanceTo(hit.get());
            }
            if (!ReworkProjectiles.legal(cast.caster, effect, target)) continue; // Never counted in the split.
            candidates.add(new Candidate(target, along));
        }
        candidates.sort(Comparator.comparingDouble(Candidate::along).thenComparing(c -> c.target().getUUID()));
        // 你 (v3_3, 2026-11-27): only the first body along the beam; the pulse amount is unchanged.
        int capacity = cast.plan[0].syntax().single() ? 1 : spatial.targetCapacity();
        candidates = cast.session.eligibleTargets(candidates, capacity, c -> c.target().getUUID());
        if (stream != null) stream.emitFrom(start, ReworkCastFx.Phase.PULSE, end, -1, candidates.isEmpty() ? 0 : 1, (short) 0);
        if (candidates.isEmpty()) return;
        ExactValue share = due.amount().divide(candidates.size());
        for (var c : candidates) apply(cast, engine, due, c.target(), share, now, stream);
    }

    private static void apply(Cast cast, ReworkCastSessions engine, ReworkCastSessions.DuePulse due, LivingEntity target,
                              ExactValue share, long now, ReworkCastFx.Stream stream) {
        var effect = due.effect();
        float damage = hp(share);
        if (!(damage > 0)) return;
        var ticket = engine.reserve(cast.grant, effect.word().id(), due.pulse().index(), 0, target.getUUID(), share, now);
        if (ticket == null) return;
        boolean[] landed = {false};
        var source = ReworkDamageTypes.source(cast.caster.serverLevel(), cast.caster, effect.context().wordInk().id(),
                cast.plan[0].modifiers().armorIgnoreRatio());
        boolean committed = engine.deliver(ticket, now, () -> landed[0] =
                com.example.akaishi.forbidden.armor.ArmorTraitCombat.directSpell(target, source, damage).accepted());
        if (!committed) return;
        if (landed[0]) cast.hits++;
        if (stream != null) stream.emit(landed[0] ? ReworkCastFx.Phase.HIT : ReworkCastFx.Phase.RESISTED,
                target.getBoundingBox().getCenter(), target.getId(), landed[0] ? 1f : 0f, (short) 0);
    }

    /** Tilts {@code d} by exactly {@code degrees} towards the perpendicular at {@code azimuthDegrees} around d. */
    static double damageDeflection(float damage, ExactValue factor) {
        return Math.min(MAX_DEFLECT_DEGREES, damage * DEFLECT_DEGREES_PER_HP) * ReworkWorldAmounts.hp(factor);
    }

    static Vec3 deflect(Vec3 d, double degrees, double azimuthDegrees) {
        d = d.normalize();
        Vec3 up = Math.abs(d.y) > .99 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = d.cross(up).normalize();
        Vec3 v = u.cross(d).normalize();
        double az = Math.toRadians(azimuthDegrees);
        Vec3 axis = u.scale(Math.cos(az)).add(v.scale(Math.sin(az))); // Unit, perpendicular to d.
        double t = Math.toRadians(degrees);
        return d.scale(Math.cos(t)).add(axis.cross(d).scale(Math.sin(t))).normalize();
    }

    private static float hp(ExactValue value) { return ReworkWorldAmounts.hp(value); }
    private static void requireThread(ServerPlayer caster) {
        if (caster == null || caster.getServer() == null || !caster.getServer().isSameThread())
            throw new IllegalStateException("Channels require the authoritative server thread");
    }
}
