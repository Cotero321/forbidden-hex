package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkPlacements.Result;
import com.example.akaishi.forbidden.magic.rework.ReworkPlacements.Status;
import com.example.akaishi.forbidden.magic.rework.ReworkSchedule.Anchor;
import com.example.akaishi.forbidden.magic.rework.ReworkSchedule.Topology;
import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint;
import com.example.akaishi.forbidden.magic.rework.ReworkSpellNormalizer.Template;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Prepaid region and host triggers. All bindings, hit receipts and settlement are server-thread state. */
public final class ReworkTriggers {
    static final int MAX_MARK_TICKS = 400;
    private static final int MAX_FIELDS = 2;
    private static final Set<WordKey> REGION_WORDS = Set.of(WordKey.PLACE, WordKey.STRIKE, WordKey.HEAL, WordKey.BLAST,
            WordKey.TRIGGER, WordKey.VOLUME, WordKey.RING, WordKey.CURTAIN, WordKey.LINE,
            WordKey.EXPAND, WordKey.FOCUS, WordKey.REACH);
    private static final Set<Footprint> REGIONS = Set.of(Footprint.VOLUME, Footprint.RING, Footprint.CURTAIN,
            Footprint.LINE, Footprint.BLAST);
    private static final Map<LivingEntity, List<Host>> HOSTS = new HashMap<>();

    private ReworkTriggers() {}

    @FunctionalInterface
    interface TargetAuthority {
        boolean target(ServerPlayer caster, String effect, LivingEntity body);
    }

    static boolean usesTrigger(ReworkCompiledPlan plan) { return plan.modifiers().triggerWindowTicks() > 0; }

    static boolean region(ReworkCompiledPlan plan) {
        if (!usesTrigger(plan) || plan.syntax().template() != Template.NONE
                || plan.syntax().mainDelivery() != MainDelivery.PLACE || plan.effects().size() != 1
                || plan.price().packages().size() != 1
                || !plan.syntax().normalizedWords().stream().allMatch(w -> REGION_WORDS.contains(w.key()))) return false;
        var effect = plan.effects().get(0);
        return REGIONS.contains(effect.spatial().footprint()) && payload(effect, 0);
    }

    static boolean decoyTemplate(ReworkCompiledPlan plan) { return template(plan, Template.DECOY_HIT_BLAST, WordKey.DECOY); }
    static boolean markTemplate(ReworkCompiledPlan plan) { return template(plan, Template.MARK_HIT_BLAST, WordKey.MARK); }

    private static boolean template(ReworkCompiledPlan plan, Template template, WordKey hostKey) {
        if (!usesTrigger(plan) || plan.syntax().template() != template || plan.effects().size() != 2
                || plan.price().packages().size() != 1 || !plan.syntax().normalizedWords().stream().allMatch(w ->
                w.key() == hostKey || w.key() == WordKey.BLAST || w.key() == WordKey.TRIGGER
                        || w.key() == WordKey.REACH || w.key() == WordKey.SUSTAIN
                        || w.key() == (hostKey == WordKey.DECOY ? WordKey.PLACE : WordKey.ATTACH))) return false;
        var host = hostEffect(plan);
        var blast = blastEffect(plan);
        return host.stage() == 0 && host.schedule().anchor() == Anchor.CAST_COMMIT
                && host.schedule().topology() == Topology.STATE_ONCE && host.schedule().startOffsetTicks() == 0
                && host.spatial().footprint() == Footprint.POINT && host.spatial().targetCapacity() == 1
                && host.spatial().branches() == 1 && host.output().finalDurationTicks() > 0
                && host.output().components().size() == 1 && blast.spatial().footprint() == Footprint.BLAST
                && payload(blast, 1);
    }

    private static boolean payload(ReworkCompiledPlan.Effect effect, int stage) {
        return effect.stage() == stage && effect.schedule().anchor() == Anchor.TRIGGER
                && effect.schedule().topology() == Topology.ONCE && effect.schedule().startOffsetTicks() == 0
                && effect.spatial().branches() == 1 && effect.output().components().size() == 1
                && effect.impactBudgetShare().signum() == 0;
    }

    static ReworkCompiledPlan.Effect hostEffect(ReworkCompiledPlan plan) {
        return plan.effects().stream().filter(e -> e.stage() == 0).findFirst().orElseThrow();
    }

    private static ReworkCompiledPlan.Effect blastEffect(ReworkCompiledPlan plan) {
        return plan.effects().stream().filter(e -> e.word().key() == WordKey.BLAST).findFirst().orElseThrow();
    }

