package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.projectile.WandProjectileLaunch;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 置 batch 1: one-shot strike/heal/blast at a fixed anchor (域/环/扩/凝/远). Every anchor check runs at admission,
 * before payment: eye ray hits a block TOP face within range, two blocks of clearance, loaded chunk, interaction
 * permission, and an unobstructed line from the real wand outlet. Durable fields (旋), 触 and the rest are refused.
 * Point 置击/置愈 (no 域/环) settle on the nearest legal body in a column above the anchor; an empty column at cast start
 * is refused before payment, while a target that leaves before the ready tick is still paid for (user rules 2026-11-26).
 * <p>
 * 置扩词 batch 2 (2026-11-27, Q1=A/Q4=A): 蚀/缚/压/净 settle as one snapshot per selected body at the ready tick;
 * 幕/线 are selection geometry; 升 is a 3-block column clipped by a low ceiling. 延 and 坠 hand the paid ledger to an
 * anchor carrier: 延 re-validates and settles 20 ticks later, 坠 drops one carrier from up to 4 blocks above the anchor
 * (clipped by clearance) and settles where it lands or first touches a legal body (爆+坠 blasts there). Whatever the
 * carrier does not spend is discarded at its frozen deadline; nothing is refunded for an empty field.
 */
public final class ReworkPlacements {
    public interface Authority {
        boolean admitted(ServerPlayer caster, ReworkCompiledPlan plan);
        boolean target(ServerPlayer caster, String effectId, LivingEntity target);
    }
    /** {@code LAUNCHED}: 延/坠 paid and handed to the anchor carrier; read {@link Cast#outcome()} once it is done. */
    public enum Status { WAITING, REPLAY, NOT_PUBLISHED, ANCHOR_LOST, APPLIED, EMPTY, LAUNCHED }
    public record Result(Status status, int targets, ExactValue spent) {}
    public static final class Cast {
        private final ServerPlayer caster; private final InteractionHand hand; private final MagicState state;
        private final ReworkCastSessions.Session session; private final Vec3 anchor; private final BlockPos support;
        private final ReworkCompiledPlan plan; private final Vec3 facing; private final ReworkPlanCompiler.Request request;
        private final Authority authority;
        private Set<UUID> occupants = Set.of();
        private LineSpan triggerLine;
        private ReworkTriggers.Host triggerHost;
        private boolean attempted;
        // 延/坠 anchor carrier (batch 2).
        private ReworkCastSessions.Released carrier; private ReworkCastFx.Stream fx;
        private long fireTick, lastStep = -1; private Vec3 drop; private boolean done; private Result outcome;
        private long echoTick;
        private Vec3 echoPoint;
        private UUID echoTarget;
        // 置缚笼: each body settles at most once per cast; one R04 permit per body.
        private final Set<UUID> caged = new HashSet<>(); private final ReworkControl.Permits permits = new ReworkControl.Permits();
        private int cageLanded; private ExactValue cageSpent = ExactValue.ZERO;
        private ReworkCastFx.Stream cageFx;
        // 旋/涛/雨 (batch 3): the prepaid field running on this carrier; null for every other 置 plan.
        private ReworkFields.State field;
        private Cast(ServerPlayer caster, InteractionHand hand, MagicState state, ReworkCastSessions.Session session, Vec3 anchor,
                     BlockPos support, ReworkCompiledPlan plan, Vec3 facing, ReworkPlanCompiler.Request request, Authority authority) {
            this.caster = caster; this.hand = hand; this.state = state; this.session = session; this.anchor = anchor;
            this.support = support; this.plan = plan; this.facing = facing; this.request = request; this.authority = authority;
        }
        public ReworkCastSessions.Session session() { return session; }
        public Vec3 anchor() { return anchor; }
        public ReworkCompiledPlan plan() { return plan; }
        /** Caster's horizontal facing frozen at admission; orients 幕/线. */
        public Vec3 facing() { return facing; }
        public ReworkCastSessions.Released carrier() { return carrier; }
        /** Tick the 延 carrier fires / the 坠 carrier starts falling. */
        public long fireTick() { return fireTick; }
        /** Current 坠 carrier position (null before it starts falling). */
        public Vec3 drop() { return drop; }
        public boolean done() { return done; }
        /** Settlement of a 延/坠 carrier, null while it is still pending. */
        public Result outcome() { return outcome; }
    }
    private static final Set<String> WORDS = Set.of(WordKey.PLACE.label(), WordKey.STRIKE.label(), WordKey.HEAL.label(),
            WordKey.BLAST.label(), WordKey.VOLUME.label(), WordKey.RING.label(), WordKey.EXPAND.label(),
            WordKey.FOCUS.label(), WordKey.REACH.label(), WordKey.ECHO.label(),
            // 影 (2026-11-27, Q3=A): 置影 one decoy state; 续 is admitted only for 影 (see supported()).
            WordKey.DECOY.label(), WordKey.SUSTAIN.label(),
            // 断 (2026-11-27, Q1=A): 置断 walks the priority table on every selected body that holds something removable.
            WordKey.SEVER.label(),
            // 置扩词 batch 2 (2026-11-27, Q1=A/Q4=A): one-shot snapshot 蚀/缚/压/净, 幕/线 geometry, 延/坠/升.
            WordKey.ERODE.label(), WordKey.BIND.label(), WordKey.PRESS.label(), WordKey.CLEANSE.label(),
            WordKey.CURTAIN.label(), WordKey.LINE.label(), WordKey.DELAY.label(), WordKey.FALL.label(), WordKey.RISE.label(),
            // 护/屏/笼 (Q2=A/Q3=A): area ward pool, placed screen, screen cage, bind cage.
            WordKey.WARD.label(), WordKey.SCREEN.label(), WordKey.DOME.label(),
            // 旋/涛/雨 (batch 3, Q1=A): prepaid field carriers for 击/蚀/愈/汲/缚; 疾/滞 only on 涛 (ReworkFields).
            WordKey.VORTEX.label(), WordKey.WAVE.label(), WordKey.RAIN.label(), WordKey.SIPHON.label(),
            WordKey.HASTE.label(), WordKey.LINGER.label());
    /** 置缚笼: lifetime of the bind cage carrier (provisional, matches the 80-tick placed screen of Q3=A). */
    static final int CAGE_TICKS = 80;
    /** Effects that settle on every selected body like an area 击/愈 (batch 1 + batch 2 snapshots). */
    private static final Set<String> SNAPSHOT_EFFECTS = Set.of(WordKey.STRIKE.label(), WordKey.HEAL.label(),
            WordKey.SEVER.label(), WordKey.ERODE.label(), WordKey.BIND.label(), WordKey.PRESS.label(), WordKey.CLEANSE.label());
    /** Lift above the support face for blast/LOS origins so a clip never starts inside the anchor block. */
    private static final double LIFT = .1;
    /** 点状置 column above the anchor (provisional values, user 2026-11-26). */
    static final double POINT_RADIUS = .5, POINT_HEIGHT = 2;
    /** 线: elevation of the capsule axis above the support face. */
    static final double LINE_ELEVATION = .5;
    /** 延: the compiler's fixed 20-tick shift (ReworkPlanCompiler). */
    static final int DELAY_TICKS = 20;
    /** 坠: blocks per tick of the falling carrier and the gap kept below a ceiling. */
    static final double FALL_SPEED = .5, FALL_MARGIN = .1;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Map<UUID, List<Cast>> ACTIVE = new HashMap<>();
    private static final Map<UUID, Cast> WINDUP = new HashMap<>();

    static void clearServerState() {
        ACTIVE.clear();
        WINDUP.clear();
    }
    private ReworkPlacements() {}

    public static boolean castFromHand(ServerPlayer caster, InteractionHand hand, long intent, ReworkPlanCompiler.Request input,
                                       Authority authority) {
        var cast = begin(caster, hand, intent, input, authority);
        if (cast == null) return false;
        WINDUP.put(caster.getUUID(), cast);
        return true;
    }

