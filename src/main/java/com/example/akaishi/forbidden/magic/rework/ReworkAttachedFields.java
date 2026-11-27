package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkPlacements.Result;
import com.example.akaishi.forbidden.magic.rework.ReworkPlacements.Status;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 附旋 (batch 3, 2026-11-27): a prepaid 旋 field that follows the attached body.
 * The whole B is bought at the ready tick and handed to a released carrier; every frozen pulse re-selects inside the
 * cylinder around the body's current feet (same table, split and caps as 置旋, see {@link ReworkFields}).
 * The field ends (unspent B discarded, never refunded) when the body dies, is removed, changes level or sits in an
 * unloaded chunk. Conservative first version: the anchor is another legal body in range and sight (never the caster),
 * only the default target mode is admitted. Server-only; no packet/command endpoint.
 */
public final class ReworkAttachedFields {
    private static final Set<String> WORDS = Set.of(WordKey.ATTACH.label(), WordKey.VORTEX.label(),
            WordKey.STRIKE.label(), WordKey.ERODE.label(), WordKey.HEAL.label(), WordKey.SIPHON.label(), WordKey.BIND.label(),
            WordKey.SUSTAIN.label(), WordKey.EXPAND.label(), WordKey.FOCUS.label(), WordKey.REACH.label());
    private static final Map<UUID, List<Cast>> ACTIVE = new HashMap<>();

    private ReworkAttachedFields() {}

    public static final class Cast {
        private final ServerPlayer caster; private final InteractionHand hand; private final MagicState state;
        private final ReworkCastSessions.Session session; private final LivingEntity target;
        private final ReworkCompiledPlan plan; private final Vec3 facing; private final ReworkPlanCompiler.Request request;
        private boolean attempted, done; private long lastStep = -1;
        private ReworkFields.State field; private ReworkCastFx.Stream fx; private Result outcome;
        private Cast(ServerPlayer caster, InteractionHand hand, MagicState state, ReworkCastSessions.Session session,
                     LivingEntity target, ReworkCompiledPlan plan, Vec3 facing, ReworkPlanCompiler.Request request) {
            this.caster = caster; this.hand = hand; this.state = state; this.session = session; this.target = target;
            this.plan = plan; this.facing = facing; this.request = request;
        }
        public ReworkCastSessions.Session session() { return session; }
        public ReworkCompiledPlan plan() { return plan; }
        public LivingEntity target() { return target; }
        public ReworkCastSessions.Released carrier() { return field == null ? null : field.carrier; }
        public boolean done() { return done; }
        /** Settlement of the field, null while it is still running. */
        public Result outcome() { return outcome; }
    }

    /** Plans this executor runs completely; everything else is refused before payment. */
    static boolean supported(ReworkCompiledPlan plan) {
        if (plan.syntax().mainDelivery() != MainDelivery.ATTACH || plan.effects().size() != 1) return false;
        for (var word : plan.syntax().normalizedWords()) if (!WORDS.contains(word.label())) return false;
        if (plan.syntax().target() != ReworkSpellNormalizer.TargetMode.DEFAULT) return false;
        return plan.effects().get(0).spatial().footprint() == ReworkSpatialPlan.Footprint.VORTEX && ReworkFields.supported(plan);
    }

    /** Entry choice before compilation: raw tokens only. The compiled plan is still gated by {@link #supported}. */
    static boolean fieldSyntax(ReworkPlanCompiler.Request input) {
        return input.syntax().tokens().stream().anyMatch(t -> t != null && t.contains(WordKey.VORTEX.label()));
    }

    /** Null, before any payment, for unsupported plans, failed admission or an illegal attached body. */
    public static Cast begin(ServerPlayer caster, InteractionHand hand, long intent, ReworkPlanCompiler.Request input,
                             LivingEntity target, ReworkDirectCasts.Authority authority) {
        requireThread(caster); Objects.requireNonNull(hand); Objects.requireNonNull(input);
        Objects.requireNonNull(target); Objects.requireNonNull(authority);
        if (!fieldSyntax(input)) return null;
        MagicState state = MagicStates.state(caster);
        if (state == null) return null;
        ReworkCompiledPlan[] accepted = {null}; Vec3[] facing = {null};
        var checks = new ReworkServerSessions.Checks() {
            public boolean admitted(ServerPlayer player, ReworkCompiledPlan plan) {
                if (!supported(plan) || !authority.admitted(player, plan)) return false;
                // Re-evaluated on every validity check up to payment: the body must still be a legal anchor.
                if (!anchorLegal(player, plan, target) || !authority.target(player, plan.effects().get(0).word().id(), target)) return false;
                if (accepted[0] == null) { accepted[0] = plan; facing[0] = ReworkPlacements.horizontalFacing(player); }
                return true;
            }
            public boolean target(ServerPlayer player, String effectId, UUID id) {
                // Each pulse's bodies are judged as a field selection (not only the attached body).
                var plan = accepted[0];
                if (plan == null || !(player.serverLevel().getEntity(id) instanceof LivingEntity body)) return false;
                var effect = plan.effects().get(0);
                return effect.word().id().equals(effectId) && ReworkProjectiles.legal(player, effect, body)
                        && authority.target(player, effectId, body) && ReworkProjectiles.legal(player, effect, body);
            }
        };
        ReworkCastSessions.Session session;
        try { session = ReworkServerSessions.beginDetached(caster, hand, intent, input, checks); }
        catch (IllegalArgumentException refused) { return null; } // Unsupported or invalid plan: nothing was paid.
        if (session == null || accepted[0] == null) return null;
        return new Cast(caster, hand, state, session, target, accepted[0], facing[0], input);
    }

