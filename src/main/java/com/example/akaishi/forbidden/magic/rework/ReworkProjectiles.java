package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import com.example.akaishi.forbidden.magic.projectile.WandProjectileLaunch;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx.TraceEnd;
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
import net.minecraft.world.item.ItemStack;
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
            WordKey.ERODE.label(), WordKey.SEAL.label(), WordKey.MARK.label(), WordKey.SEVER.label(),
            // 汲 (2026-11-27, Q1=A): 投/挥+汲; same single hurt as 击 plus the capped self-restore.
            WordKey.SIPHON.label(), WordKey.GUIDE.label(), WordKey.CHAIN.label(), WordKey.BURST.label(),
            WordKey.ECHO.label(), WordKey.CHARGE.label(), WordKey.BREACH.label(), WordKey.RESTRAIN.label());
    /** 挥 (2026-11-27, Q3=A): words this batch can sweep; 重 only converts 击's impact share (no gravity on 挥). */
    private static final Set<String> SWEEP_WORDS = Set.of(WordKey.SWEEP.label(), WordKey.STRIKE.label(), WordKey.WEIGHT.label(),
            WordKey.SIPHON.label());
    /** 挥 arc: from 60 degrees right of the look frozen at launch to 60 degrees left (about the view's local up axis,
     * so a downward look still reaches low targets), over 4 ticks, sampled every 10 degrees. */
    static final double SWEEP_HALF_DEGREES = 60;
    static final int SWEEP_TICKS = 4, SWEEP_SAMPLES_PER_TICK = 3;
    /** Chest/shoulder pivot below the eye; the wall test runs pivot -> tip before any entity test. */
    static final double SWEEP_PIVOT_DROP = .35;
    /** 绕 (2026-11-27, Q4=A): 绕+击 with optional 叉 only; any other 绕 effect is refused before payment. */
    private static final Set<String> ORBIT_WORDS = Set.of(WordKey.ORBIT.label(), WordKey.STRIKE.label(),
            WordKey.FORK.label(), WordKey.SUSTAIN.label());
    /** One revolution every ORBIT_PERIOD ticks around the caster's current feet, at this fraction of body height. */
    public static final int ORBIT_PERIOD = 40;
    public static final double ORBIT_HEIGHT_FRACTION = .55;
    private static final Map<UUID, List<Cast>> ACTIVE = new HashMap<>();

    static void clearServerState() {
        ACTIVE.clear();
    }

    private record Guidance(UUID target, boolean requiresMark) {}
    private record Echo(Flight flight, Vec3 center, UUID target, long tick) {}
    private record BurstContact(ReworkCastSessions.ContactTicket ticket, LivingEntity target, Vec3 point,
                                long tick, Runnable deliver) {}

    public static final class Cast {
        private final ServerPlayer caster;
        private final InteractionHand hand;
        private final ItemStack wand;
        private final ReworkCompiledPlan[] plan;
        private ReworkCastSessions.Session session;
        private ReworkCastSessions.Released carrier;
        private final List<Flight> flights = new ArrayList<>();
        private final List<Echo> echoes = new ArrayList<>();
        private final List<BurstContact> pending = new ArrayList<>();
        private final Map<UUID, Long> burstDamageTicks = new HashMap<>();
        private int launchedPulses, orbitMask;
        private ReworkWandExit.Exit launchExit;
        private ItemStack launchWandContents;
        ReworkWandCasting.ChargeDeflection chargeDeflection;
        private boolean done;
        private long lastStep = -1;
        private ReworkPlanCompiler.Request request;
        private Guidance guidance;
        private ReworkServerSessions.Checks authority;
        /** The carrier's own visual stream: the session stream closes (STOP) at launch, before any contact. */
        private ReworkCastFx.Stream fx;
        /** R04: one control permit per cast and target, shared by every branch/contact of this cast. */
        private final ReworkControl.Permits permits = new ReworkControl.Permits();
        /** 绕 (Q4=A): a target settles at most once per cast, whichever carrier reaches it first. */
        private final Set<UUID> orbitSettled = new HashSet<>();
        /** 汲 (Q2=A): HP really restored to the caster by this cast session, across every branch and sweep tick. */
        private float siphonHealed;
        private Cast(ServerPlayer caster, InteractionHand hand, ReworkCompiledPlan[] plan) {
            this.caster = caster; this.hand = hand; this.plan = plan;
            this.wand = caster.getItemInHand(hand);
        }
        public ReworkCastSessions.Session session() { return session; }
        public ReworkCompiledPlan plan() { return plan[0]; }
        public ReworkCastSessions.Released carrier() { return carrier; }
        public boolean done() { return done; }
        public int launchedCarriers() { return flights.size(); }
        public float siphonHealed() { return siphonHealed; }
        public int bounces() { int n = 0; for (Flight f : flights) n += f.bounces; return n; }
        public ReworkBudgetLedger.Snapshot budget(String effectId) { return carrier == null ? null : carrier.snapshot(effectId); }
    }

    private static final class Flight {
        final ReworkCompiledPlan.Effect effect;
        final int branch;
        Vec3 pos, vel, traceStart;
        int traceTicks;
        double traveled, guidedRadians;
        int bounces, hits, pulse;
        boolean returning, finished;
        boolean fromOutlet;
        ExactValue factor = ExactValue.ONE;
        final Set<UUID> met = new HashSet<>();
        /** 挥 only: the sight line frozen at launch (null for 投 flights) and the next sweep tick 0..SWEEP_TICKS-1. */
        Vec3 look;
        int sweepTick;
        /** 绕 only: true for an orbit carrier; phase 0 = horizontal look at launch; window [orbitStart, orbitEnd). */
        boolean orbit;
        double orbitYaw;
        long orbitStart, orbitEnd;
        Flight(ReworkCompiledPlan.Effect effect, int branch, Vec3 pos, Vec3 vel) {
            this.effect = effect; this.branch = branch; this.pos = pos; this.vel = vel; this.traceStart = pos;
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
        Guidance[] guidance = {null};
        var gated = new ReworkServerSessions.Checks() {
            public boolean admitted(ServerPlayer player, ReworkCompiledPlan plan) {
                if (!supported(plan) || !authority.admitted(player, plan)) return false;
                if (accepted[0] == null && plan.modifiers().homingDegreesPerTick().signum() > 0) {
                    guidance[0] = acquireGuide(player, plan.effects().get(0), authority);
                    if (guidance[0] == null) return false;
                }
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
        cast.guidance = guidance[0];
        cast.authority = authority;
        ACTIVE.computeIfAbsent(caster.getUUID(), k -> new ArrayList<>()).add(cast);
        return cast;
    }

    private static Guidance acquireGuide(ServerPlayer owner, ReworkCompiledPlan.Effect effect,
                                         ReworkServerSessions.Checks authority) {
        Vec3 eye = owner.getEyePosition();
        LivingEntity aimed = ReworkWandCasting.aimed(owner, hp(effect.spatial().range()));
        if (guideVisible(owner, effect, authority, eye, aimed)) return new Guidance(aimed.getUUID(), false);
        var state = MagicStates.state(owner);
        if (state == null) return null;
        return state.reworkMarks().live(owner, ReworkServerSessions.clock(owner)).stream()
                .filter(mark -> mark.entity() != null && mark.dimension().equals(owner.level().dimension()))
                .map(mark -> owner.serverLevel().getEntity(mark.entity()))
                .filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast)
                .filter(target -> guideVisible(owner, effect, authority, eye, target))
                .min(Comparator.<LivingEntity>comparingDouble(target -> eye.distanceToSqr(target.getBoundingBox().getCenter()))
                        .thenComparing(LivingEntity::getUUID))
                .map(target -> new Guidance(target.getUUID(), true)).orElse(null);
    }

    private static boolean guideVisible(ServerPlayer owner, ReworkCompiledPlan.Effect effect,
                                        ReworkServerSessions.Checks authority, Vec3 from, LivingEntity target) {
        if (target == null || !legal(owner, effect, target)
                || !authority.target(owner, effect.word().id(), target.getUUID()) || !legal(owner, effect, target))
            return false;
        Vec3 point = target.getBoundingBox().getCenter();
        double range = hp(effect.spatial().range());
        return from.distanceToSqr(point) <= range * range
                && WandProjectileLaunch.clipLoadedBlocks(owner.serverLevel(),
                        new ClipContext(from, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner)).equals(point);
    }

    private static LivingEntity guideTarget(Cast cast, ReworkCompiledPlan.Effect effect, Vec3 from, long now) {
        var lock = cast.guidance;
        if (!(cast.caster.serverLevel().getEntity(lock.target()) instanceof LivingEntity target)) return null;
        if (lock.requiresMark()) {
            var state = MagicStates.state(cast.caster);
            if (state == null || !state.reworkMarks().marked(cast.caster, lock.target(), now)) return null;
        }
        return guideVisible(cast.caster, effect, cast.authority, from, target) ? target : null;
    }

    static boolean burstEffect(WordKey word) {
        return word == WordKey.STRIKE || word == WordKey.HEAL || word == WordKey.SIPHON;
    }

    /** Plans this batch can execute completely; everything else must be refused before payment. */
    static boolean supported(ReworkCompiledPlan plan) {
        // 汲 (2026-11-27, Q1=A): the compiler gives 汲 no impact share (击/爆 only), so 重 would be a paid word with no
        // effect (plus gravity on 投); refused before payment on both 投 and 挥.
        if (plan.effects().stream().anyMatch(e -> e.word().label().equals(WordKey.SIPHON.label()))
                && plan.syntax().normalizedWords().stream().anyMatch(w -> w.label().equals(WordKey.WEIGHT.label()))) return false;
        // 挥 (2026-11-27, Q3=A): 挥+击 with optional 重 only; the session gate fixes 击, capacity 1 and one pulse.
        if (plan.syntax().mainDelivery() == MainDelivery.SWEEP)
            return ReworkCastSessions.detached(plan)
                    && plan.syntax().normalizedWords().stream().allMatch(w -> SWEEP_WORDS.contains(w.label()));
        // 绕 (Q4=A): 绕+击 and 绕+击+叉 only (2 or 3 carriers); the session gate fixes one pulse and the 80/160 window.
        if (plan.syntax().mainDelivery() == MainDelivery.ORBIT)
            return ReworkCastSessions.detached(plan)
                    && plan.syntax().normalizedWords().stream().allMatch(w -> ORBIT_WORDS.contains(w.label()));
        if (plan.syntax().mainDelivery() != MainDelivery.PROJECT || plan.effects().size() != 1
                || !ReworkCastSessions.detached(plan)) return false;
        var effect = plan.effects().get(0);
        String label = effect.word().label();
        // 爆 and 标 resolve immediately on a wall. 爆 also stops at the first body, before piercing.
        if ((effect.word().key() == WordKey.BLAST || effect.word().key() == WordKey.MARK)
                && hasWord(plan, WordKey.BOUNCE)) return false;
        if (effect.word().key() == WordKey.BLAST && hasWord(plan, WordKey.PIERCE)) return false;
        boolean seal = label.equals(WordKey.SEAL.label()), mark = label.equals(WordKey.MARK.label());
        if (hasWord(plan, WordKey.CHAIN) && (!(effect.word().key() == WordKey.STRIKE || effect.word().key() == WordKey.HEAL)
                || hasWord(plan, WordKey.BURST) || hasWord(plan, WordKey.PIERCE) || hasWord(plan, WordKey.RETURN))) return false;
        for (var word : plan.syntax().normalizedWords())
            if (!SUPPORTED.contains(word.label())
                    && !((seal || mark || effect.word().key() == WordKey.ERODE) && word.key() == WordKey.SUSTAIN)
                    && !(word.key() == WordKey.RAMP && (effect.schedule().topology() == ReworkSchedule.Topology.BURST
                    || ReworkErode.ramped(effect)))
                    && !(hasWord(plan, WordKey.CHARGE) && word.key() == WordKey.STEADY)) return false;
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
        // 断 (2026-11-27, Q1=A): same single-target gate as 封; nothing removable resists at contact before reservation.
        if (ReworkControl.supported(label) || seal || label.equals(WordKey.SEVER.label()))
            // 封首批: same single-target gate as control; Bosses and abilities outside the table resist at contact.
            // Control batch: single target only; 叉/散/贯 widen the target set and 重 adds impact, both refused here.
            // 重 gives control no impact share (compiler: 击/爆 only) but would still add gravity and a paid word.
            return effect.spatial().footprint() == ReworkSpatialPlan.Footprint.POINT && effect.spatial().targetCapacity() == 1
                    && effect.spatial().branches() == 1 && effect.impactBudgetShare().signum() == 0
                    && plan.syntax().normalizedWords().stream().noneMatch(w -> w.label().equals(WordKey.WEIGHT.label()));
        if (!Set.of(WordKey.STRIKE.label(), WordKey.BLAST.label(), WordKey.HEAL.label(), WordKey.SIPHON.label()).contains(label)) return false;
        var footprint = effect.spatial().footprint();
        return label.equals(WordKey.BLAST.label()) ? footprint == ReworkSpatialPlan.Footprint.BLAST
                : footprint == ReworkSpatialPlan.Footprint.POINT;
    }

    private static boolean hasWord(ReworkCompiledPlan plan, WordKey word) {
        return plan.syntax().normalizedWords().stream().anyMatch(entry -> entry.key() == word);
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
        if (cast.launchExit != null) {
            var effect = cast.plan().effects().get(0);
            if (effect.schedule().topology() == ReworkSchedule.Topology.BURST)
                releaseDuePulses(cast, effect, now);
        }
        settlePending(cast, engine, now);
        boolean active = false;
        for (Flight flight : cast.flights) {
            if (!flight.finished) {
                if (flight.orbit) orbit(cast, engine, flight, now); // 绕: launch tick is orbit tick 0.
                else if (flight.look != null) sweep(cast, engine, flight, now); // 挥: launch tick is sweep tick 0.
                else advance(cast, engine, flight, now);
            }
            active |= !flight.finished;
        }
        if (active && cast.plan().syntax().mainDelivery() == MainDelivery.ORBIT) {
            int mask = 0;
            for (Flight f : cast.flights) if (!f.finished) mask |= 1 << f.branch;
            var first = cast.flights.get(0);
            if (mask != cast.orbitMask || (now - first.orbitStart) % 20 == 0) {
                cast.orbitMask = mask;
                var center = cast.caster.position().add(0, cast.caster.getBbHeight() * ORBIT_HEIGHT_FRACTION, 0);
                cast.fx.emitFrom(center, ReworkCastFx.Phase.ORBIT, orbitPoint(cast, first, now), -1, 0, (short)mask);
            }
        }
        boolean morePulses = cast.launchExit != null
                && cast.plan().effects().get(0).schedule().topology() == ReworkSchedule.Topology.BURST
                && cast.launchedPulses < cast.plan().effects().get(0).schedule().pulses().size();
        if (!active && !morePulses && cast.echoes.isEmpty() && cast.pending.isEmpty()) close(cast, now);
    }

    private static void settlePending(Cast cast, ReworkCastSessions engine, long now) {
        for (Echo echo : List.copyOf(cast.echoes)) {
            if (now < echo.tick()) continue;
            cast.echoes.remove(echo);
            var level = cast.caster.serverLevel();
            if (now == echo.tick() && level.isLoaded(BlockPos.containing(echo.center())) && !inCollider(level, echo.center())) {
                echo.flight().pulse = 1;
                var target = echo.target() == null ? null : level.getEntity(echo.target());
                if (echo.target() == null || target != null)
                    explode(cast, engine, echo.flight(), echo.center(), target, now);
            }
        }
        for (BurstContact impact : List.copyOf(cast.pending)) {
            if (now < impact.tick()) continue;
            cast.pending.remove(impact);
            LivingEntity target = impact.target();
            if (now == impact.tick() && target.isAlive() && target.level() == cast.caster.level()
                    && clearRay(cast.caster, impact.point(), target.getBoundingBox().getCenter()))
                impact.deliver().run(); // The ticket revalidates target identity and permission.
            else engine.discardContact(impact.ticket(), now);
        }
    }

    /** 挥 launch: same pose/exit admission as 投, then buys the single package and freezes the sight line. */
    private static boolean launchSweep(Cast cast, ReworkCastSessions engine, long now) {
        var effect = cast.plan[0].effects().get(0);
        double radius = hp(effect.spatial().range());
        var exit = ReworkWandExit.exit(cast.caster, cast.hand, radius);
        Vec3 look = cast.caster.getViewVector(1f);
        if (exit == null || !(radius > 0) || !finite(look) || look.lengthSqr() < 1e-8) {
            engine.cancel(cast.session, ReworkCastSessions.Stop.BINDING_INVALID, now); // Nothing paid yet.
            return false;
        }
        var carrier = ReworkServerSessions.launch(cast.caster, cast.session);
        if (carrier == null) return false;
        cast.carrier = carrier;
        cast.fx = new ReworkCastFx.Stream(cast.caster, cast.hand, cast.request);
        cast.fx.emitFrom(exit.outlet(), ReworkCastFx.Phase.COMMIT, exit.outlet(), -1, 0, (short) 0);
        Flight f = new Flight(effect, 0, exit.outlet(), Vec3.ZERO);
        f.look = look.normalize();
        f.fromOutlet = !exit.shortened();
        cast.flights.add(f);
        return true;
    }

    /**
     * One 挥 tick: SWEEP_SAMPLES_PER_TICK rays (tick 0 also takes the start ray). Each ray is clipped pivot -> tip
     * against blocks first; only the open part is searched for bodies. The pivot follows the caster's current eye.
     */
    private static void sweep(Cast cast, ReworkCastSessions engine, Flight f, long now) {
        ServerLevel level = cast.caster.serverLevel();
        double radius = hp(f.effect.spatial().range());
        double stepDegrees = 2 * SWEEP_HALF_DEGREES / (SWEEP_TICKS * SWEEP_SAMPLES_PER_TICK);
        int first = f.sweepTick == 0 ? 0 : f.sweepTick * SWEEP_SAMPLES_PER_TICK + 1;
        int last = (f.sweepTick + 1) * SWEEP_SAMPLES_PER_TICK;
        Vec3 pivot = cast.caster.getEyePosition().subtract(0, SWEEP_PIVOT_DROP, 0);
        boolean clearArc = true;
        for (int i = first; i <= last && !f.finished; i++) {
            // fan() turns toward the caster's left for positive degrees: start at -60 (right), end at +60 (left).
            double degrees = -SWEEP_HALF_DEGREES + i * stepDegrees;
            Vec3 tip = pivot.add(fan(f.look, degrees).scale(radius));
            if (!level.isLoaded(BlockPos.containing(pivot)) || !level.isLoaded(BlockPos.containing(tip))) {
                clearArc = false;
                continue;
            }
            BlockHitResult block = level.clip(new ClipContext(pivot, tip, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cast.caster));
            Vec3 limit = block.getType() == HitResult.Type.MISS ? tip : block.getLocation();
            f.pos = limit;
            f.vel = fan(f.look, degrees + 1).subtract(fan(f.look, degrees - 1)); // Sweep tangent, for 重's knockback.
            sweepContact(cast, engine, f, pivot, limit, now);
            // One extra start ray for the whole sweep. Only join fully sampled, unobstructed spans.
            clearArc &= block.getType() == HitResult.Type.MISS && !f.finished;
            if (i == 0 || f.finished || i == last) {
                boolean fromTip = i == 0 && f.fromOutlet && block.getType() == HitResult.Type.MISS;
                cast.fx.sweepTrace(pivot, f.pos, fromTip, i > 0 && clearArc);
            }
        }
        if (++f.sweepTick >= SWEEP_TICKS) f.finished = true;
    }

    /** Nearest-first along pivot -> limit; a body already touching the pivot counts at distance 0 (point-blank). */
    private static void sweepContact(Cast cast, ReworkCastSessions engine, Flight f, Vec3 pivot, Vec3 limit, long now) {
        List<Map.Entry<Double, Entity>> candidates = new ArrayList<>();
        for (Entity body : cast.caster.serverLevel().getEntities(cast.caster, new AABB(pivot, limit).inflate(1),
                x -> !x.isSpectator() && x.isPickable() && !f.met.contains(x.getUUID()))) {
            AABB box = body.getBoundingBox().inflate(.3);
            if (box.contains(pivot)) candidates.add(Map.entry(0d, body));
            else box.clip(pivot, limit).ifPresent(at -> candidates.add(Map.entry(pivot.distanceToSqr(at), body)));
        }
        candidates.sort(Map.Entry.comparingByKey());
        for (var candidate : candidates) {
            Entity entity = candidate.getValue();
            f.met.add(entity.getUUID());
            // Q3=A: only the first legal target settles; an illegal or non-living body does not stop the blade.
            if (!(entity instanceof LivingEntity target) || !legal(cast.caster, f.effect, target)) continue;
            AABB contactBox = target.getBoundingBox().inflate(.3);
            f.pos = contactBox.contains(pivot) ? pivot : contactBox.clip(pivot, limit).orElse(limit);
            Vec3 direction = f.vel.lengthSqr() > 1e-12 ? f.vel.normalize() : Vec3.ZERO;
            apply(cast, engine, f, target, branchShare(cast, f), direction, f.pos, now);
            f.hits++;
            f.finished = true; // Capacity 1: the sweep ends at its first legal contact.
            return;
        }
    }

    /** 绕 launch: buys the single package, then one carrier per branch, evenly phased from the horizontal look. */
    private static boolean launchOrbit(Cast cast, ReworkCastSessions engine, long now) {
        var effect = cast.plan[0].effects().get(0);
        double radius = hp(effect.spatial().range());
        int window = effect.schedule().windowTicks();
        Vec3 look = cast.caster.getViewVector(1f);
        Vec3 flat = new Vec3(look.x, 0, look.z);
        if (!(radius > 0) || window < 1 || !finite(flat) || flat.lengthSqr() < 1e-8) {
            // A straight-up/down look still has a body yaw; fall back to it rather than refusing.
            flat = Vec3.directionFromRotation(0, cast.caster.getYRot());
            flat = new Vec3(flat.x, 0, flat.z);
        }
        if (!(radius > 0) || window < 1 || !finite(flat) || flat.lengthSqr() < 1e-8
                || !cast.caster.serverLevel().isLoaded(cast.caster.blockPosition())) {
            engine.cancel(cast.session, ReworkCastSessions.Stop.BINDING_INVALID, now); // Nothing paid yet.
            return false;
        }
        Vec3 origin = ReworkWandExit.castPoint(cast.caster, cast.hand);
        var carrier = ReworkServerSessions.launch(cast.caster, cast.session);
        if (carrier == null) return false;
        cast.carrier = carrier;
        cast.fx = new ReworkCastFx.Stream(cast.caster, cast.hand, cast.request);
        double yaw = Math.atan2(flat.z, flat.x);
        int branches = effect.spatial().branches();
        for (int branch = 0; branch < branches; branch++) {
            Flight f = new Flight(effect, branch, Vec3.ZERO, Vec3.ZERO);
            f.orbit = true; f.orbitYaw = yaw; f.orbitStart = now; f.orbitEnd = now + window;
            f.pos = orbitPoint(cast, f, now);
            cast.flights.add(f);
        }
        // Keep the launch at the hand. The orbit mask still uses the caster-centred collision positions.
        cast.fx.emitFrom(origin, ReworkCastFx.Phase.COMMIT, cast.flights.get(0).pos, -1, 0, (short) 0);
        return true;
    }

    /** Carrier position at {@code now}: around the caster's current feet, one revolution per ORBIT_PERIOD ticks. */
    private static Vec3 orbitPoint(Cast cast, Flight f, long now) {
        Vec3 dir = orbitDirection(f, now);
        double radius = hp(f.effect.spatial().range());
        Vec3 feet = cast.caster.position();
        return new Vec3(feet.x + dir.x * radius, feet.y + cast.caster.getBbHeight() * ORBIT_HEIGHT_FRACTION, feet.z + dir.z * radius);
    }

    static Vec3 orbitDirection(Flight f, long now) {
        double angle = f.orbitYaw + 2 * Math.PI * ((double) Math.floorMod(now - f.orbitStart, ORBIT_PERIOD) / ORBIT_PERIOD
                + (double) f.branch / f.effect.spatial().branches());
        return new Vec3(Math.cos(angle), 0, Math.sin(angle));
    }

    /**
     * One 绕 tick: the carrier moves along the chord from last tick's point to this tick's. A carrier whose point is
     * inside a collider, or whose chord meets a block, settles nothing on the blocked part. First legal contact settles
     * this carrier's share and ends it; each target settles once per cast across all carriers.
     */
    private static void orbit(Cast cast, ReworkCastSessions engine, Flight f, long now) {
        ServerLevel level = cast.caster.serverLevel();
        Vec3 from = f.pos, to = orbitPoint(cast, f, now);
        f.pos = to;
        Vec3 tangent = to.subtract(from);
        if (tangent.lengthSqr() > 1e-12) f.vel = tangent;
        else f.vel = orbitDirection(f, now + 1).subtract(orbitDirection(f, now));
        if (level.isLoaded(BlockPos.containing(from)) && level.isLoaded(BlockPos.containing(to)) && !inCollider(level, to)
                && !inCollider(level, from)) {
            Vec3 limit = to;
            if (from.distanceToSqr(to) > 1e-12) {
                BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cast.caster));
                if (block.getType() != HitResult.Type.MISS) limit = block.getLocation();
            }
            orbitContact(cast, engine, f, from, limit, now);
        }
        if (now + 1 >= f.orbitEnd) f.finished = true;
    }

    static boolean inCollider(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (shape.isEmpty()) return false;
        Vec3 local = at.subtract(pos.getX(), pos.getY(), pos.getZ());
        for (AABB box : shape.toAabbs()) if (box.inflate(1e-7).contains(local)) return true;
        return false;
    }

    private static void orbitContact(Cast cast, ReworkCastSessions engine, Flight f, Vec3 from, Vec3 limit, long now) {
        List<Map.Entry<Double, Entity>> candidates = new ArrayList<>();
        for (Entity body : cast.caster.serverLevel().getEntities(cast.caster, new AABB(from, limit).inflate(1),
                x -> !x.isSpectator() && x.isPickable() && !cast.orbitSettled.contains(x.getUUID()))) {
            AABB box = body.getBoundingBox().inflate(.3);
            if (box.contains(from)) candidates.add(Map.entry(0d, body));
            else box.clip(from, limit).ifPresent(at -> candidates.add(Map.entry(from.distanceToSqr(at), body)));
        }
        candidates.sort(Map.Entry.comparingByKey());
        for (var candidate : candidates) {
            // An illegal or non-living body does not stop a ring carrier; it is simply passed.
            if (!(candidate.getValue() instanceof LivingEntity target) || !legal(cast.caster, f.effect, target)) continue;
            Vec3 direction = f.vel.lengthSqr() > 1e-12 ? f.vel.normalize() : Vec3.ZERO;
            cast.orbitSettled.add(target.getUUID());
            var box = target.getBoundingBox().inflate(.3);
            apply(cast, engine, f, target, branchShare(cast, f), direction,
                    box.contains(from) ? from : box.clip(from,limit).orElse(limit), now);
            f.hits++;
            f.finished = true; // Q4=A: each carrier settles its own share on first legal contact, then disappears.
            return;
        }
    }

    private static boolean launch(Cast cast, ReworkCastSessions engine, long now) {
        var plan = cast.plan[0];
        if (plan.syntax().mainDelivery() == MainDelivery.SWEEP) return launchSweep(cast, engine, now);
        if (plan.syntax().mainDelivery() == MainDelivery.ORBIT) return launchOrbit(cast, engine, now);
        var effect = plan.effects().get(0);
        double range = hp(effect.spatial().range()), speed = hp(effect.spatial().speed());
        var exit = ReworkWandExit.exit(cast.caster, cast.hand, range);
        if (exit == null || !(speed > 0)) {
            engine.cancel(cast.session, ReworkCastSessions.Stop.BINDING_INVALID, now); // Nothing paid yet.
            return false;
        }
        if (cast.guidance != null && guideTarget(cast, effect, exit.outlet(), now) == null) {
            engine.cancel(cast.session, ReworkCastSessions.Stop.BINDING_INVALID, now);
            return false;
        }
        var carrier = ReworkServerSessions.launch(cast.caster, cast.session);
        if (carrier == null) return false;
        cast.carrier = carrier;
        cast.fx = new ReworkCastFx.Stream(cast.caster, cast.hand, cast.request);
        cast.fx.emitFrom(exit.outlet(), ReworkCastFx.Phase.COMMIT, exit.outlet(), -1, 0, (short) 0);
        if (effect.schedule().topology() == ReworkSchedule.Topology.BURST) {
            cast.launchExit = exit;
            cast.launchWandContents = ReworkServerSessions.stableContents(cast.wand);
        } else releasePulse(cast, effect, exit, 0);
        return true;
    }

    private static void releaseDuePulses(Cast cast, ReworkCompiledPlan.Effect effect, long now) {
        var pulses = effect.schedule().pulses();
        // An observed change ends the remaining emission schedule even if the wand is restored before the next shot.
        if (cast.launchedPulses > 0 && cast.launchedPulses < pulses.size()
                && (cast.caster.getItemInHand(cast.hand) != cast.wand
                || !ItemStack.isSameItemSameTags(cast.launchWandContents, ReworkServerSessions.stableContents(cast.wand)))) {
            cast.launchedPulses = pulses.size();
            return;
        }
        while (cast.launchedPulses < pulses.size()) {
            var pulse = pulses.get(cast.launchedPulses);
            long due = cast.carrier.start() + pulse.tickOffset();
            if (now < due) return;
            cast.launchedPulses++;
            if (now != due) continue;
            var exit = pulse.index() == 0 ? cast.launchExit
                    : ReworkWandExit.exit(cast.caster, cast.hand, hp(effect.spatial().range()));
            if (exit == null) {
                cast.launchedPulses = pulses.size();
                return;
            }
            if (pulse.index() != 0)
                cast.fx.emitFrom(exit.outlet(), ReworkCastFx.Phase.PULSE, exit.outlet(), -1, 0, (short) pulse.index());
            releasePulse(cast, effect, exit, pulse.index());
        }
    }

    private static void releasePulse(Cast cast, ReworkCompiledPlan.Effect effect, ReworkWandExit.Exit exit, int pulse) {
        int branches = effect.spatial().branches();
        double speed = hp(effect.spatial().speed());
        Vec3 aim = ReworkRestraint.initialDirection(cast.plan(), cast.carrier.intent(), cast.caster.getUUID(), exit.direction());
        if (pulse == 0 && cast.chargeDeflection != null && cast.chargeDeflection.degrees > 0)
            aim = ReworkChannels.deflect(aim, cast.chargeDeflection.degrees, cast.chargeDeflection.azimuth);
        ReworkRestraint.castAlarm(cast.caster, cast.plan(), exit.outlet());
        for (int branch = 0; branch < branches; branch++) {
            double degrees = branches == 1 ? 0 : SCATTER_DEGREES * (branch - (branches - 1) / 2.0);
            Vec3 direction = fan(aim, degrees);
            Flight flight = new Flight(effect, branch, exit.outlet(), direction.scale(speed));
            flight.pulse = pulse;
            flight.fromOutlet = !exit.shortened();
            cast.flights.add(flight);
        }
    }

    private static void advance(Cast cast, ReworkCastSessions engine, Flight f, long now) {
        var plan = cast.plan[0];
        ServerLevel level = cast.caster.serverLevel();
        double gravity = hp(plan.modifiers().gravityPerTickSquared());
        if (gravity > 0) f.vel = f.vel.add(0, -gravity, 0);
        if (cast.guidance != null && !f.returning && !f.met.contains(cast.guidance.target()))
            steer(cast, f, now);
        double range = hp(f.effect.spatial().range());
        boolean returns = plan.modifiers().returnPathLimit().signum() > 0;
        double pathLimit = returns ? hp(plan.modifiers().returnPathLimit()) : range;
        double segmentLimit = (returns && !f.returning ? Math.min(range, pathLimit) : pathLimit) - f.traveled;
        double length = f.vel.length();
        if (segmentLimit <= 1e-9 || !Double.isFinite(length) || length < 1e-6) {
            if (returns && !f.returning && f.traveled < pathLimit && Double.isFinite(length) && length >= 1e-6) { turn(cast, f); return; }
            flushPendingTrace(cast, f);
            f.finished = true; return;
        }
        Vec3 step = length > segmentLimit ? f.vel.scale(segmentLimit / length) : f.vel;
        Vec3 end = f.pos.add(step);
        if (!level.isLoaded(BlockPos.containing(end)) || !level.isLoaded(BlockPos.containing(f.pos))) {
            flushPendingTrace(cast, f);
            f.finished = true; return;
        }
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
            flushTrace(cast, f, from, switch (outcome) {
                case STOP -> TraceEnd.CONTACT;
                case TURN -> TraceEnd.TURN;
                case CONTINUE -> TraceEnd.PIERCE;
            });
            if (outcome == Outcome.STOP) { f.finished = true; return; }
            if (outcome == Outcome.TURN) { f.pos = from; turn(cast, f); return; }
        }
        f.traveled += from.distanceTo(limit);
        if (wall) {
            Vec3 normal = Vec3.atLowerCornerOf(block.getDirection().getNormal());
            Vec3 air = block.getLocation().add(normal.scale(FACE_OFFSET));
            if (f.effect.word().label().equals(WordKey.MARK.label())) {
                flushTrace(cast, f, limit, TraceEnd.CONTACT);
                // 投标 that meets a block before any entity marks that block position and stops.
                markBlock(cast, engine, f, block.getBlockPos(), air, now);
                f.finished = true; return;
            }
            if (f.effect.word().label().equals(WordKey.BLAST.label())) {
                flushTrace(cast, f, limit, TraceEnd.CONTACT);
                if (open(level, air)) blastContact(cast, engine, f, air, null, now);
                f.finished = true; return;
            }
            if (f.bounces < plan.modifiers().maximumBounces() && open(level, air)) {
                // R05: v' = v - 2(v.n)n at speed factor 1; remaining shares x0.85; path and deadline continue.
                Vec3 reflected = f.vel.subtract(normal.scale(2 * f.vel.dot(normal)));
                if (!finite(reflected) || reflected.lengthSqr() < 1e-12) {
                    flushTrace(cast, f, limit, TraceEnd.CONTACT);
                    f.finished = true; return;
                }
                flushTrace(cast, f, limit, TraceEnd.bounce(block.getDirection()));
                f.vel = reflected; f.pos = air; f.bounces++;
                f.factor = f.factor.multiply(plan.modifiers().bounceRemainingFactor());
                if (cast.fx != null) cast.fx.sound(ReworkCastFx.Sound.BOUNCE_WALL, block.getLocation());
                return;
            }
            if (returns && !f.returning && open(level, air)) {
                flushTrace(cast, f, limit, TraceEnd.TURN);
                f.pos = air; turn(cast, f); return;
            }
            flushTrace(cast, f, limit, TraceEnd.CONTACT);
            f.finished = true; return;
        }
        // Batch straight travel only. Never bridge a bounce, turn, collision or curved step.
        boolean turning = returns && !f.returning && f.traveled < pathLimit - 1e-9 && f.traveled >= range - 1e-9;
        if (++f.traceTicks >= 2 || gravity > 0 || cast.guidance != null || f.traveled >= pathLimit - 1e-9 || turning)
            flushTrace(cast, f, limit, turning ? TraceEnd.TURN : TraceEnd.FLIGHT);
        f.pos = end;
        if (f.traveled >= pathLimit - 1e-9) f.finished = true;
        else if (turning) turn(cast, f);
    }

    private static void flushTrace(Cast cast, Flight flight, Vec3 end, TraceEnd kind) {
        if (cast.fx != null) cast.fx.projectileTrace(flight.traceStart, end, flight.pulse, flight.branch,
                flight.fromOutlet, flight.returning, kind);
        // The first contact may force a zero-length flush. Never mark the following reflection as a launch.
        flight.fromOutlet = false;
        flight.traceStart = end;
        flight.traceTicks = 0;
    }

    private static void flushPendingTrace(Cast cast, Flight flight) {
        if (flight.traceTicks > 0 && flight.traceStart.distanceToSqr(flight.pos) > 1e-8)
            flushTrace(cast, flight, flight.pos, TraceEnd.FLIGHT);
    }

    private static void steer(Cast cast, Flight flight, long now) {
        var limits = cast.plan().modifiers();
        double left = Math.toRadians(hp(limits.homingTotalDegrees())) - flight.guidedRadians;
        double speed = flight.vel.length();
        if (left <= 1e-9 || speed < 1e-6 || !Double.isFinite(speed)) return;
        LivingEntity target = guideTarget(cast, flight.effect, flight.pos, now);
        if (target == null) return;
        Vec3 toTarget = target.getBoundingBox().getCenter().subtract(flight.pos);
        if (toTarget.lengthSqr() < 1e-12) return;
        Vec3 forward = flight.vel.scale(1 / speed), desired = toTarget.normalize();
        double dot = clamp(forward.dot(desired), -1, 1);
        double turn = Math.min(Math.acos(dot), Math.min(left, Math.toRadians(hp(limits.homingDegreesPerTick()))));
        if (turn <= 1e-9) return;
        Vec3 tangent = desired.subtract(forward.scale(dot));
        if (tangent.lengthSqr() < 1e-12) {
            // Choose a stable steering plane for an exactly opposite target.
            Vec3 axis = Math.abs(forward.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
            tangent = axis.cross(forward);
        }
        flight.vel = forward.scale(Math.cos(turn)).add(tangent.normalize().scale(Math.sin(turn))).scale(speed);
        flight.guidedRadians += turn;
    }

    /** 标 on a block position: same admission/reserve/deliver order as an entity contact, keyed by the position. */
    private static void markBlock(Cast cast, ReworkCastSessions engine, Flight f, BlockPos pos, Vec3 at, long now) {
        var state = MagicStates.state(cast.caster);
        if (state == null) return;
        var marks = state.reworkMarks();
        int ticks = f.effect.output().finalDurationTicks();
        // Keep the mark keyed to the block, but paint its receipt just outside the struck face.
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
        if (label.equals(WordKey.BLAST.label())) { blastContact(cast, engine, f, at, entity, now); return Outcome.STOP; }
        if (!legal(cast.caster, f.effect, target)) return Outcome.STOP; // An ally/protected body stops it, no effect.
        var plan = cast.plan[0];
        if (hasWord(plan, WordKey.CHAIN)) {
            chain(cast, engine, f, target, now);
            return Outcome.STOP;
        }
        boolean pierce = plan.syntax().normalizedWords().stream().anyMatch(w -> w.label().equals(WordKey.PIERCE.label()));
        int capacity = f.effect.spatial().targetCapacity();
        ExactValue amount = branchShare(cast, f);
        if (pierce) amount = amount.divide(capacity);
        Vec3 direction = f.vel.lengthSqr() > 1e-12 ? f.vel.normalize() : Vec3.ZERO;
        apply(cast, engine, f, target, amount, direction, at, now);
        f.hits++;
        if (pierce && f.hits < capacity) return Outcome.CONTINUE;
        boolean returns = plan.modifiers().returnPathLimit().signum() > 0;
        if (returns && !f.returning) return Outcome.TURN;
        return Outcome.STOP;
    }

    private static void blastContact(Cast cast, ReworkCastSessions engine, Flight f, Vec3 at, Entity first, long now) {
        UUID selected = explode(cast, engine, f, at, first, now);
        if (f.effect.schedule().topology() == ReworkSchedule.Topology.ECHO
                && (!cast.plan().syntax().single() || selected != null)) {
            int delay = f.effect.schedule().pulses().get(1).tickOffset();
            if (delay < cast.carrier.deadline() - now) {
                cast.echoes.add(new Echo(f, at, selected, now + delay));
                cast.fx.emit(ReworkCastFx.Phase.ECHO, at, -1, 0, (short)delay);
            }
        }
    }

    private static void chain(Cast cast, ReworkCastSessions engine, Flight flight, LivingEntity first, long now) {
        var effect = flight.effect;
        int capacity = effect.spatial().targetCapacity();
        ExactValue falloff = ExactValue.decimal(".7");
        ExactValue totalWeight = ExactValue.ZERO, weight = ExactValue.ONE;
        for (int jump = 0; jump < capacity; jump++) {
            totalWeight = totalWeight.add(weight);
            weight = weight.multiply(falloff);
        }
        ExactValue amount = branchShare(cast, flight).divide(totalWeight);
        LivingEntity target = first;
        LivingEntity previousBody = null;
        Vec3 previous = null;
        Vec3 from = flight.vel.normalize();
        for (int jump = 0; jump < capacity && target != null; jump++) {
            UUID id = target.getUUID();
            if (legal(cast.caster, effect, target) && cast.authority.target(cast.caster, effect.word().id(), id)
                    && legal(cast.caster, effect, target)) {
                Vec3 point = target.getBoundingBox().getCenter();
                if (previous != null && cast.fx != null)
                    cast.fx.link(previous, previousBody, point, target, jump);
                previousBody = target;
                previous = point;
                flight.met.add(id);
                apply(cast, engine, flight, target, amount, from, point, now);
                if (jump + 1 == capacity) return;
                target = cast.caster.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(point, point).inflate(8),
                                next -> !flight.met.contains(next.getUUID()) && legal(cast.caster, effect, next)
                                        && next.getBoundingBox().getCenter().distanceToSqr(point) <= 64
                                        && cast.authority.target(cast.caster, effect.word().id(), next.getUUID())
                                        && clearRay(cast.caster, point, next.getBoundingBox().getCenter())).stream()
                        .min(Comparator.<LivingEntity>comparingDouble(next -> next.getBoundingBox().getCenter().distanceToSqr(point))
                                .thenComparing(LivingEntity::getUUID)).orElse(null);
                if (target != null) from = target.getBoundingBox().getCenter().subtract(point).normalize();
                amount = amount.multiply(falloff);
            } else return;
        }
    }

    private static boolean clearRay(ServerPlayer caster, Vec3 from, Vec3 to) {
        return WandProjectileLaunch.clipLoadedBlocks(caster.serverLevel(),
                new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).equals(to);
    }

    /** 爆 (matrix section 3): nearest-box distance d, w=max(0,1-d/R), damage_i = B*w_i/max(1,sum w); walls occlude. */
    private static UUID explode(Cast cast, ReworkCastSessions engine, Flight f, Vec3 center, Entity first, long now) {
        ServerLevel level = cast.caster.serverLevel();
        double radius = hp(f.effect.spatial().radius());
        // 你 (v3_3, 2026-11-27): no splash. Only the body the carrier met (or the nearest one at a block impact)
        // settles, under the same frozen radius, weight rule and share; range and budget never change.
        boolean single = cast.plan[0].syntax().single();
        int capacity = single ? 1 : f.effect.spatial().targetCapacity();
        if (!(radius > 0)) return null;
        if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.HIT, center, -1, 1f, (short) 0);
        record Candidate(LivingEntity target, double distance, ExactValue weight) {}
        List<Candidate> candidates = new ArrayList<>();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius + 1),
                e -> e != cast.caster && !e.isSpectator() && (!single || first == null || e == first))) {
            AABB box = target.getBoundingBox();
            Vec3 nearest = new Vec3(clamp(center.x, box.minX, box.maxX), clamp(center.y, box.minY, box.maxY), clamp(center.z, box.minZ, box.maxZ));
            double distance = center.distanceTo(nearest);
            if (distance > radius) continue;
            Vec3 sample = box.getCenter();
            if (center.distanceToSqr(sample) > 1e-8 && !clearRay(cast.caster, center, sample)) continue;
            if (!legal(cast.caster, f.effect, target)) continue; // Excluded entirely, never counted in the split.
            double w = Math.max(0, 1 - distance / radius);
            if (w <= 0) continue;
            candidates.add(new Candidate(target, distance, ReworkWorldAmounts.binary((float) w)));
        }
        candidates.sort(Comparator.comparingDouble(Candidate::distance).thenComparing(c -> c.target().getUUID()));
        candidates = cast.carrier.eligibleTargets(candidates, capacity, c -> c.target().getUUID());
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
        return single && !candidates.isEmpty() ? candidates.get(0).target().getUUID() : null;
    }

    /** One reserved contact node: commit first, then the native hurt/heal; 重 splits the share into knockback. */
    private static void apply(Cast cast, ReworkCastSessions engine, Flight f, LivingEntity target, ExactValue amount,
                              Vec3 direction, long now) {
        apply(cast, engine, f, target, amount, direction, target.getBoundingBox().getCenter(), now);
    }

    private static void apply(Cast cast, ReworkCastSessions engine, Flight f, LivingEntity target, ExactValue amount,
                              Vec3 direction, Vec3 contact, long now) {
        String id = f.effect.word().id();
        boolean erode = f.effect.word().label().equals(WordKey.ERODE.label());
        ReworkErode.Origin origin = erode ? new ReworkErode.Origin(cast.carrier.intent(), cast.carrier.start()) : null;
        if (erode && ReworkErode.preview(cast.caster.getUUID(), origin, target, hp(amount), now) != ReworkErode.Outcome.APPLIED) {
            // Instance limit / weaker replacement: resisted before the node is reserved, so nothing is spent.
            if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.RESISTED, contact, target.getId(), 0f, (short) 0);
            return;
        }
        boolean seal = f.effect.word().label().equals(WordKey.SEAL.label());
        int sealTicks = f.effect.output().finalDurationTicks();
        // 封 (Q1=A): only the ability threshold is reserved; surplus points stay unreserved and return with the ledger.
        // Outside the table, Boss, too few points or a no-later re-seal: resisted before reservation, nothing spent.
        ExactValue sealCost = seal ? ReworkSeal.preview(cast.caster, target, amount, sealTicks, now) : null;
        if (seal && sealCost == null) {
            if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.RESISTED, contact, target.getId(), 0f, (short) 0);
            return;
        }
        // 标 (Q4=A): a 9th live mark, or a re-mark that would not end later, resists before reservation.
        boolean mark = f.effect.word().label().equals(WordKey.MARK.label());
        int markTicks = f.effect.output().finalDurationTicks();
        var marks = mark ? MagicStates.state(cast.caster).reworkMarks() : null;
        if (mark && !marks.canMark(cast.caster, target.getUUID(), null, markTicks, now)) {
            if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.RESISTED, contact, target.getId(), 0f, (short) 0);
            return;
        }
        // 断 (Q1=A): the priority table at contact; only the used points are reserved, nothing removable spends nothing.
        boolean sever = f.effect.word().label().equals(WordKey.SEVER.label());
        ReworkSever.Plan severPlan = sever ? ReworkSever.plan(target, amount) : null;
        if (sever && severPlan == null) {
            if (cast.fx != null) cast.fx.emit(ReworkCastFx.Phase.RESISTED, contact, target.getId(), 0f, (short) 0);
            return;
        }
        boolean heal = f.effect.word().key() == WordKey.HEAL;
        boolean spaced = !heal && f.effect.schedule().topology() == ReworkSchedule.Topology.BURST;
        long due = spaced ? Math.max(now, cast.burstDamageTicks.getOrDefault(target.getUUID(), now)) : now;
        var ticket = engine.reserveContact(cast.carrier, id, f.pulse, f.branch, target.getUUID(),
                seal ? sealCost : sever ? severPlan.cost() : amount, now, due);
        if (ticket == null) return;
        if (spaced) cast.burstDamageTicks.put(target.getUUID(), due + Math.min(10, cast.carrier.deadline() - due));
        boolean chainHop = hasWord(cast.plan(), WordKey.CHAIN) && f.met.size() > 1;
        Runnable deliver = () -> publishContact(cast, engine, f, target, amount, direction, due == now ? contact : null, due, ticket,
                origin, sealCost, severPlan, marks, markTicks, sealTicks, chainHop);
        if (due == now) deliver.run();
        else cast.pending.add(new BurstContact(ticket, target, contact, due, deliver));
    }

    private static void publishContact(Cast cast, ReworkCastSessions engine, Flight f, LivingEntity target,
                                       ExactValue amount, Vec3 direction, Vec3 contact, long now, ReworkCastSessions.ContactTicket ticket,
                                       ReworkErode.Origin origin, ExactValue sealCost, ReworkSever.Plan severPlan,
                                       ReworkMarks marks, int markTicks, int sealTicks, boolean chainHop) {
        boolean erode = origin != null, seal = sealCost != null, sever = severPlan != null, mark = marks != null;
        boolean heal = f.effect.word().key() == WordKey.HEAL;
        boolean siphon = f.effect.word().label().equals(WordKey.SIPHON.label());
        float restoredBefore = cast.siphonHealed;
        boolean control = ReworkControl.supported(f.effect.word().label());
        boolean[] landed = {false};
        ExactValue impact = heal || control || erode || seal || mark || sever ? ExactValue.ZERO : f.effect.impactBudgetShare();
        engine.deliverContact(ticket, now, () -> {
            if (sever) {
                landed[0] = ReworkSever.apply(target, severPlan) > 0;
                return;
            }
            if (mark) {
                landed[0] = marks.mark(cast.caster, target.getUUID(), null, cast.carrier.intent(), markTicks, now);
                return;
            }
            if (seal) {
                landed[0] = ReworkSeal.apply(cast.caster, target, amount, sealTicks, now) == ReworkSeal.Outcome.APPLIED;
                return;
            }
            if (erode) {
                landed[0] = ReworkErode.apply(cast.caster, origin, target, amount, f.effect, now,
                        cast.plan().modifiers().armorIgnoreRatio()) == ReworkErode.Outcome.APPLIED;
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
            var source = ReworkDamageTypes.source(cast.caster.serverLevel(), cast.caster,
                    f.effect.context().wordInk().id(), cast.plan().modifiers().armorIgnoreRatio());
            if (damage <= 0) return;
            var hit = com.example.akaishi.forbidden.armor.ArmorTraitCombat.directSpell(target, source, damage);
            boolean hurt = hit.accepted();
            landed[0] = hurt;
            if (hurt && siphon)
                cast.siphonHealed += ReworkSiphon.restore(cast.caster, f.effect, target,
                        hit.primaryLoss(), cast.siphonHealed);
            if (hurt && impact.signum() > 0 && direction.horizontalDistanceSqr() > 1e-12) {
                double strength = Math.min(1, hp(amount.multiply(impact)) * KNOCKBACK_PER_HP);
                Vec3 flat = new Vec3(direction.x, 0, direction.z).normalize();
                target.knockback(strength, -flat.x, -flat.z);
            }
        });
        if (cast.fx != null) {
            if (chainHop && landed[0])
                cast.fx.emit(ReworkCastFx.Phase.SOUND, target.getBoundingBox().getCenter(), target.getId(),
                        1, (short) ReworkCastFx.Sound.CHAIN_HOP.ordinal());
            // Same convention as the direct executor: strike/blast HIT, heal APPLIED, a refused native hurt RESISTED.
            var phase = control || erode || seal || mark || sever ? (landed[0] ? ReworkCastFx.Phase.APPLIED : ReworkCastFx.Phase.RESISTED)
                    : !landed[0] ? ReworkCastFx.Phase.RESISTED : heal ? ReworkCastFx.Phase.APPLIED : ReworkCastFx.Phase.HIT;
            // Immediate blows flare where the carrier actually stopped. A delayed hit belongs
            // to the revalidated target, which may have moved since the original contact.
            boolean strike = f.effect.word().key() == WordKey.STRIKE;
            boolean direct = strike || siphon || sever || !landed[0];
            Vec3 anchor = direct && contact != null ? contact : target.getBoundingBox().getCenter();
            short receipt = siphon && cast.siphonHealed > restoredBefore ? ReworkCastFx.SIPHON_RESTORED : 0;
            // A bounced strike and a sweeping blow both need the incoming tangent. 汲 still
            // needs the owner's position for its return stroke.
            if (strike && landed[0] && direction.lengthSqr() > 1e-8)
                cast.fx.emitFrom(anchor.subtract(direction), phase, anchor, target.getId(), 1f, receipt);
            else cast.fx.emit(phase, anchor, target.getId(), landed[0] ? 1f : 0f, receipt);
        }
    }

    /** The branch's equal part of the paid budget, after bounce attenuation. Never more than B in total. */
    private static ExactValue branchShare(Cast cast, Flight f) {
        ExactValue initial = cast.carrier.snapshot(f.effect.word().id()).initial();
        var schedule = f.effect.schedule();
        if (schedule.topology() == ReworkSchedule.Topology.ECHO || schedule.topology() == ReworkSchedule.Topology.BURST)
            initial = initial.multiply(schedule.pulses().get(f.pulse).withinPackageFactor());
        return initial.divide(f.effect.spatial().branches()).multiply(f.factor);
    }

    /** Same relationship rules as {@code ReworkDirectCasts.legalTarget}; physical contact replaces range/LOS. */
    static boolean legal(ServerPlayer caster, ReworkCompiledPlan.Effect effect, LivingEntity target) {
        if (!caster.isAlive() || caster.isSpectator() || target == caster || target.isRemoved() || !target.isAlive()
                || target.isSpectator() || target.level() != caster.level()
                || caster.serverLevel().getEntity(target.getUUID()) != target) return false;
        // 置净 (batch 2, 2026-11-27): 净 removes allies' negatives, so it is judged like 愈 (allied only). 投 never runs 净.
        boolean heal = effect.word().label().equals(WordKey.HEAL.label()) || effect.word().label().equals(WordKey.CLEANSE.label());
        boolean mark = effect.word().label().equals(WordKey.MARK.label());
        boolean sever = effect.word().label().equals(WordKey.SEVER.label());
        boolean allied = ReworkDirectCasts.allied(caster, target);
        // 感 (Q3=A): a concealment this caster's live 感 sees through does not hide the target from its new spells.
        if (heal ? !allied : allied || MagicResolvers.hidden(target) && !ReworkStealth.revealedTo(caster, target)) return false;
        if (!heal) {
            Entity owner = ReworkDirectCasts.owner(caster, target);
            if (ReworkDirectCasts.owned(target) && !(owner instanceof Player)) return false;
            if (owner instanceof Player player && (!caster.getServer().isPvpAllowed() || !caster.canHarmPlayer(player))) return false;
            // 标/断 carry no damage, so damage invulnerability does not refuse them.
            if (!mark && !sever && target.isInvulnerableTo(ReworkDamageTypes.source(caster.serverLevel(), caster, effect.context().wordInk().id()))) return false;
        }
        return true;
    }

    /** Terminal receipt for the carrier stream; idempotent because the stream ignores events after STOP. */
    private static void endFx(Cast cast, ReworkCastSessions.Stop reason) {
        if (cast.fx == null) return;
        if (reason != ReworkCastSessions.Stop.COMPLETE) cast.fx.origin(ReworkCastFx.Phase.FAIL, (short) reason.ordinal());
        cast.fx.origin(ReworkCastFx.Phase.STOP, (short) reason.ordinal());
    }

    private static void turn(Cast cast, Flight f) {
        f.returning = true; f.vel = f.vel.scale(-1);
        if (cast.fx != null) cast.fx.sound(ReworkCastFx.Sound.RETURN_TURN, f.pos);
    }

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