    /** Null, before any payment, for unsupported plans, failed admission, unusable pose or an illegal anchor. */
    public static Cast begin(ServerPlayer caster, InteractionHand hand, long intent, ReworkPlanCompiler.Request input,
                             Authority authority) {
        requireThread(caster); Objects.requireNonNull(hand); Objects.requireNonNull(input); Objects.requireNonNull(authority);
        if (ReworkWandExit.supported(caster) != ReworkWandExit.Rejection.NONE) return null;
        MagicState state = MagicStates.state(caster);
        if (state == null) return null;
        ReworkCompiledPlan[] accepted = {null}; BlockHitResult[] anchor = {null}; Vec3[] facing = {null};
        ReworkCastSessions.Session session;
        var checks = new ReworkServerSessions.Checks() {
            public boolean admitted(ServerPlayer player, ReworkCompiledPlan plan) {
                if (!supported(plan) || !authority.admitted(player, plan)) return false;
                if (accepted[0] == null) { // Anchor is frozen once, at first admission.
                    var anchorEffect = ReworkTriggers.decoyTemplate(plan) ? ReworkTriggers.hostEffect(plan) : plan.effects().get(0);
                    var hit = resolveAnchor(player, hand, anchorEffect.spatial().range());
                    if (hit == null) return false;
                    Vec3 face = horizontalFacing(player);
                    var effect = plan.effects().get(0);
                    var footprint = effect.spatial().footprint();
                    // 延/坠 (Q4=A): targets are re-checked when the carrier fires or lands, and the prepaid cast is not
                    // refunded for an empty field, so no empty-selection refusal applies to them here.
                    boolean late = released(plan);
                    // 点状置: refuse before payment when the column holds no legal target at cast start.
                    // 你/他 (v3_3, 2026-11-27): an area whose selection is empty (e.g. it covers only the caster) also resists.
                    // 置扩词 (Q1=A): the 蚀/缚/压/净 snapshots and 升 also resist an empty selection before payment.
                    if (!selfKeyed(plan) && !late && (footprint == ReworkSpatialPlan.Footprint.POINT || footprint == ReworkSpatialPlan.Footprint.RISE
                                || plan.syntax().target() != ReworkSpellNormalizer.TargetMode.DEFAULT || snapshotState(plan))
                            && select(player, hit.getLocation(), effect, ExactValue.ONE, plan.syntax().single(), face).isEmpty()) return false;
                    // 断/净 (Q1=A): no selected body with anything removable for its share resists before payment.
                    if (!late && (sever(plan) || cleanse(plan)) && select(player, hit.getLocation(), effect,
                            effect.output().ledgerBudget(), plan.syntax().single(), face).stream()
                            .noneMatch(s -> sever(plan) ? ReworkSever.plan(s.target(), s.amount()) != null
                                    : ReworkCleanse.plan(s.target(), s.amount()) != null)) return false;
                    anchor[0] = hit; accepted[0] = plan; facing[0] = face;
                }
                return anchorStillValid(player, anchor[0].getBlockPos())
                        && stateAdmissible(player, plan, anchor[0].getLocation());
            }
            public boolean target(ServerPlayer player, String effectId, UUID id) {
                var plan = accepted[0];
                // 影: the one lifetime node is keyed on the caster (the decoy does not exist before delivery).
                // 护/屏/屏笼: the one state node is keyed on the caster too (the state belongs to the owner).
                if (plan != null && ReworkTriggers.decoyTemplate(plan)) {
                    var host = ReworkTriggers.hostEffect(plan);
                    if (effectId.equals(host.word().id())) return id.equals(player.getUUID()) && authority.target(player, effectId, player);
                    return ReworkTriggers.blastTarget(player, plan, effectId, id, authority::target);
                }
                if (plan != null && selfKeyed(plan)) return id.equals(player.getUUID()) && authority.target(player, effectId, player);
                if (plan == null || !(player.serverLevel().getEntity(id) instanceof LivingEntity target)) return false;
                var effect = plan.effects().get(0);
                return effect.word().id().equals(effectId) && ReworkProjectiles.legal(player, effect, target)
                        && authority.target(player, effectId, target) && ReworkProjectiles.legal(player, effect, target);
            }
        };
        try {
            // 延/坠 plans are detached anchor carriers; the plain entry keeps refusing them before payment.
            session = releasedSyntax(input) ? ReworkServerSessions.beginDetached(caster, hand, intent, input, checks)
                    : ReworkServerSessions.begin(caster, hand, intent, input, checks);
        } catch (IllegalArgumentException refused) { return null; } // Unsupported or invalid plan: nothing was paid.
        if (session == null || accepted[0] == null) return null;
        return new Cast(caster, hand, state, session, anchor[0].getLocation(), anchor[0].getBlockPos(), accepted[0], facing[0], input, authority);
    }

    /** Horizontal unit vector of the caster's yaw (never vertical, even when looking straight down). */
    static Vec3 horizontalFacing(ServerPlayer player) {
        return Vec3.directionFromRotation(0f, player.getYRot()).normalize();
    }

    /** Plans this executor runs completely; everything else is refused before payment. */
    static boolean supported(ReworkCompiledPlan plan) {
        if (ReworkTriggers.usesTrigger(plan))
            return ReworkTriggers.decoyTemplate(plan) || ReworkTriggers.region(plan);
        if (plan.syntax().mainDelivery() != MainDelivery.PLACE || plan.effects().size() != 1
                || plan.price().packages().size() != 1) return false;
        for (var word : plan.syntax().normalizedWords())
            if (!WORDS.contains(word.label()) && !(word.key() == WordKey.RAMP
                    && (ReworkFields.rampedField(plan) || ReworkErode.ramped(plan.effects().get(0))))) return false;
        // 旋/涛/雨 (batch 3): the field executor owns its whole admission table (including 续 and 疾/滞).
        if (ReworkFields.field(plan)) return ReworkFields.supported(plan);
        // 汲/疾/滞 are admitted for fields only; any other 置 plan with them is refused before payment.
        if (has(plan, WordKey.SIPHON) || has(plan, WordKey.HASTE) || has(plan, WordKey.LINGER)) return false;
        var effect = plan.effects().get(0);
        String label = effect.word().label();
        // 延 (Q4=A): every supported 置 effect may be shifted by the compiler's fixed 20 ticks.
        int delay = has(plan, WordKey.DELAY) ? DELAY_TICKS : 0;
        // 影 (2026-11-27, Q3=A): one decoy on the anchor top face; lifetime is its only component, 续 only grows it.
        if (label.equals(WordKey.DECOY.label()))
            return effect.stage() == 0 && effect.spatial().footprint() == ReworkSpatialPlan.Footprint.POINT
                    && effect.spatial().branches() == 1 && effect.spatial().targetCapacity() == 1
                    && effect.schedule().topology() == ReworkSchedule.Topology.STATE_ONCE
                    && effect.schedule().anchor() == ReworkSchedule.Anchor.CAST_COMMIT
                    && effect.schedule().startOffsetTicks() == delay && effect.schedule().pulses().size() == 1
                    && effect.output().components().size() == 1 && effect.impactBudgetShare().signum() == 0;
        if (has(plan, WordKey.SUSTAIN)) return false;
        var footprint = effect.spatial().footprint();
        // 护/屏/笼 (Q2=A/Q3=A): 置护 needs 域; 置屏 is the plane, 置屏笼 the shell, 置缚笼 the contact slow; 笼 with any
        // other effect is refused. None of them takes 延 (Q4 did not pick C).
        boolean dome = footprint == ReworkSpatialPlan.Footprint.DOME;
        if (label.equals(WordKey.WARD.label()) || label.equals(WordKey.SCREEN.label()) || dome) {
            if (delay != 0) return false;
            boolean shapeOk = label.equals(WordKey.WARD.label()) ? footprint == ReworkSpatialPlan.Footprint.VOLUME
                    : label.equals(WordKey.SCREEN.label()) ? footprint == ReworkSpatialPlan.Footprint.SCREEN || dome
                    : label.equals(WordKey.BIND.label()) && dome;
            boolean parts = label.equals(WordKey.BIND.label()) ? ReworkControl.components(effect) : effect.output().components().size() == 1;
            var s = effect.schedule();
            return shapeOk && parts && effect.stage() == 0 && effect.spatial().branches() == 1
                    && s.topology() == ReworkSchedule.Topology.STATE_ONCE && s.anchor() == ReworkSchedule.Anchor.CAST_COMMIT
                    && s.startOffsetTicks() == 0 && s.pulses().size() == 1 && effect.output().finalDurationTicks() > 0
                    && effect.impactBudgetShare().signum() == 0;
        }
        boolean fall = has(plan, WordKey.FALL), rise = footprint == ReworkSpatialPlan.Footprint.RISE;
        boolean strikeOrHeal = label.equals(WordKey.STRIKE.label()) || label.equals(WordKey.HEAL.label());
        // 坠 (Q4=A): 击/爆/愈 only; 升: 击/愈 only.
        if (fall && !(strikeOrHeal || label.equals(WordKey.BLAST.label())) || rise && !strikeOrHeal) return false;
        // 幕/线 (Q4=A) join 域/环 as selection geometry for every snapshot effect; 爆 keeps its own sphere only.
        boolean single = effect.spatial().targetCapacity() == 1;
        boolean shape = label.equals(WordKey.BLAST.label()) ? footprint == ReworkSpatialPlan.Footprint.BLAST
                : fall ? footprint == ReworkSpatialPlan.Footprint.FALL && single
                : rise ? single
                : SNAPSHOT_EFFECTS.contains(label)
                  && (footprint == ReworkSpatialPlan.Footprint.VOLUME || footprint == ReworkSpatialPlan.Footprint.RING
                      || footprint == ReworkSpatialPlan.Footprint.CURTAIN || footprint == ReworkSpatialPlan.Footprint.LINE
                      || footprint == ReworkSpatialPlan.Footprint.POINT && single);
        var schedule = effect.schedule();
        boolean erode = label.equals(WordKey.ERODE.label());
        boolean control = label.equals(WordKey.BIND.label()) || label.equals(WordKey.PRESS.label());
        // 蚀 (Q1=A): pulse 0 buys the whole table at the ready tick, each body's own attached state deals it as B/4.
        // 坠: the compiler anchors the payload on the carrier's first contact.
        boolean echo = label.equals(WordKey.BLAST.label()) && schedule.topology() == ReworkSchedule.Topology.ECHO
                && schedule.pulses().size() == 2;
        boolean timing = schedule.anchor() == (fall ? ReworkSchedule.Anchor.FIRST_CONTACT : ReworkSchedule.Anchor.CAST_COMMIT)
                && schedule.startOffsetTicks() == delay
                && (echo || (erode ? schedule.topology() == ReworkSchedule.Topology.ERODE && schedule.pulses().size() == ReworkErode.PULSES
                          : schedule.pulses().size() == 1 && (schedule.topology() == ReworkSchedule.Topology.ONCE
                              || control && schedule.topology() == ReworkSchedule.Topology.STATE_ONCE)));
        boolean components = control ? ReworkControl.components(effect) : effect.output().components().size() == 1;
        return shape && effect.stage() == 0 && effect.spatial().branches() == 1 && timing && components
                && effect.impactBudgetShare().signum() == 0;
    }