    /** The attached body: another live body in this level, legal for the effect, within range and in sight. */
    static boolean anchorLegal(ServerPlayer caster, ReworkCompiledPlan plan, LivingEntity target) {
        if (target == caster || !caster.isAlive() || caster.isSpectator()) return false;
        var effect = plan.effects().get(0);
        if (!ReworkProjectiles.legal(caster, effect, target)) return false;
        double range = ReworkWorldAmounts.hp(effect.spatial().range());
        return caster.getEyePosition().distanceToSqr(target.getEyePosition()) <= range * range && caster.hasLineOfSight(target);
    }

    /** Call at the ready tick. Re-checks the body, pays, then launches the following field. */
    public static Result execute(Cast cast) {
        Objects.requireNonNull(cast); requireThread(cast.caster);
        long now = ReworkServerSessions.clock(cast.caster);
        if (cast.attempted) return new Result(Status.REPLAY, 0, ExactValue.ZERO);
        if (now < cast.session.readyTick()) return new Result(Status.WAITING, 0, ExactValue.ZERO);
        cast.attempted = true;
        if (MagicStates.state(cast.caster) != cast.state) return new Result(Status.NOT_PUBLISHED, 0, ExactValue.ZERO);
        var engine = cast.state.reworkSessions();
        if (!anchorLegal(cast.caster, cast.plan, cast.target)) { // Lost before payment: cancel, nothing is bought.
            engine.cancel(cast.session, ReworkCastSessions.Stop.BINDING_INVALID, now);
            return new Result(Status.ANCHOR_LOST, 0, ExactValue.ZERO);
        }
        var carrier = ReworkServerSessions.launch(cast.caster, cast.session);
        if (carrier == null) return new Result(Status.NOT_PUBLISHED, 0, ExactValue.ZERO);
        cast.fx = new ReworkCastFx.Stream(cast.caster, cast.hand, cast.request);
        cast.fx.emit(ReworkCastFx.Phase.COMMIT, cast.target.position(), cast.target.getId(), 0f, (short) 0);
        cast.field = ReworkFields.open(cast.caster, cast.plan, cast.target.position(), null, cast.facing, cast.target, carrier, cast.fx);
        ACTIVE.computeIfAbsent(cast.caster.getUUID(), k -> new ArrayList<>()).add(cast);
        cast.lastStep = now;
        try { step(cast, engine, now); } // Pulse 0 settles on the paid tick.
        catch (RuntimeException error) { close(cast, engine, now, ReworkCastSessions.Stop.ERROR); throw error; }
        return new Result(Status.LAUNCHED, 0, ExactValue.ZERO);
    }

    /** Owner tick, called from {@link ReworkServerSessions#advance} before released deadlines are checked. */
    static void step(ServerPlayer player, long now) {
        List<Cast> casts = ACTIVE.get(player.getUUID());
        if (casts == null) return;
        var state = MagicStates.state(player);
        for (Cast cast : List.copyOf(casts)) {
            if (cast.done || cast.lastStep == now) continue;
            cast.lastStep = now;
            if (state == null || state != cast.state) { cast.done = true; endFx(cast, ReworkCastSessions.Stop.BINDING_INVALID); continue; }
            try { step(cast, state.reworkSessions(), now); }
            catch (RuntimeException error) { close(cast, state.reworkSessions(), now, ReworkCastSessions.Stop.ERROR); throw error; }
        }
        casts.removeIf(c -> c.done);
        if (casts.isEmpty()) ACTIVE.remove(player.getUUID());
    }

    /** Drops every following field of this owner (the engine has already closed their budgets). */
    static void forget(Player player) {
        List<Cast> casts = ACTIVE.remove(player.getUUID());
        if (casts != null) for (Cast cast : casts) {
            cast.done = true;
            if (cast.outcome == null && cast.field != null) cast.outcome = cast.field.result();
            endFx(cast, ReworkCastSessions.Stop.BINDING_INVALID);
        }
    }

    private static void step(Cast cast, ReworkCastSessions engine, long now) {
        if (cast.field.carrier.closed()) { // Deadline or owner validity: the unspent budget is already discarded.
            if (cast.outcome == null) cast.outcome = cast.field.result();
            cast.done = true; endFx(cast, ReworkCastSessions.Stop.COMPLETE); return;
        }
        if (!ReworkFields.tick(cast.field, engine, now)) close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
    }

    private static void close(Cast cast, ReworkCastSessions engine, long now, ReworkCastSessions.Stop reason) {
        cast.done = true;
        if (cast.outcome == null && cast.field != null) cast.outcome = cast.field.result();
        if (cast.field != null && !cast.field.carrier.closed()) engine.finish(cast.field.carrier, now);
        endFx(cast, reason);
    }

    private static void endFx(Cast cast, ReworkCastSessions.Stop reason) {
        if (cast.fx == null) return;
        if (reason != ReworkCastSessions.Stop.COMPLETE) cast.fx.origin(ReworkCastFx.Phase.FAIL, (short) reason.ordinal());
        cast.fx.origin(ReworkCastFx.Phase.STOP, (short) reason.ordinal());
    }

    private static void requireThread(ServerPlayer caster) {
        if (caster == null || caster.getServer() == null || !caster.getServer().isSameThread())
            throw new IllegalStateException("Attached fields require the authoritative server thread");
    }
}
