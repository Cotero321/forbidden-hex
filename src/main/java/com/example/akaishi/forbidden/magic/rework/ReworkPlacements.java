package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 置 batch 1: one-shot strike/heal/blast at a fixed anchor (域/环/扩/凝/远). Every anchor check runs at admission,
 * before payment: eye ray hits a block TOP face within range, two blocks of clearance, loaded chunk, interaction
 * permission, and an unobstructed line from the real wand outlet. Durable fields (旋), 延/触 and the rest are refused.
 * Point 置击/置愈 (no 域/环) settle on the nearest legal body in a column above the anchor; an empty column at cast start
 * is refused before payment, while a target that leaves before the ready tick is still paid for (user rules 2026-11-26).
 */
public final class ReworkPlacements {
    public interface Authority {
        boolean admitted(ServerPlayer caster, ReworkCompiledPlan plan);
        boolean target(ServerPlayer caster, String effectId, LivingEntity target);
    }
    public enum Status { WAITING, REPLAY, NOT_PUBLISHED, ANCHOR_LOST, APPLIED, EMPTY }
    public record Result(Status status, int targets, ExactValue spent) {}
    public static final class Cast {
        private final ServerPlayer caster; private final MagicState state;
        private final ReworkCastSessions.Session session; private final Vec3 anchor; private final BlockPos support;
        private final ReworkCompiledPlan plan; private boolean attempted;
        private Cast(ServerPlayer caster, MagicState state, ReworkCastSessions.Session session, Vec3 anchor, BlockPos support,
                     ReworkCompiledPlan plan) {
            this.caster = caster; this.state = state; this.session = session; this.anchor = anchor; this.support = support; this.plan = plan;
        }
        public ReworkCastSessions.Session session() { return session; }
        public Vec3 anchor() { return anchor; }
        public ReworkCompiledPlan plan() { return plan; }
    }
    private static final Set<String> WORDS = Set.of(WordKey.PLACE.label(), WordKey.STRIKE.label(), WordKey.HEAL.label(),
            WordKey.BLAST.label(), WordKey.VOLUME.label(), WordKey.RING.label(), WordKey.EXPAND.label(),
            WordKey.FOCUS.label(), WordKey.REACH.label());
    /** Lift above the support face for blast/LOS origins so a clip never starts inside the anchor block. */
    private static final double LIFT = .1;
    /** 点状置 column above the anchor (provisional values, user 2026-11-26). */
    static final double POINT_RADIUS = .5, POINT_HEIGHT = 2;
    private ReworkPlacements() {}

    /** Null, before any payment, for unsupported plans, failed admission, unusable pose or an illegal anchor. */
    public static Cast begin(ServerPlayer caster, InteractionHand hand, long intent, ReworkPlanCompiler.Request input,
                             Authority authority) {
        requireThread(caster); Objects.requireNonNull(hand); Objects.requireNonNull(input); Objects.requireNonNull(authority);
        if (ReworkWandExit.supported(caster) != ReworkWandExit.Rejection.NONE) return null;
        MagicState state = MagicStates.state(caster);
        if (state == null) return null;
        ReworkCompiledPlan[] accepted = {null}; BlockHitResult[] anchor = {null};
        ReworkCastSessions.Session session;
        try {
            session = ReworkServerSessions.begin(caster, hand, intent, input, new ReworkServerSessions.Checks() {
                public boolean admitted(ServerPlayer player, ReworkCompiledPlan plan) {
                    if (!supported(plan) || !authority.admitted(player, plan)) return false;
                    if (accepted[0] == null) { // Anchor is frozen once, at first admission.
                        var hit = resolveAnchor(player, hand, plan.effects().get(0).spatial().range());
                        if (hit == null) return false;
                        // 点状置: refuse before payment when the column holds no legal target at cast start.
                        if (plan.effects().get(0).spatial().footprint() == ReworkSpatialPlan.Footprint.POINT
                                && select(player, hit.getLocation(), plan.effects().get(0), ExactValue.ONE).isEmpty()) return false;
                        anchor[0] = hit; accepted[0] = plan;
                    }
                    return anchorStillValid(player, anchor[0].getBlockPos());
                }
                public boolean target(ServerPlayer player, String effectId, UUID id) {
                    var plan = accepted[0];
                    if (plan == null || !(player.serverLevel().getEntity(id) instanceof LivingEntity target)) return false;
                    var effect = plan.effects().get(0);
                    return effect.word().id().equals(effectId) && ReworkProjectiles.legal(player, effect, target)
                            && authority.target(player, effectId, target) && ReworkProjectiles.legal(player, effect, target);
                }
            });
        } catch (IllegalArgumentException refused) { return null; } // Unsupported or invalid plan: nothing was paid.
        if (session == null || accepted[0] == null) return null;
        return new Cast(caster, state, session, anchor[0].getLocation(), anchor[0].getBlockPos(), accepted[0]);
    }