    private static boolean has(ReworkCompiledPlan plan, WordKey key) {
        return plan.syntax().normalizedWords().stream().anyMatch(w -> w.label().equals(key.label()));
    }
    /** 延/坠 run on a detached anchor carrier. */
    static boolean released(ReworkCompiledPlan plan) {
        return has(plan, WordKey.DELAY) || has(plan, WordKey.FALL) || has(plan, WordKey.ECHO)
                || bindCage(plan) || ReworkFields.field(plan)
                || ReworkTriggers.usesTrigger(plan);
    }
    static boolean falling(ReworkCompiledPlan plan) { return has(plan, WordKey.FALL); }
    /** Session-core gate for detached 置 plans (ReworkCastSessions.detached). */
    static boolean releasedPlan(ReworkCompiledPlan plan) { return released(plan) && supported(plan); }
    /** Entry choice before compilation: raw tokens only (every word is one character). The compiled plan is still
     *  gated by {@link #supported} and the session core's {@code detached()} check, so a wrong guess is refused, never paid. */
    static boolean releasedSyntax(ReworkPlanCompiler.Request input) {
        var words = ReworkSpellNormalizer.normalize(input.syntax()).normalizedWords();
        boolean bindCage = words.stream().anyMatch(w -> w.key() == WordKey.BIND)
                && words.stream().anyMatch(w -> w.key() == WordKey.DOME);
        return bindCage || words.stream().anyMatch(w -> switch (w.key()) {
            case DELAY, FALL, VORTEX, WAVE, RAIN, TRIGGER, ECHO -> true;
            default -> false;
        });
    }
    /** Frozen carrier lifetime: the 延 offset, plus the longest 坠 drop, plus the settle tick. */
    static long releasedLifetime(ReworkCompiledPlan plan) {
        if (ReworkTriggers.usesTrigger(plan)) return ReworkTriggers.lifetime(plan);
        if (bindCage(plan)) return CAGE_TICKS;
        if (ReworkFields.field(plan)) return ReworkFields.lifetime(plan);
        var effect = plan.effects().get(0);
        var schedule = effect.schedule();
        long ticks = (schedule.topology() == ReworkSchedule.Topology.ECHO
                ? schedule.endTickOffset() : schedule.startOffsetTicks()) + 1L;
        if (falling(plan)) {
            double max = ReworkWorldAmounts.hp(effect.spatial().dimensions().get("maximumDropHeight"));
            ticks += (long) Math.ceil(max / FALL_SPEED) + 2L;
        }
        return ticks;
    }

    /** 置扩词 Q1=A snapshot states: 蚀/缚/压/净. */
    static boolean snapshotState(ReworkCompiledPlan plan) {
        if (plan.effects().size() != 1) return false;
        String label = plan.effects().get(0).word().label();
        return label.equals(WordKey.ERODE.label()) || label.equals(WordKey.BIND.label())
                || label.equals(WordKey.PRESS.label()) || label.equals(WordKey.CLEANSE.label());
    }

    static boolean cleanse(ReworkCompiledPlan plan) {
        return plan.effects().size() == 1 && plan.effects().get(0).word().label().equals(WordKey.CLEANSE.label());
    }

    static boolean sever(ReworkCompiledPlan plan) {
        return plan.effects().size() == 1 && plan.effects().get(0).word().label().equals(WordKey.SEVER.label());
    }

    static boolean decoy(ReworkCompiledPlan plan) {
        return plan.effects().size() == 1 && plan.effects().get(0).word().label().equals(WordKey.DECOY.label());
    }

    private static boolean is(ReworkCompiledPlan plan, WordKey effect, ReworkSpatialPlan.Footprint footprint) {
        return plan.effects().size() == 1 && plan.effects().get(0).word().label().equals(effect.label())
                && (footprint == null || plan.effects().get(0).spatial().footprint() == footprint);
    }
    static boolean ward(ReworkCompiledPlan plan) { return is(plan, WordKey.WARD, null); }
    static boolean screenPlane(ReworkCompiledPlan plan) { return is(plan, WordKey.SCREEN, ReworkSpatialPlan.Footprint.SCREEN); }
    static boolean screenCage(ReworkCompiledPlan plan) { return is(plan, WordKey.SCREEN, ReworkSpatialPlan.Footprint.DOME); }
    static boolean bindCage(ReworkCompiledPlan plan) { return is(plan, WordKey.BIND, ReworkSpatialPlan.Footprint.DOME); }
    /** One owner state on the anchor, node keyed on the caster: 影/护/屏/屏笼. */
    static boolean selfKeyed(ReworkCompiledPlan plan) { return decoy(plan) || ward(plan) || is(plan, WordKey.SCREEN, null); }

    /** Before payment (admission, the ready tick and a 延 fire): the owner slot would accept this state. */
    static boolean stateAdmissible(ServerPlayer player, ReworkCompiledPlan plan, Vec3 at) {
        if (ReworkTriggers.decoyTemplate(plan) && !decoyAdmissible(player, at)) return false;
        if (!ReworkTriggers.hasFieldRoom(player, plan)) return false;
        if (decoy(plan)) return decoyAdmissible(player, at);
        if (!selfKeyed(plan)) return true;
        if (!player.serverLevel().isLoaded(BlockPos.containing(at))) return false;
        var output = plan.effects().get(0).output();
        long now = ReworkServerSessions.clock(player);
        if (ward(plan)) return ReworkWardZones.canInstall(player.getUUID(), output.ledgerBudget(), output.finalDurationTicks(), now);
        return screenPlane(plan) ? ReworkPlacedScreens.canInstallPlane(player.getUUID(), output.ledgerBudget(), output.finalDurationTicks(), now)
                : ReworkPlacedScreens.canInstallCage(player.getUUID(), output.ledgerBudget(), output.finalDurationTicks(), now);
    }