    static long lifetime(ReworkCompiledPlan plan) {
        // A hit on the last live host tick may settle on the following tick. It cannot accept another hit.
        return plan.syntax().template() == Template.NONE ? plan.modifiers().triggerWindowTicks()
                : hostEffect(plan).output().finalDurationTicks() + 1L;
    }

    static boolean hasFieldRoom(ServerPlayer caster, ReworkCompiledPlan plan) {
        var state = MagicStates.state(caster);
        if (state == null) return false;
        boolean carrier = fieldCarrier(plan);
        boolean placedWard = ReworkPlacements.ward(plan);
        boolean placedPlane = ReworkPlacements.screenPlane(plan);
        boolean placedCage = ReworkPlacements.screenCage(plan);
        if (!carrier && !placedWard && !placedPlane && !placedCage) return true;
        UUID owner = caster.getUUID();
        long now = ReworkServerSessions.clock(caster);
        int count = (int) state.reworkSessions().released().stream()
                .filter(c -> !c.closed() && now < c.deadline() && fieldCarrier(c.plan())).count();
        var ward = ReworkWardZones.zone(owner);
        var screen = ReworkPlacedScreens.plane(owner);
        var cage = ReworkPlacedScreens.cage(owner);
        boolean wardLive = ward != null && ward.live(now), screenLive = screen != null && screen.live(now);
        boolean cageLive = cage != null && cage.live(now);
        if (wardLive || placedWard) count++;
        if (screenLive || placedPlane) count++;
        if (cageLive || placedCage) count++;
        if (carrier) count++;
        return count <= MAX_FIELDS;
    }

    private static boolean fieldCarrier(ReworkCompiledPlan plan) {
        return region(plan) || ReworkFields.field(plan) || ReworkPlacements.bindCage(plan);
    }

    static boolean blastTarget(ServerPlayer owner, ReworkCompiledPlan plan, String effectId, UUID id, TargetAuthority authority) {
        var effect = blastEffect(plan);
        return effect.word().id().equals(effectId) && owner.serverLevel().getEntity(id) instanceof LivingEntity body
                && ReworkProjectiles.legal(owner, effect, body) && authority.target(owner, effectId, body)
                && ReworkProjectiles.legal(owner, effect, body);
    }

    static boolean hurt(ServerPlayer caster, ReworkCompiledPlan.Effect effect, LivingEntity target, float amount) {
        if (!(amount > 0)) return false;
        var source = ReworkDamageTypes.source(caster.serverLevel(), caster, effect.context().wordInk().id());
        return target.hurt(new TriggerDamage(source, caster), amount);
    }

    private static final class TriggerDamage extends DamageSource {
        TriggerDamage(DamageSource source, ServerPlayer caster) {
            // Still credits the caster and the purchased ink. No direct attacker, so 强 cannot amplify it.
            super(source.typeHolder(), null, caster);
        }
    }

    static Result blast(ServerPlayer caster, ReworkCastSessions.Released carrier, ReworkCastSessions engine,
                        ReworkCastFx.Stream stream, Vec3 at, Vec3 facing, long now) {
        if (!caster.serverLevel().hasChunkAt(BlockPos.containing(at))) return new Result(Status.EMPTY, 0, ExactValue.ZERO);
        var effect = blastEffect(carrier.plan());
        String id = effect.word().id();
        var shares = ReworkPlacements.select(caster, at, effect, carrier.snapshot(id).initial(), false, facing, null, carrier);
        if (stream != null) stream.emit(ReworkCastFx.Phase.PULSE, at, -1, 1f, (short) 0);
        int applied = 0;
        ExactValue spent = ExactValue.ZERO;
        for (var share : shares) {
            var target = share.target();
            var ticket = engine.reserveContact(carrier, id, 0, target.getUUID(), share.amount(), now);
            if (ticket == null) continue;
            boolean[] hit = {false};
            if (!engine.deliverContact(ticket, now, () -> hit[0] = hurt(caster, effect, target, ReworkWorldAmounts.hp(share.amount()))))
                continue;
            spent = spent.add(share.amount());
            if (hit[0]) applied++;
        }
        return new Result(spent.signum() > 0 ? Status.APPLIED : Status.EMPTY, applied, spent);
    }