    /** Plans batch 1 executes completely; everything else is refused before payment. */
    static boolean supported(ReworkCompiledPlan plan) {
        if (plan.syntax().mainDelivery() != MainDelivery.PLACE || plan.effects().size() != 1
                || plan.price().packages().size() != 1) return false;
        for (var word : plan.syntax().normalizedWords()) if (!WORDS.contains(word.label())) return false;
        var effect = plan.effects().get(0);
        String label = effect.word().label();
        var footprint = effect.spatial().footprint();
        boolean shape = label.equals(WordKey.BLAST.label()) ? footprint == ReworkSpatialPlan.Footprint.BLAST
                : (label.equals(WordKey.STRIKE.label()) || label.equals(WordKey.HEAL.label()))
                  && (footprint == ReworkSpatialPlan.Footprint.VOLUME || footprint == ReworkSpatialPlan.Footprint.RING
                      || footprint == ReworkSpatialPlan.Footprint.POINT && effect.spatial().targetCapacity() == 1);
        var schedule = effect.schedule();
        return shape && effect.stage() == 0 && effect.spatial().branches() == 1
                && schedule.topology() == ReworkSchedule.Topology.ONCE && schedule.anchor() == ReworkSchedule.Anchor.CAST_COMMIT
                && schedule.startOffsetTicks() == 0 && schedule.pulses().size() == 1
                && effect.output().components().size() == 1 && effect.impactBudgetShare().signum() == 0;
    }