    private static boolean installState(Cast cast, ReworkCompiledPlan.Effect effect, Vec3 at, ExactValue total, long now) {
        int ticks = effect.output().finalDurationTicks(); long intent = cast.session.intent();
        var spatial = effect.spatial();
        if (decoy(cast.plan)) return cast.state.reworkDecoys().install(cast.caster, at, ticks, now);
        double radius = ReworkWorldAmounts.hp(spatial.radius());
        var stream = ReworkServerSessions.visuals(cast.session);
        if (ward(cast.plan)) {
            boolean installed = ReworkWardZones.install(cast.caster, intent, total, at, radius,
                    ReworkWorldAmounts.hp(spatial.dimensions().get("height")), ticks, now);
            if (installed && stream != null) ReworkWardZones.zone(cast.caster.getUUID()).show(stream, ticks);
            return installed;
        }
        if (screenPlane(cast.plan)) {
            boolean installed = ReworkPlacedScreens.installPlane(cast.caster, intent, total, at, cast.facing, radius,
                    ReworkWorldAmounts.hp(spatial.dimensions().get("height")), ticks, now);
            if (installed) ReworkPlacedScreens.plane(cast.caster.getUUID()).show(stream, now);
            return installed;
        }
        boolean installed = ReworkPlacedScreens.installCage(cast.caster, intent, total, at, radius, ticks, now);
        if (installed) ReworkPlacedScreens.cage(cast.caster.getUUID()).show(stream, now);
        return installed;
    }