    static final class Host {
        private final ServerPlayer owner;
        private final LivingEntity body;
        private final ReworkCastSessions.Released carrier;
        private final boolean decoy;
        private final long armedTick, expires;
        private Vec3 impact;
        private long impactTick;
        private LivingEntity decoyAttacker;

        private Host(ServerPlayer owner, LivingEntity body, ReworkCastSessions.Released carrier, long now, boolean decoy) {
            this.owner = owner;
            this.body = body;
            this.carrier = carrier;
            this.decoy = decoy;
            armedTick = now + carrier.plan().modifiers().triggerArmingDelayTicks();
            expires = now + hostEffect(carrier.plan()).output().finalDurationTicks();
        }

        boolean live(long now) {
            if (!owner.isAlive() || owner.isRemoved() || owner.level() != body.level()
                    || carrier.closed() || now >= carrier.deadline()) return false;
            if (impact != null) return !decoy || legalDecoyAttacker(decoyAttacker);
            if (now >= expires || body.isRemoved() || !body.isAlive()
                    || !owner.serverLevel().hasChunkAt(body.blockPosition())) return false;
            var state = MagicStates.state(owner);
            return state != null && (decoy ? state.reworkDecoys().live(owner, now) == body
                    : state.reworkMarks().hasIntent(owner, body.getUUID(), carrier.intent(), now));
        }

        Vec3 poll(long now) {
            return impact != null && now > impactTick && live(now) ? impact : null;
        }

        void discard(MagicState state, long now) {
            disarm(this);
            if (impact == null) consume(state, now);
        }

        private boolean consume(MagicState state, long now) {
            return decoy ? state.reworkDecoys().consume(owner, (ReworkDecoyEntity) body, now)
                    : state.reworkMarks().consumeIntent(owner, body.getUUID(), carrier.intent(), now);
        }

        private boolean legalDecoyAttacker(LivingEntity attacker) {
            if (attacker == null || attacker == owner || attacker.level() != owner.level()
                    || ReworkDirectCasts.allied(owner, attacker)) return false;
            var attackerOwner = ReworkDirectCasts.owner(owner, attacker);
            if (ReworkDirectCasts.owned(attacker) && attackerOwner == null) return false;
            return !(attackerOwner instanceof ServerPlayer player)
                    || owner.getServer().isPvpAllowed() && player.canHarmPlayer(owner);
        }

        private void accept(LivingEntity attacker, long now) {
            if (impact != null || now < armedTick || !live(now) || decoy && !legalDecoyAttacker(attacker)) return;
            var state = MagicStates.state(owner);
            if (state == null) return;
            var at = body.position();
            if (!consume(state, now)) return;
            if (decoy) decoyAttacker = attacker;
            impact = at;
            impactTick = now;
            disarm(this);
            if (!decoy) ReworkCastFx.sound(owner, owner.serverLevel(), at, ReworkCastFx.Sound.MARK_TRIGGER);
        }
    }

    static Host arm(ServerPlayer owner, LivingEntity body, ReworkCastSessions.Released carrier, long now, boolean decoy) {
        var host = new Host(owner, body, carrier, now, decoy);
        HOSTS.computeIfAbsent(body, ignored -> new ArrayList<>()).add(host);
        ReworkCastFx.sound(owner, owner.serverLevel(), body.getBoundingBox().getCenter(), ReworkCastFx.Sound.TRIGGER_ARM);
        return host;
    }

    private static void disarm(Host host) {
        var list = HOSTS.get(host.body);
        if (list == null) return;
        list.remove(host);
        if (list.isEmpty()) HOSTS.remove(host.body);
    }

    /** Receives final positive damage after shields. The hit consumes its host immediately and queues settlement. */
    public static boolean effectiveHit(LivingEntity victim, DamageSource source, float amount) {
        if (!(amount > 0) || !Float.isFinite(amount) || !(victim.level() instanceof ServerLevel level)
                || !level.getServer().isSameThread() || source instanceof TriggerDamage || source.is(DamageTypes.THORNS)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || !(source.getEntity() instanceof LivingEntity attacker) || attacker == victim
                || attacker.level() != level || !attacker.isAlive() || attacker.isSpectator()) return false;
        var hosts = HOSTS.get(victim);
        if (hosts == null) return false;
        long now = level.getServer().overworld().getGameTime();
        boolean triggered = false;
        for (var host : List.copyOf(hosts)) {
            boolean pending = host.impact != null;
            host.accept(attacker, now);
            triggered |= !pending && host.impact != null;
        }
        return triggered;
    }
}