    /** Eye ray picks the point; only a block top face within range, with every placement precondition met. */
    static BlockHitResult resolveAnchor(ServerPlayer player, InteractionHand hand, ExactValue rangeExact) {
        double range = ReworkWorldAmounts.hp(rangeExact);
        if (!(range > 0)) return null;
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 far = eye.add(player.getViewVector(1f).scale(range));
        var hit = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP) return null; // Sides, ceilings, sky.
        if (hit.getLocation().distanceTo(eye) > range + 1e-6) return null;
        BlockPos support = hit.getBlockPos();
        if (!anchorStillValid(player, support)) return null;
        var exit = ReworkWandExit.exit(player, hand, range);
        if (exit == null) return null;
        Vec3 target = hit.getLocation().add(0, LIFT, 0);
        if (level.clip(new ClipContext(exit.outlet(), target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() != HitResult.Type.MISS) return null; // No placing through walls from the wand tip.
        return hit;
    }

    static boolean anchorStillValid(ServerPlayer player, BlockPos support) {
        ServerLevel level = player.serverLevel();
        if (!level.hasChunkAt(support) || !level.hasChunkAt(support.above(2))) return false;
        if (!level.mayInteract(player, support)) return false;
        if (level.getBlockState(support).getCollisionShape(level, support).isEmpty()) return false;
        for (int dy = 1; dy <= 2; dy++) {
            BlockPos p = support.above(dy);
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return false;
        }
        return true;
    }

    /** Call at the ready tick. Pays, then settles every selected target from the frozen anchor. */
    public static Result execute(Cast cast) {
        Objects.requireNonNull(cast); requireThread(cast.caster);
        long now = ReworkServerSessions.clock(cast.caster);
        if (cast.attempted) return new Result(Status.REPLAY, 0, ExactValue.ZERO);
        if (now < cast.session.readyTick()) return new Result(Status.WAITING, 0, ExactValue.ZERO);
        cast.attempted = true;
        if (MagicStates.state(cast.caster) != cast.state) return new Result(Status.NOT_PUBLISHED, 0, ExactValue.ZERO);
        var engine = cast.state.reworkSessions();
        if (!anchorStillValid(cast.caster, cast.support)) { // Broken before payment: cancel, nothing is bought.
            engine.cancel(cast.session, ReworkCastSessions.Stop.BINDING_INVALID, now);
            return new Result(Status.ANCHOR_LOST, 0, ExactValue.ZERO);
        }
        try {
            var grant = ReworkServerSessions.purchase(cast.caster, cast.session);
            if (grant == null) return new Result(Status.NOT_PUBLISHED, 0, ExactValue.ZERO);
            var due = engine.duePulses(grant, now);
            if (due.size() != 1) throw new IllegalStateException("Place consumer expected one frozen due pulse");
            var payload = due.get(0); var effect = payload.effect();
            var stream = ReworkServerSessions.visuals(cast.session);
            if (stream != null) stream.emit(ReworkCastFx.Phase.PULSE, cast.anchor, -1, 1f, (short) 0);
            var shares = select(cast.caster, cast.anchor, effect, payload.amount());
            int landed = 0; ExactValue spent = ExactValue.ZERO;
            boolean heal = effect.word().label().equals(WordKey.HEAL.label());
            for (var share : shares) {
                var target = share.target();
                var ticket = engine.reserve(grant, effect.word().id(), payload.pulse().index(), 0, target.getUUID(), share.amount(), now);
                if (ticket == null) continue;
                boolean[] ok = {false};
                boolean committed = engine.deliver(ticket, now, () -> {
                    float amount = ReworkWorldAmounts.hp(share.amount());
                    if (heal) { float before = target.getHealth(); target.heal(amount); ok[0] = target.getHealth() > before; }
                    else ok[0] = amount > 0 && target.hurt(ReworkDamageTypes.source(cast.caster.serverLevel(), cast.caster,
                            effect.context().wordInk().id()), amount);
                });
                if (!committed) continue;
                spent = spent.add(share.amount());
                if (ok[0]) landed++;
                if (stream != null) {
                    var phase = heal ? ReworkCastFx.Phase.APPLIED : ok[0] ? ReworkCastFx.Phase.HIT : ReworkCastFx.Phase.RESISTED;
                    stream.emit(phase, target.getBoundingBox().getCenter(), target.getId(), ok[0] ? 1f : 0f, (short) 0);
                }
            }
            return new Result(shares.isEmpty() ? Status.EMPTY : Status.APPLIED, landed, spent);
        } catch (RuntimeException error) {
            engine.cancel(cast.session, ReworkCastSessions.Stop.ERROR, now);
            throw error;
        }
    }

    record Share(LivingEntity target, ExactValue amount) {}

    /** Footprint test, origin-LOS, legality, nearest-first capacity cut, then the split of the pulse amount. */
    static List<Share> select(ServerPlayer caster, Vec3 anchor, ReworkCompiledPlan.Effect effect, ExactValue total) {
        ServerLevel level = caster.serverLevel();
        var spatial = effect.spatial();
        var footprint = spatial.footprint();
        boolean point = footprint == ReworkSpatialPlan.Footprint.POINT;
        double radius = point ? POINT_RADIUS : ReworkWorldAmounts.hp(spatial.radius());
        if (!(radius > 0)) return List.of();
        double height = footprint == ReworkSpatialPlan.Footprint.BLAST ? 0 : point ? POINT_HEIGHT
                : ReworkWorldAmounts.hp(spatial.dimensions().get("height"));
        double inner = footprint == ReworkSpatialPlan.Footprint.RING ? ReworkWorldAmounts.hp(spatial.dimensions().get("innerRadius")) : 0;
        Vec3 base = anchor;
        Vec3 origin = footprint == ReworkSpatialPlan.Footprint.BLAST ? base.add(0, LIFT, 0) : base.add(0, Math.min(.5, height / 2), 0);
        record Candidate(LivingEntity target, double distance, ExactValue weight) {}
        List<Candidate> found = new ArrayList<>();
        AABB search = new AABB(base, base).inflate(radius + 1).expandTowards(0, height, 0);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, search, e -> e != caster && !e.isSpectator())) {
            AABB box = target.getBoundingBox();
            double distance; ExactValue weight;
            if (footprint == ReworkSpatialPlan.Footprint.BLAST) {
                Vec3 nearest = new Vec3(clamp(origin.x, box.minX, box.maxX), clamp(origin.y, box.minY, box.maxY), clamp(origin.z, box.minZ, box.maxZ));
                distance = origin.distanceTo(nearest);
                if (distance > radius) continue;
                double w = Math.max(0, 1 - distance / radius);
                if (w <= 0) continue;
                weight = ReworkWorldAmounts.binary((float) w);
            } else {
                if (box.maxY < base.y || box.minY > base.y + height) continue; // Vertical slab of the field.
                double nx = clamp(base.x, box.minX, box.maxX) - base.x, nz = clamp(base.z, box.minZ, box.maxZ) - base.z;
                distance = Math.sqrt(nx * nx + nz * nz);
                if (distance > radius) continue;
                if (footprint == ReworkSpatialPlan.Footprint.RING) {
                    // Excluded only when the whole box sits inside the inner radius (user rule 2026-11-26).
                    double fx = Math.max(Math.abs(box.minX - base.x), Math.abs(box.maxX - base.x));
                    double fz = Math.max(Math.abs(box.minZ - base.z), Math.abs(box.maxZ - base.z));
                    if (Math.sqrt(fx * fx + fz * fz) <= inner) continue;
                }
                weight = ExactValue.ONE; // 域/环: equal split among the selected legal targets.
            }
            Vec3 sample = box.getCenter();
            if (origin.distanceToSqr(sample) > 1e-8 && level.clip(new ClipContext(origin, sample, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, caster)).getType() != HitResult.Type.MISS) continue;
            if (!ReworkProjectiles.legal(caster, effect, target)) continue; // Never counted in the split.
            found.add(new Candidate(target, distance, weight));
        }
        found.sort(Comparator.comparingDouble(Candidate::distance).thenComparing(c -> c.target().getUUID()));
        if (found.size() > spatial.targetCapacity()) found = new ArrayList<>(found.subList(0, spatial.targetCapacity()));
        if (found.isEmpty()) return List.of();
        ExactValue sum = ExactValue.ZERO;
        for (var c : found) sum = sum.add(c.weight());
        // Blast keeps the projectile rule (falloff, denominator at least 1); fields divide the whole amount.
        ExactValue denominator = footprint == ReworkSpatialPlan.Footprint.BLAST ? sum.max(ExactValue.ONE) : sum;
        List<Share> shares = new ArrayList<>();
        for (var c : found) {
            ExactValue amount = total.multiply(c.weight()).divide(denominator);
            if (amount.signum() > 0) shares.add(new Share(c.target(), amount));
        }
        return List.copyOf(shares);
    }

    private static double clamp(double v, double min, double max) { return v < min ? min : v > max ? max : v; }
    private static void requireThread(ServerPlayer caster) {
        if (caster.getServer() == null || !caster.getServer().isSameThread()) throw new IllegalStateException("Server thread only");
    }
}