    /** 影 (Q3=A): one decoy per owner across every cast and 0.6x1.8 standing room on the anchor; before payment. */
    static boolean decoyAdmissible(ServerPlayer player, Vec3 feet) {
        MagicState state = MagicStates.state(player);
        return state != null && state.reworkDecoys().canInstall(player, ReworkServerSessions.clock(player))
                && ReworkDecoys.space(player.serverLevel(), feet);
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

    /** Node reservation for one settlement: the ready-tick grant, or a 延/坠 carrier's contact ledger. */
    private interface Nodes {
        Object reserve(UUID target, ExactValue amount);
        boolean deliver(Object node, Runnable effect);
    }

    /** Call at the ready tick. Pays, then settles every selected target from the frozen anchor (延/坠: launches). */
    public static Result execute(Cast cast) {
        Objects.requireNonNull(cast); requireThread(cast.caster);
        long now = ReworkServerSessions.clock(cast.caster);
        if (cast.attempted) return new Result(Status.REPLAY, 0, ExactValue.ZERO);
        if (now < cast.session.readyTick()) return new Result(Status.WAITING, 0, ExactValue.ZERO);
        cast.attempted = true;
        if (MagicStates.state(cast.caster) != cast.state) return new Result(Status.NOT_PUBLISHED, 0, ExactValue.ZERO);
        var engine = cast.state.reworkSessions();
        if (!anchorStillValid(cast.caster, cast.support) || !stateAdmissible(cast.caster, cast.plan, cast.anchor)) { // Broken before payment: cancel, nothing is bought.
            engine.cancel(cast.session, ReworkCastSessions.Stop.BINDING_INVALID, now);
            return new Result(Status.ANCHOR_LOST, 0, ExactValue.ZERO);
        }
        if (released(cast.plan)) return launch(cast, engine, now);
        try {
            var grant = ReworkServerSessions.purchase(cast.caster, cast.session);
            if (grant == null) return new Result(Status.NOT_PUBLISHED, 0, ExactValue.ZERO);
            var due = engine.duePulses(grant, now);
            if (due.size() != 1) throw new IllegalStateException("Place consumer expected one frozen due pulse");
            var payload = due.get(0); var effect = payload.effect();
            var stream = ReworkServerSessions.visuals(cast.session);
            if (stream != null) showPulse(cast, stream, effect, cast.anchor, null, 0);
            String id = effect.word().id(); int pulse = payload.pulse().index();
            // 蚀 (Q1=A, as 附蚀): pulse 0 carries the whole bought B; each body's state deals its share as B/4 pulses.
            ExactValue total = effect.word().label().equals(WordKey.ERODE.label()) ? grant.snapshot(id).initial() : payload.amount();
            Nodes nodes = new Nodes() {
                public Object reserve(UUID target, ExactValue amount) { return engine.reserve(grant, id, pulse, 0, target, amount, now); }
                public boolean deliver(Object node, Runnable effect) { return engine.deliver((ReworkCastSessions.Ticket) node, now, effect); }
            };
            return settle(cast, effect, cast.anchor, total, nodes, stream,
                    new ReworkErode.Origin(cast.session.intent(), cast.session.readyTick()), null, now, 0);
        } catch (RuntimeException error) {
            engine.cancel(cast.session, ReworkCastSessions.Stop.ERROR, now);
            throw error;
        }
    }

    /** Every selected body (or the one {@code struck} by a 坠 carrier) takes its share through one reserved node. */
    private static Result settle(Cast cast, ReworkCompiledPlan.Effect effect, Vec3 at, ExactValue total, Nodes nodes,
                                 ReworkCastFx.Stream stream, ReworkErode.Origin origin, LivingEntity struck, long now, int pulse) {
        if (selfKeyed(cast.plan)) {
            // 影 (Q3=A/Q4=A) / 护 (Q2=A) / 屏, 屏笼 (Q3=A): one state node keyed on the caster, standing on the frozen anchor.
            var node = nodes.reserve(cast.caster.getUUID(), total);
            boolean[] ok = {false};
            boolean committed = node != null && nodes.deliver(node, () -> ok[0] = installState(cast, effect, at, total, now));
            if (stream != null) stream.emit(ok[0] ? ReworkCastFx.Phase.APPLIED : ReworkCastFx.Phase.RESISTED,
                    at, -1, ok[0] ? 1f : 0f, (short) 0);
            return new Result(ok[0] ? Status.APPLIED : Status.EMPTY, ok[0] ? 1 : 0, committed ? total : ExactValue.ZERO);
        }
        String label = effect.word().label();
        boolean heal = label.equals(WordKey.HEAL.label());
        boolean sever = label.equals(WordKey.SEVER.label());
        boolean erode = label.equals(WordKey.ERODE.label()), cleanse = label.equals(WordKey.CLEANSE.label());
        boolean control = label.equals(WordKey.BIND.label()) || label.equals(WordKey.PRESS.label());
        boolean single = cast.plan.syntax().single();
        var shares = struck != null ? List.of(new Share(struck, total))
                : select(cast.caster, at, effect, total, single, cast.facing, pulse == 0 ? null : cast.echoTarget, cast.carrier);
        if (single && pulse == 0 && effect.schedule().topology() == ReworkSchedule.Topology.ECHO && !shares.isEmpty())
            cast.echoTarget = shares.get(0).target().getUUID();
        int landed = 0; ExactValue spent = ExactValue.ZERO;
        var permits = new ReworkControl.Permits(); // One R04 permit per body for this cast.
        // 缚/压: a body never uses more than one planned per-target allocation, so only that much is reserved.
        ExactValue controlCap = control ? effect.output().ledgerBudget().divide(effect.spatial().targetCapacity()) : null;
        for (var share : shares) {
            var target = share.target();
            // 断/净 (Q1=A): each body's share is its own removal points; only the used points are reserved and a body
            // whose states ended meanwhile resists without a node. 蚀: instance limit / weaker replacement likewise.
            ReworkSever.Plan severPlan = sever ? ReworkSever.plan(target, share.amount()) : null;
            ReworkCleanse.Plan cleansePlan = cleanse ? ReworkCleanse.plan(target, share.amount()) : null;
            if (sever && severPlan == null || cleanse && cleansePlan == null || erode && ReworkErode.preview(cast.caster.getUUID(),
                    origin, target, ReworkWorldAmounts.hp(share.amount()), now) != ReworkErode.Outcome.APPLIED) {
                if (stream != null) placementResult(stream, effect, ReworkCastFx.Phase.RESISTED, target, 0f);
                continue;
            }
            ExactValue cost = sever ? severPlan.cost() : cleanse ? cleansePlan.cost()
                    : control ? share.amount().min(controlCap) : share.amount();
            var node = nodes.reserve(target.getUUID(), cost);
            if (node == null) continue;
            boolean[] ok = {false};
            boolean committed = nodes.deliver(node, () -> {
                float amount = ReworkWorldAmounts.hp(share.amount());
                if (sever) ok[0] = ReworkSever.apply(target, severPlan) > 0;
                else if (cleanse) ok[0] = ReworkCleanse.apply(target, cleansePlan) > 0;
                else if (erode) ok[0] = ReworkErode.apply(cast.caster, origin, target, share.amount(),
                        effect, now, ExactValue.ZERO) == ReworkErode.Outcome.APPLIED;
                // 置: no carrier flight; 缚/压 do not use a direction.
                else if (control) ok[0] = ReworkControl.apply(cast.caster, effect, target, cost, null, permits, now)
                        == ReworkControl.Outcome.APPLIED;
                else if (heal) { float before = target.getHealth(); target.heal(amount); ok[0] = target.getHealth() > before; }
                else if (effect.schedule().anchor() == ReworkSchedule.Anchor.TRIGGER)
                    ok[0] = ReworkTriggers.hurt(cast.caster, effect, target, amount);
                else ok[0] = amount > 0 && target.hurt(ReworkDamageTypes.source(cast.caster.serverLevel(), cast.caster,
                        effect.context().wordInk().id()), amount);
            });
            if (!committed) continue;
            spent = spent.add(cost);
            if (ok[0]) landed++;
            if (stream != null) {
                var phase = !ok[0] ? ReworkCastFx.Phase.RESISTED : sever || cleanse || erode || control || heal
                        ? ReworkCastFx.Phase.APPLIED : ReworkCastFx.Phase.HIT;
                placementResult(stream, effect, phase, target, ok[0] ? 1f : 0f);
            }
        }
        return new Result(shares.isEmpty() ? Status.EMPTY : Status.APPLIED, landed, spent);
    }

    private static void placementResult(ReworkCastFx.Stream stream, ReworkCompiledPlan.Effect effect,
                                        ReworkCastFx.Phase phase, LivingEntity target, float amount) {
        // The anchor pulse is public once triggered. A still-hidden body must not be located by its receipt.
        if (effect.schedule().anchor() == ReworkSchedule.Anchor.TRIGGER
                && ReworkStealth.hiddenBySupportedConcealment(target)) return;
        stream.emit(phase, target.getBoundingBox().getCenter(), target.getId(), amount, (short) 0);
    }

    // ---------------- 延/坠 anchor carrier (batch 2, Q4=A) ----------------

    /** Buys package 0 at the ready tick and hands the paid ledger to the anchor carrier. */
    private static Result launch(Cast cast, ReworkCastSessions engine, long now) {
        Vec3 origin = ReworkWandExit.castPoint(cast.caster, cast.hand);
        var carrier = ReworkServerSessions.launch(cast.caster, cast.session);
        if (carrier == null) return new Result(Status.NOT_PUBLISHED, 0, ExactValue.ZERO);
        cast.carrier = carrier;
        cast.fireTick = now + cast.plan.effects().get(0).schedule().startOffsetTicks();
        // The session stream stops at launch; the carrier keeps its own stream (as 投 does).
        cast.fx = new ReworkCastFx.Stream(cast.caster, cast.hand, cast.request);
        // 延预警 (T04): the anchor shows the paid, pending cast from this tick until it fires.
        boolean region = ReworkTriggers.region(cast.plan);
        cast.fx.emitFrom(origin, ReworkCastFx.Phase.COMMIT, region ? origin : cast.anchor, -1, 0f, (short) 0);
        if (!region && cast.fireTick > now && has(cast.plan, WordKey.DELAY))
            cast.fx.emit(ReworkCastFx.Phase.ECHO, cast.anchor, ReworkCastFx.FIELD_GEOMETRY, 0, (short)(cast.fireTick - now));
        if (ReworkFields.field(cast.plan)) // 置旋/置涛/置雨: frozen anchor + facing; 置 fields never follow a body.
            cast.field = ReworkFields.open(cast.caster, cast.plan, cast.anchor, cast.support, cast.facing, null, carrier, cast.fx);
        ACTIVE.computeIfAbsent(cast.caster.getUUID(), k -> new ArrayList<>()).add(cast);
        cast.lastStep = now;
        try {
            if (region) {
                cast.occupants = occupants(cast);
                armPreview(cast, false);
                cast.fx.sound(ReworkCastFx.Sound.TRIGGER_ARM, cast.anchor);
            }
            else if (ReworkTriggers.decoyTemplate(cast.plan)) launchDecoyTrigger(cast, engine, now);
            else step(cast, engine, now); // 坠 without 延 starts its drop on the paid tick.
        }
        catch (RuntimeException error) { close(cast, engine, now, ReworkCastSessions.Stop.ERROR); throw error; }
        return new Result(Status.LAUNCHED, 0, ExactValue.ZERO);
    }

    /** Owner tick, called from {@link ReworkServerSessions#advance} before released deadlines are checked. */
    static void step(ServerPlayer player, long now) {
        var windup = WINDUP.get(player.getUUID());
        if (windup != null && (now >= windup.session.readyTick() || windup.session.state() == ReworkCastSessions.State.ENDED)) {
            WINDUP.remove(player.getUUID());
            if (windup.session.state() != ReworkCastSessions.State.ENDED) execute(windup);
        }
        List<Cast> casts = ACTIVE.get(player.getUUID());
        if (casts == null) return;
        var state = MagicStates.state(player);
        for (Cast cast : List.copyOf(casts)) {
            if (cast.done || cast.lastStep == now) continue;
            cast.lastStep = now;
            if (state != cast.state) {
                close(cast, cast.state.reworkSessions(), now, ReworkCastSessions.Stop.BINDING_INVALID);
                continue;
            }
            try { step(cast, state.reworkSessions(), now); }
            catch (RuntimeException error) { close(cast, state.reworkSessions(), now, ReworkCastSessions.Stop.ERROR); throw error; }
        }
        casts.removeIf(c -> c.done);
        if (casts.isEmpty()) ACTIVE.remove(player.getUUID());
    }

    /** Drops every anchor carrier of this owner (the engine has already closed their budgets). */
    static void forget(Player player) {
        WINDUP.remove(player.getUUID());
        List<Cast> casts = ACTIVE.remove(player.getUUID());
        if (casts != null) for (Cast cast : casts) {
            close(cast, cast.state.reworkSessions(), ReworkServerSessions.clock(cast.caster), ReworkCastSessions.Stop.BINDING_INVALID);
        }
    }

    private static List<Cast> liveTraps(ServerPlayer owner, long now) {
        var casts = ACTIVE.get(owner.getUUID());
        if (casts == null) return List.of();
        return casts.stream().filter(cast -> cast.caster == owner && !cast.done && !cast.carrier.closed()
                && now < cast.carrier.deadline() && ReworkTriggers.region(cast.plan)).toList();
    }

    static boolean hasTrap(ServerPlayer owner, long now) {
        return !liveTraps(owner, now).isEmpty();
    }

    static int severTraps(ServerPlayer owner, long now) {
        var traps = liveTraps(owner, now);
        for (Cast cast : traps) close(cast, cast.state.reworkSessions(), now, ReworkCastSessions.Stop.COMPLETE);
        return traps.size();
    }

    private static void step(Cast cast, ReworkCastSessions engine, long now) {
        if (cast.carrier.closed()) {
            close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
            return;
        }
        if (ReworkTriggers.usesTrigger(cast.plan)) {
            stepTrigger(cast, engine, now);
            return;
        }
        if (now < cast.fireTick) return;
        if (cast.field != null) { // 旋/涛/雨: the field reports when it has nothing left; the rest of B is discarded.
            if (!ReworkFields.tick(cast.field, engine, now)) close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
            return;
        }
        if (bindCage(cast.plan)) { cageTick(cast, engine, now); return; }
        var effect = cast.plan.effects().get(0);
        ServerLevel level = cast.caster.serverLevel();
        if (cast.echoPoint != null) {
            if (now < cast.echoTick) return;
            if (now == cast.echoTick && level.isLoaded(BlockPos.containing(cast.echoPoint))
                    && !ReworkProjectiles.inCollider(level, cast.echoPoint.add(0, LIFT, 0))) {
                var first = cast.outcome;
                var second = fire(cast, engine, effect, cast.echoPoint, null, now, 1, null);
                int targets = first.targets() + second.targets();
                ExactValue spent = first.spent().add(second.spent());
                cast.outcome = new Result(first.status() == Status.APPLIED || second.status() == Status.APPLIED
                        ? Status.APPLIED : Status.EMPTY, targets, spent);
            }
            close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
            return;
        }
        if (cast.drop == null) {
            // 延: the anchor (and the decoy's standing room) is re-validated when it fires; a lost anchor discards the
            // prepaid budget, nothing is refunded.
            if (!anchorStillValid(cast.caster, cast.support) || !stateAdmissible(cast.caster, cast.plan, cast.anchor)) {
                cast.fx.emit(ReworkCastFx.Phase.RESISTED, cast.anchor, -1, 0f, (short) 0);
                cast.outcome = new Result(Status.ANCHOR_LOST, 0, ExactValue.ZERO);
                close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE); return;
            }
            if (!falling(cast.plan)) {
                impact(cast, engine, effect, cast.anchor, null, now);
                return;
            }
            // 坠: start at most maximumDropHeight above the anchor, clipped below the first collider (no roof crossing).
            double max = ReworkWorldAmounts.hp(effect.spatial().dimensions().get("maximumDropHeight"));
            Vec3 base = cast.anchor.add(0, LIFT, 0);
            double height = Math.max(LIFT, LIFT + reach(level, cast.caster, base, UP, max - LIFT) - FALL_MARGIN);
            cast.drop = cast.anchor.add(0, Math.min(max, height), 0);
            cast.fx.emit(ReworkCastFx.Phase.PULSE, cast.drop, -1, 0f, (short) 0);
        }
        Vec3 from = cast.drop, to = new Vec3(from.x, Math.max(cast.anchor.y, from.y - FALL_SPEED), from.z);
        var block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cast.caster));
        Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        // First legal body the carrier touches on this tick's segment (爆 blasts there, 击/愈 settle on it).
        LivingEntity struck = null; Vec3 contact = null; double best = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(.5),
                x -> x != cast.caster && !x.isSpectator())) {
            if (!ReworkProjectiles.legal(cast.caster, effect, e)) continue;
            AABB box = e.getBoundingBox();
            Vec3 p = box.contains(from) ? from : box.clip(from, end).orElse(null);
            if (p == null) continue;
            double d = from.distanceToSqr(p);
            if (d < best || d == best && struck != null && e.getUUID().compareTo(struck.getUUID()) < 0) { best = d; struck = e; contact = p; }
        }
        boolean blast = effect.word().label().equals(WordKey.BLAST.label());
        if (struck != null) {
            cast.fx.trace(from, contact, 0);
            impact(cast, engine, effect, blast ? contact : struck.position(), blast ? null : struck, now);
            return;
        }
        if (block.getType() != HitResult.Type.MISS || end.y <= cast.anchor.y + 1e-9) {
            cast.fx.trace(from, end, 0);
            impact(cast, engine, effect, end, null, now); // Landed: 爆 blasts, 击/愈 settle in the column.
            return;
        }
        cast.fx.trace(from, end, 0);
        cast.drop = end;
    }

    private static Set<UUID> occupants(Cast cast) {
        var effect = cast.plan.effects().get(0);
        Set<UUID> inside = new HashSet<>();
        cast.triggerLine = lineSpan(cast.caster, cast.anchor, effect.spatial(), cast.facing);
        for (var body : candidates(cast.caster, cast.anchor, effect, cast.facing, false, cast.triggerLine))
            inside.add(body.target().getUUID());
        return inside;
    }

    private static void launchDecoyTrigger(Cast cast, ReworkCastSessions engine, long now) {
        var effect = ReworkTriggers.hostEffect(cast.plan);
        var ticket = engine.reserveContact(cast.carrier, effect.word().id(), 0, cast.caster.getUUID(),
                cast.carrier.snapshot(effect.word().id()).initial(), now);
        boolean[] installed = {false};
        if (ticket != null) engine.deliverContact(ticket, now, () -> installed[0] =
                cast.state.reworkDecoys().install(cast.caster, cast.anchor, effect.output().finalDurationTicks(), now));
        if (installed[0]) {
            var decoy = cast.state.reworkDecoys().live(cast.caster, now);
            if (decoy != null) {
                cast.triggerHost = ReworkTriggers.arm(cast.caster, decoy, cast.carrier, now, true);
                cast.fx.hostApplied(cast.plan, decoy);
            }
        }
        if (cast.triggerHost == null) close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
    }

    private record LineSpan(double behind, double ahead) {}

    private static LineSpan lineSpan(ServerPlayer caster, Vec3 anchor, ReworkSpatialPlan.Spatial space, Vec3 facing) {
        if (space.footprint() != ReworkSpatialPlan.Footprint.LINE) return null;
        Vec3 origin = anchor.add(0, Math.min(.5, LINE_ELEVATION), 0);
        double half = ReworkWorldAmounts.hp(space.dimensions().get("lineLength")) * .5;
        return new LineSpan(reach(caster.serverLevel(), caster, origin, facing.scale(-1), half),
                reach(caster.serverLevel(), caster, origin, facing, half));
    }

    // Facing stays frozen. A changing wall updates the visible ends without replaying the initial arming cue.
    private static void armPreview(Cast cast, boolean refresh) {
        var space = cast.plan.effects().get(0).spatial();
        Vec3 a = cast.anchor, b = cast.anchor;
        if (space.footprint() == ReworkSpatialPlan.Footprint.CURTAIN) {
            Vec3 half = new Vec3(-cast.facing.z, 0, cast.facing.x)
                    .scale(ReworkWorldAmounts.hp(space.dimensions().get("width")) * .5);
            a = a.subtract(half);
            b = b.add(half);
        } else if (cast.triggerLine != null) {
            a = a.subtract(cast.facing.scale(cast.triggerLine.behind()));
            b = b.add(cast.facing.scale(cast.triggerLine.ahead()));
        }
        cast.fx.emitFrom(a, ReworkCastFx.Phase.ARM, b, ReworkCastFx.FIELD_GEOMETRY, refresh ? 1 : 0,
                (short)(cast.carrier.deadline() - cast.lastStep));
    }

    private static void stepTrigger(Cast cast, ReworkCastSessions engine, long now) {
        if (cast.triggerHost != null) {
            Vec3 impact = cast.triggerHost.poll(now);
            if (impact != null) {
                cast.outcome = ReworkTriggers.blast(cast.caster, cast.carrier, engine, cast.fx, impact, cast.facing, now);
                close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
            } else if (!cast.triggerHost.live(now)) close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
            return;
        }
        if (now >= cast.carrier.deadline() || !anchorStillValid(cast.caster, cast.support)) {
            close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
            return;
        }
        var effect = cast.plan.effects().get(0);
        var previousLine = cast.triggerLine;
        Set<UUID> current = occupants(cast);
        if (previousLine != null && !previousLine.equals(cast.triggerLine)) armPreview(cast, true);
        var previous = cast.occupants;
        cast.occupants = current;
        if (now < cast.carrier.start() + cast.plan.modifiers().triggerArmingDelayTicks()) return;
        var entered = candidates(cast.caster, cast.anchor, effect, cast.facing, true, cast.triggerLine).stream()
                .map(Candidate::target).filter(body -> !previous.contains(body.getUUID()))
                .filter(body -> cast.authority.target(cast.caster, effect.word().id(), body)).findFirst().orElse(null);
        if (entered == null) return;
        // The first eligible entrant consumes the trigger; the payload re-selects independently.
        cast.occupants = Set.of();
        Vec3 entry = ReworkStealth.hiddenBySupportedConcealment(entered) ? cast.anchor
                : new Vec3(entered.getX(), cast.anchor.y, entered.getZ());
        cast.outcome = fire(cast, engine, effect, cast.anchor, null, now, 0, entry);
        close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
    }

    private static void impact(Cast cast, ReworkCastSessions engine, ReworkCompiledPlan.Effect effect, Vec3 point,
                               LivingEntity struck, long now) {
        cast.outcome = fire(cast, engine, effect, point, struck, now, 0, null);
        if (effect.schedule().topology() == ReworkSchedule.Topology.ECHO) {
            int delay = effect.schedule().pulses().get(1).tickOffset();
            if (delay < cast.carrier.deadline() - now && (!cast.plan.syntax().single() || cast.echoTarget != null)) {
                cast.fx.emit(ReworkCastFx.Phase.ECHO, point, -1, 0, (short)delay);
                cast.echoPoint = point;
                cast.echoTick = now + delay;
                return;
            }
        }
        close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE);
    }

    private static double riseHeight(ServerPlayer caster, Vec3 base, ReworkSpatialPlan.Spatial spatial) {
        double full = ReworkWorldAmounts.hp(spatial.dimensions().get("height"));
        return Math.min(full, LIFT + reach(caster.serverLevel(), caster, base.add(0, LIFT, 0), UP, full - LIFT));
    }

    private static void showPulse(Cast cast, ReworkCastFx.Stream stream, ReworkCompiledPlan.Effect effect,
                                  Vec3 at, Vec3 entry, int pulse) {
        if (effect.spatial().footprint() == ReworkSpatialPlan.Footprint.RISE)
            entry = at.add(0, riseHeight(cast.caster, at, effect.spatial()), 0);
        stream.emitFrom(entry, ReworkCastFx.Phase.PULSE, at,
                entry == null ? -1 : ReworkCastFx.FIELD_GEOMETRY, 1f, (short) pulse);
    }

    /** Settles the carrier's paid budget at {@code at} through its contact ledger. */
    private static Result fire(Cast cast, ReworkCastSessions engine, ReworkCompiledPlan.Effect effect, Vec3 at,
                               LivingEntity struck, long now, int pulse, Vec3 entry) {
        var carrier = cast.carrier; String id = effect.word().id();
        showPulse(cast, cast.fx, effect, at, entry, pulse);
        ExactValue total = carrier.snapshot(id).initial();
        if (effect.schedule().topology() == ReworkSchedule.Topology.ECHO)
            total = total.multiply(effect.schedule().pulses().get(pulse).withinPackageFactor());
        Nodes nodes = new Nodes() {
            public Object reserve(UUID target, ExactValue amount) { return engine.reserveContact(carrier, id, pulse, 0, target, amount, now); }
            public boolean deliver(Object node, Runnable run) { return engine.deliverContact((ReworkCastSessions.ContactTicket) node, now, run); }
        };
        return settle(cast, effect, at, total, nodes, cast.fx, new ReworkErode.Origin(carrier.intent(), carrier.start()), struck, now, pulse);
    }

    /** 置缚笼 (Q3=A): every legal body whose box straddles the shell gets one slow share, nearest first, up to C. */
    private static void cageTick(Cast cast, ReworkCastSessions engine, long now) {
        if (!anchorStillValid(cast.caster, cast.support)) { close(cast, engine, now, ReworkCastSessions.Stop.COMPLETE); return; }
        var effect = cast.plan.effects().get(0); String id = effect.word().id();
        int capacity = effect.spatial().targetCapacity();
        if (cast.caged.size() >= capacity) return;
        double r = ReworkWorldAmounts.hp(effect.spatial().radius());
        Vec3 c = cast.anchor;
        // Draw the contact surface for as long as it still has shares. It never intercepts projectiles.
        if (cast.cageFx == null && now < cast.carrier.deadline())
            cast.cageFx = cast.fx.screen(c, new Vec3(0,1,0), (int)(cast.carrier.deadline() - now));
        else if (cast.cageFx != null) cast.cageFx.syncScreen(c);
        ExactValue share = effect.output().ledgerBudget().divide(capacity);
        record Touch(LivingEntity body, double distance) {}
        List<Touch> touching = new ArrayList<>();
        for (LivingEntity e : cast.caster.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r + 1),
                x -> x != cast.caster && !x.isSpectator())) {
            if (cast.caged.contains(e.getUUID()) || !ReworkProjectiles.legal(cast.caster, effect, e)) continue;
            AABB box = e.getBoundingBox();
            double nx = clamp(c.x, box.minX, box.maxX) - c.x, ny = clamp(c.y, box.minY, box.maxY) - c.y, nz = clamp(c.z, box.minZ, box.maxZ) - c.z;
            double fx = Math.max(Math.abs(box.minX - c.x), Math.abs(box.maxX - c.x));
            double fy = Math.max(Math.abs(box.minY - c.y), Math.abs(box.maxY - c.y));
            double fz = Math.max(Math.abs(box.minZ - c.z), Math.abs(box.maxZ - c.z));
            double near = Math.sqrt(nx * nx + ny * ny + nz * nz), far = Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (near <= r && far >= r) touching.add(new Touch(e, near)); // The box crosses the shell surface.
        }
        touching.sort(Comparator.comparingDouble(Touch::distance).thenComparing(t -> t.body().getUUID()));
        for (var t : touching) {
            if (cast.caged.size() >= capacity) break;
            var target = t.body();
            var ticket = engine.reserveContact(cast.carrier, id, 0, target.getUUID(), share, now);
            if (ticket == null) continue;
            cast.caged.add(target.getUUID());
            boolean[] ok = {false};
            boolean committed = engine.deliverContact(ticket, now, () -> ok[0] = ReworkControl.apply(cast.caster, effect, target, share,
                    null, cast.permits, now) == ReworkControl.Outcome.APPLIED);
            if (!committed) continue;
            cast.cageSpent = cast.cageSpent.add(share);
            if (ok[0]) cast.cageLanded++;
            cast.fx.emit(ok[0] ? ReworkCastFx.Phase.APPLIED : ReworkCastFx.Phase.RESISTED, target.getBoundingBox().getCenter(),
                    target.getId(), ok[0] ? 1f : 0f, (short) 0);
        }
        if (cast.caged.size() >= capacity && cast.cageFx != null) cast.cageFx.closeScreen();
    }

    private static Result carrierResult(Cast cast) {
        if (cast.field != null) return cast.field.result();
        if (!bindCage(cast.plan)) return new Result(Status.EMPTY, 0, ExactValue.ZERO);
        return new Result(cast.caged.isEmpty() ? Status.EMPTY : Status.APPLIED, cast.cageLanded, cast.cageSpent);
    }

    private static void close(Cast cast, ReworkCastSessions engine, long now, ReworkCastSessions.Stop reason) {
        cast.done = true;
        if (cast.triggerHost != null) cast.triggerHost.discard(cast.state, now);
        if (cast.outcome == null) cast.outcome = carrierResult(cast);
        if (cast.carrier != null && !cast.carrier.closed()) engine.finish(cast.carrier, now);
        endFx(cast, reason);
    }

    private static void endFx(Cast cast, ReworkCastSessions.Stop reason) {
        if (cast.cageFx != null) cast.cageFx.closeScreen();
        if (cast.fx == null) return;
        if (reason != ReworkCastSessions.Stop.COMPLETE) cast.fx.origin(ReworkCastFx.Phase.FAIL, (short) reason.ordinal());
        cast.fx.origin(ReworkCastFx.Phase.STOP, (short) reason.ordinal());
    }

    // ---------------- selection ----------------

    record Share(LivingEntity target, ExactValue amount) {}
    private record Candidate(LivingEntity target, double distance, ExactValue weight) {}

    /** Footprint test, origin-LOS, legality, nearest-first capacity cut, then the split of the pulse amount. */
    static List<Share> select(ServerPlayer caster, Vec3 anchor, ReworkCompiledPlan.Effect effect, ExactValue total) {
        return select(caster, anchor, effect, total, false);
    }
    /** {@code single} (你, v3_3): keep only the nearest legal body; the pulse amount and footprint are unchanged. */
    static List<Share> select(ServerPlayer caster, Vec3 anchor, ReworkCompiledPlan.Effect effect, ExactValue total, boolean single) {
        return select(caster, anchor, effect, total, single, horizontalFacing(caster));
    }
    /** {@code facing}: the caster's horizontal facing frozen at admission; orients 幕 (across it) and 线 (along it). */
    static List<Share> select(ServerPlayer caster, Vec3 anchor, ReworkCompiledPlan.Effect effect, ExactValue total, boolean single,
                              Vec3 facing) {
        return select(caster, anchor, effect, total, single, facing, null, null);
    }

    static List<Share> select(ServerPlayer caster, Vec3 anchor, ReworkCompiledPlan.Effect effect,
                              ExactValue total, boolean single, Vec3 facing, UUID target, ReworkCastSessions.Released carrier) {
        var found = candidates(caster, anchor, effect, facing, true, null);
        if (target != null) found.removeIf(candidate -> !target.equals(candidate.target().getUUID()));
        int capacity = single ? 1 : effect.spatial().targetCapacity();
        if (carrier != null) found = carrier.eligibleTargets(found, capacity, c -> c.target().getUUID());
        else if (found.size() > capacity) found = found.subList(0, capacity);
        if (found.isEmpty()) return List.of();
        ExactValue sum = ExactValue.ZERO;
        for (var c : found) sum = sum.add(c.weight());
        ExactValue denominator = effect.spatial().footprint() == ReworkSpatialPlan.Footprint.BLAST ? sum.max(ExactValue.ONE) : sum;
        List<Share> shares = new ArrayList<>();
        for (var c : found) {
            ExactValue amount = total.multiply(c.weight()).divide(denominator);
            if (amount.signum() > 0) shares.add(new Share(c.target(), amount));
        }
        return List.copyOf(shares);
    }

    private static List<Candidate> candidates(ServerPlayer caster, Vec3 anchor, ReworkCompiledPlan.Effect effect,
                                              Vec3 facing, boolean payload, LineSpan triggerLine) {
        ServerLevel level = caster.serverLevel();
        var spatial = effect.spatial();
        var footprint = spatial.footprint();
        // 坠 without 爆 settles in the same column as a point 置 where it lands.
        boolean point = footprint == ReworkSpatialPlan.Footprint.POINT || footprint == ReworkSpatialPlan.Footprint.FALL;
        boolean rise = footprint == ReworkSpatialPlan.Footprint.RISE;
        boolean curtain = footprint == ReworkSpatialPlan.Footprint.CURTAIN, line = footprint == ReworkSpatialPlan.Footprint.LINE;
        double radius = point || rise ? POINT_RADIUS : ReworkWorldAmounts.hp(spatial.radius());
        if (!(radius > 0)) return List.of();
        Vec3 base = anchor;
        double height;
        if (footprint == ReworkSpatialPlan.Footprint.BLAST) height = 0;
        else if (point) height = POINT_HEIGHT;
        else if (line) height = 2 * LINE_ELEVATION;
        else if (rise) height = riseHeight(caster, base, spatial);
        else height = ReworkWorldAmounts.hp(spatial.dimensions().get("height"));
        double inner = footprint == ReworkSpatialPlan.Footprint.RING ? ReworkWorldAmounts.hp(spatial.dimensions().get("innerRadius")) : 0;
        Vec3 origin = footprint == ReworkSpatialPlan.Footprint.BLAST ? base.add(0, LIFT, 0) : base.add(0, Math.min(.5, height / 2), 0);
        // 幕/线 frame: f along the caster's horizontal facing, l across it.
        Vec3 f = facing == null || facing.horizontalDistanceSqr() < 1e-12 ? new Vec3(0, 0, 1) : new Vec3(facing.x, 0, facing.z).normalize();
        Vec3 l = new Vec3(-f.z, 0, f.x);
        double halfWidth = curtain ? ReworkWorldAmounts.hp(spatial.dimensions().get("width")) / 2 : 0;
        double halfThickness = curtain ? ReworkWorldAmounts.hp(spatial.dimensions().get("thickness")) / 2 : 0;
        // 线 (Q4=A): centred on the anchor along f; each half is cut at the first collider (墙体截断).
        double ahead = 0, behind = 0;
        if (line) {
            var span = triggerLine != null ? triggerLine : lineSpan(caster, anchor, spatial, f);
            ahead = span.ahead();
            behind = span.behind();
        }
        double extent = line ? Math.max(ahead, behind) + radius : curtain ? Math.max(halfWidth, halfThickness) : radius;
        List<Candidate> found = new ArrayList<>();
        AABB search = new AABB(base, base).inflate(extent + 1).expandTowards(0, height, 0);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, search, e -> e != caster && !e.isSpectator())) {
            AABB box = target.getBoundingBox();
            double distance; ExactValue weight;
            if (curtain || line) {
                double cx = (box.minX + box.maxX) / 2 - base.x, cz = (box.minZ + box.maxZ) / 2 - base.z;
                double hx = (box.maxX - box.minX) / 2, hz = (box.maxZ - box.minZ) / 2;
                if (curtain) {
                    if (box.maxY < base.y || box.minY > base.y + height) continue;
                    // Exact 2D separating-axis test between the thin band and the body's footprint.
                    double along = cx * f.x + cz * f.z, across = cx * l.x + cz * l.z;
                    if (Math.abs(along) > halfThickness + hx * Math.abs(f.x) + hz * Math.abs(f.z)) continue;
                    if (Math.abs(across) > halfWidth + hx * Math.abs(l.x) + hz * Math.abs(l.z)) continue;
                    if (Math.abs(cx) > hx + halfWidth * Math.abs(l.x) + halfThickness * Math.abs(f.x)) continue;
                    if (Math.abs(cz) > hz + halfWidth * Math.abs(l.z) + halfThickness * Math.abs(f.z)) continue;
                    distance = Math.abs(across);
                } else {
                    double axisY = base.y + LINE_ELEVATION;
                    if (box.maxY < axisY - radius || box.minY > axisY + radius) continue;
                    double t = clamp(cx * f.x + cz * f.z, -behind, ahead);
                    double px = base.x + f.x * t, pz = base.z + f.z * t;
                    double dx = clamp(px, box.minX, box.maxX) - px, dz = clamp(pz, box.minZ, box.maxZ) - pz;
                    if (Math.sqrt(dx * dx + dz * dz) > radius) continue;
                    distance = Math.abs(t);
                }
                weight = ExactValue.ONE; // Equal split, like 域/环.
            } else if (footprint == ReworkSpatialPlan.Footprint.BLAST) {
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
            if (!payload) {
                found.add(new Candidate(target, distance, weight));
                continue;
            }
            Vec3 sample = box.getCenter();
            if (origin.distanceToSqr(sample) > 1e-8 && !WandProjectileLaunch.clipLoadedBlocks(level,
                    new ClipContext(origin, sample, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).equals(sample)) continue;
            if (!ReworkProjectiles.legal(caster, effect, target)) continue; // Never counted in the split.
            // 断 (Q1=A): a body with nothing removable takes no share, so the points are not split onto it.
            if (effect.word().label().equals(WordKey.SEVER.label()) && ReworkSever.present(target).isEmpty()) continue;
            // 净 (Q1=A): likewise a body with no status from the table takes no share.
            if (effect.word().label().equals(WordKey.CLEANSE.label()) && ReworkCleanse.PRIORITY.stream().noneMatch(target::hasEffect)) continue;
            found.add(new Candidate(target, distance, weight));
        }
        found.sort(Comparator.comparingDouble(Candidate::distance).thenComparing(c -> c.target().getUUID()));
        return found;
    }

    /** Free length from {@code from} along unit {@code dir}, at most {@code max}, stopping at the first collider. */
    static double reach(ServerLevel level, ServerPlayer caster, Vec3 from, Vec3 dir, double max) {
        if (!(max > 0)) return 0;
        Vec3 to = from.add(dir.scale(max));
        Vec3 hit = WandProjectileLaunch.clipLoadedBlocks(level,
                new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return hit.equals(to) ? max : Math.min(max, hit.distanceTo(from));
    }

    private static double clamp(double v, double min, double max) { return v < min ? min : v > max ? max : v; }
    private static void requireThread(ServerPlayer caster) {
        if (caster.getServer() == null || !caster.getServer().isSameThread()) throw new IllegalStateException("Server thread only");
    }
}
