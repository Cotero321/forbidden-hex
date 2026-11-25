package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.math.BigInteger;
import java.util.*;

/** One player's transient server-thread coordinator. No client input or world effect is executed.
 * Package commit is an opaque paid-budget handoff to a separately authorized world consumer.
 * Direct instant/channel clocks and one personal ward creation are admitted.
 */
public final class ReworkCastSessions {
    public enum State { WINDUP, READY, ACTIVE, ROLLBACK_PENDING, QUARANTINED, ENDED }
    public enum Stop { COMPLETE, RELEASED, BINDING_INVALID, NO_RESOURCES, COOLDOWN_CHANGED, MISSED_TICK, ERROR }
    public enum Refund { DONE, PENDING, UNCERTAIN }
    public interface Payment { Refund refundUnsubmitted(); }
    public interface Host {
        boolean valid();
        Payment pay(int packageIndex, BigInteger priceU);
        boolean permitsTarget(String effectId, UUID target);
        default void ended(Stop reason) {}
    }
    public static final class Session {
        private final ReworkCastSessions owner;
        private final long intent, readyTick, naturalEnd;
        private final ReworkCompiledPlan plan;
        private final Host host;
        private final boolean channel, charged;
        private final List<Grant> grants = new ArrayList<>();
        private final Set<UUID> targets = new HashSet<>();
        private final Map<NodeKey, Ticket> nodes = new LinkedHashMap<>();
        private final Map<String, ExactValue> pulseAllocated = new HashMap<>();
        private State state = State.WINDUP;
        private Stop stop;
        private Stop cancelRequested;
        private long cancelTick, lastAdvance = -1;
        private boolean everPaid, endRecorded;
        private Payment rollback;
        private Session(ReworkCastSessions owner, long intent, long readyTick, long naturalEnd,
                        ReworkCompiledPlan plan, Host host, boolean channel, boolean charged) {
            this.owner=owner; this.intent=intent; this.readyTick=readyTick; this.naturalEnd=naturalEnd;
            this.plan=plan; this.host=host; this.channel=channel; this.charged=charged;
        }
        public State state() { return state; }
        public Stop stopReason() { return stop; }
        public long intent() { return intent; }
        public long readyTick() { return readyTick; }
        Host host() { return host; }
        public int purchasedPackages() { return grants.size(); }
        public int uniqueTargets() { return targets.size(); }
    }
    public static final class Grant {
        private final Session session;
        private final int index;
        private final long start, end;
        private final ReworkBudgetLedger ledger;
        private Grant(Session session, int index, long start, long end, ReworkBudgetLedger ledger) {
            this.session=session; this.index=index; this.start=start; this.end=end; this.ledger=ledger;
        }
        public int packageIndex() { return index; }
        public ReworkBudgetLedger.Snapshot snapshot(String effectId) { return ledger.snapshot(effectId); }
        public boolean closed() { return ledger.closed(); }
    }
    /** Derived only from a real published grant's frozen plan and original clock. */
    public record DuePulse(ReworkCompiledPlan.Effect effect, ReworkSchedule.Pulse pulse, ExactValue amount) {}
    private record NodeKey(String effect, int pulse, int branch, UUID target) {}
    public static final class Ticket {
        private final Grant grant;
        private final NodeKey key;
        private final long due;
        private final ReworkBudgetLedger.Ticket allocation;
        private Ticket(Grant grant, NodeKey key, long due, ReworkBudgetLedger.Ticket allocation) {
            this.grant=grant; this.key=key; this.due=due; this.allocation=allocation;
        }
        public ExactValue amount() { return allocation.amount(); }
        public ReworkBudgetLedger.State state() { return allocation.state(); }
    }
    private ReworkCooldownLedger cooldowns;
    private Session current;
    private boolean operating, hasIntent;
    private long lastIntent, observedTick;
    private boolean hasClock;
    public ReworkCastSessions(ReworkCooldownLedger cooldowns) { this.cooldowns=Objects.requireNonNull(cooldowns); }
    public boolean busy() { return current!=null && current.state!=State.ENDED; }
    public Session current() { return current; }
    Host lifecycleHost() { return current==null?null:current.host; }
    /** Clone may transfer settlement ownership only after execution has been cancelled. */
    public void rebindForCancelledClone(ReworkCooldownLedger replacement) {
        Objects.requireNonNull(replacement);
        if (current==null || current.cancelRequested==null && current.state!=State.QUARANTINED)
            throw bad("Clone transfer requires cancellation or terminal quarantine");
        cooldowns.restore(cooldowns.snapshot()); // Invalidate an in-flight reservation without erasing CD.
        cooldowns=replacement;
    }

    /** Intent is a strictly increasing connection-local nonce, never a deserialized session ID. */
    public Session begin(long intent, ReworkCompiledPlan plan, Host host, long now) {
        observe(now); tick(intent); Objects.requireNonNull(host); validatePlan(plan);
        if (operating || busy() || hasIntent && intent<=lastIntent) return null;
        long ready=add(now,plan.windupTicks());
        boolean channel=plan.effects().get(0).schedule().topology()==ReworkSchedule.Topology.CHANNEL;
        long end=add(ready,channel?plan.price().packages().size()*20L:1);
        if (plan.effects().get(0).schedule().topology()==ReworkSchedule.Topology.STATE_ONCE)
            add(ready,plan.effects().get(0).output().finalDurationTicks());
        add(end,Math.max(plan.cooldownTicks(),6)); // Every possible end deadline is representable before payment.
        operating=true;
        try {
            if (!host.valid() || !cooldowns.readiness(now,plan.cooldownKeys()).ready()) return null;
            current=new Session(this,intent,ready,end,plan,host,channel,
                    plan.syntax().normalizedWords().stream().anyMatch(w->w.label().equals(WordKey.CHARGE.label())));
            hasIntent=true; lastIntent=intent;
            return current;
        } finally { operating=false; }
    }

    /** Explicit world-consumer handoff. Must be called at the original package tick, never catch up.
     * Payment callbacks run with this coordinator occupied; final CD + grant publication has no callbacks.
     */
    public Grant purchase(Session session, long now) {
        observe(now); own(session);
        if (operating || session!=current || session.state==State.ENDED
                || session.state==State.ROLLBACK_PENDING || session.state==State.QUARANTINED) return null;
        int index=session.grants.size();
        if (index>=session.plan.price().packages().size()) return null;
        long due=add(session.readyTick,index*20L);
        if (now<due) return null;
        if (now>due) { cancel(session,Stop.MISSED_TICK,now); return null; }
        operating=true;
        ReworkCooldownLedger transactionCooldowns=cooldowns;
        ReworkCooldownLedger.Reservation reservation=null;
        try {
            if (!valid(session) || session.cancelRequested!=null) { end(session,reason(session,Stop.BINDING_INVALID),now); return null; }
            var budgets=new ReworkBudgetLedger(session.plan.budgetsForPackage(index));
            if (index==0) {
                reservation=transactionCooldowns.reserveStart(now,session.plan.cooldownKeys(),session.plan.cooldownTicks(),session.plan.gcdMode(),session.channel);
                if (reservation==null) { end(session,Stop.COOLDOWN_CHANGED,now); return null; }
            }
            Payment payment;
            try { payment=session.host.pay(index,session.plan.price().packages().get(index).priceU()); }
            catch (RuntimeException error) {
                session.state=State.QUARANTINED; session.stop=Stop.ERROR;
                close(session); recordEnd(session,Stop.ERROR,now); return null;
            }
            if (payment==null) { end(session,reason(session,Stop.NO_RESOURCES),now); return null; }
            session.everPaid=true;
            session.rollback=payment; // Own the receipt before any external validation can fail/reenter.
            if (!valid(session) || session.cancelRequested!=null) {
                failUnsubmitted(session,reason(session,Stop.BINDING_INVALID),now); return null;
            }
            if (reservation!=null && !transactionCooldowns.commitReserved(reservation)) {
                failUnsubmitted(session,Stop.COOLDOWN_CHANGED,now); return null;
            }
            // No external calls between CD commit, receipt consumption and paid-budget publication.
            session.rollback=null;
            Grant grant=new Grant(session,index,now,add(now,session.channel?20:1),budgets);
            session.grants.add(grant); session.state=State.ACTIVE;
            return grant;
        } catch (RuntimeException error) {
            if (session.rollback!=null) failUnsubmitted(session,Stop.ERROR,now);
            else end(session,Stop.ERROR,now);
            throw error;
        } finally {
            if (reservation!=null) transactionCooldowns.abortReservation(reservation);
            operating=false;
        }
    }

    /** Target and pulse identity are retired once across every branch/package in this cast. */
    public Ticket reserve(Grant grant, String effectId, int pulseIndex, int branch, UUID target,
                          ExactValue amount, long now) {
        observe(now); Objects.requireNonNull(target); Objects.requireNonNull(amount);
        Session session=own(grant);
        if (operating || session!=current || session.state!=State.ACTIVE || grant.closed() || now>=grant.end) return null;
        var effect=session.plan.effects().stream().filter(e->e.word().id().equals(effectId)).findFirst()
                .orElseThrow(()->bad("Effect not in this session"));
        if (pulseIndex<0 || pulseIndex>=effect.schedule().pulses().size() || branch<0 || branch>=effect.spatial().branches())
            throw bad("Pulse/branch outside frozen table");
        var pulse=effect.schedule().pulses().get(pulseIndex);
        long due=add(session.readyTick,pulse.tickOffset());
        if (pulse.packageIndex()!=grant.index || now!=due) return null;
        NodeKey key=new NodeKey(effectId,pulseIndex,branch,target);
        Ticket previous=session.nodes.get(key);
        if (previous!=null) {
            if (!previous.amount().equals(amount)) throw bad("Repeated node changed its amount");
            return previous;
        }
        if (amount.signum()<=0) throw bad("Payload must be positive");
        operating=true;
        try {
            boolean bound=valid(session);
            if (!bound || !session.host.permitsTarget(effectId,target) || session.cancelRequested!=null) {
                if (session.cancelRequested!=null || !bound) end(session,reason(session,Stop.BINDING_INVALID),now);
                return null;
            }
            if (!session.targets.contains(target) && session.targets.size()>=8) return null;
            long inBranch=session.nodes.keySet().stream().filter(k->k.effect.equals(effectId)&&k.pulse==pulseIndex&&k.branch==branch).count();
            if (inBranch>=effect.spatial().targetCapacity() || session.nodes.size()>=session.plan.worstCaseNodes()) return null;
            String pulseKey=effectId+":"+pulseIndex;
            ExactValue allocated=session.pulseAllocated.getOrDefault(pulseKey,ExactValue.ZERO);
            ExactValue limit=effect.output().ledgerBudget().divide(effect.schedule().totalAmountFactor()).multiply(pulse.amountFactor());
            if (allocated.add(amount).compareTo(limit)>0) return null;
            var allocation=grant.ledger.reserve(session.nodes.size(),effectId,amount);
            if (allocation==null) return null;
            Ticket ticket=new Ticket(grant,key,due,allocation);
            session.nodes.put(key,ticket); session.targets.add(target); session.pulseAllocated.put(pulseKey,allocated.add(amount));
            return ticket;
        } finally { operating=false; }
    }
    public List<DuePulse> duePulses(Grant grant, long now) {
        observe(now); Session session=own(grant);
        if (operating || session!=current || session.state!=State.ACTIVE || grant.closed() || now>=grant.end) return List.of();
        List<DuePulse> result=new ArrayList<>();
        for (var effect:session.plan.effects()) for (var pulse:effect.schedule().pulses())
            if (pulse.packageIndex()==grant.index && add(session.readyTick,pulse.tickOffset())==now)
                result.add(new DuePulse(effect,pulse,grant.snapshot(effect.word().id()).initial().multiply(pulse.withinPackageFactor())));
        return List.copyOf(result);
    }
    /** Consume before the irreversible effect. The world consumer must not apply on false. */
    public boolean commit(Ticket ticket, long now) { return deliver(ticket,now,()->{}); }
    /** Keep the same coordinator occupied across the native hurt/heal callback stack.
     * An exception never restores a spent node; a callback cancellation is drained on exit.
     */
    public boolean deliver(Ticket ticket, long now, Runnable effect) {
        Objects.requireNonNull(effect);
        observe(now); if (ticket==null) throw bad("Missing ticket");
        Session session=own(ticket.grant);
        if (operating || session!=current || session.state!=State.ACTIVE || now!=ticket.due || now>=ticket.grant.end) return false;
        operating=true;
        try {
            boolean bound=valid(session);
            if (!bound || !session.host.permitsTarget(ticket.key.effect,ticket.key.target) || session.cancelRequested!=null) {
                if (session.cancelRequested!=null || !bound) end(session,reason(session,Stop.BINDING_INVALID),now);
                return false;
            }
            if (!ticket.grant.ledger.commit(ticket.allocation)) return false;
            effect.run();
            return true;
        } finally {
            operating=false;
            if (session.cancelRequested!=null && session.state!=State.ENDED && session.state!=State.QUARANTINED)
                end(session,session.cancelRequested,session.cancelTick);
        }
    }
    public boolean cancel(Session session, Stop stop, long now) {
        observe(now); own(session); Objects.requireNonNull(stop);
        if (stop==Stop.COMPLETE) throw bad("Completion is owned by the original clock");
        if (session!=current || session.state==State.ENDED || session.state==State.QUARANTINED) return false;
        if (session.cancelRequested==null) { session.cancelRequested=stop; session.cancelTick=now; }
        if (operating) return true;
        operating=true;
        try {
            if (session.rollback!=null) failUnsubmitted(session,session.cancelRequested,session.cancelTick);
            else end(session,session.cancelRequested,session.cancelTick);
            return true;
        } finally { operating=false; }
    }
    public void advance(long now) {
        observe(now); Session session=current;
        if (operating || session==null || session.state==State.ENDED || session.state==State.QUARANTINED || session.lastAdvance==now) return;
        if (now<session.lastAdvance) throw bad("Session clock moved backwards");
        session.lastAdvance=now; operating=true;
        try {
            if (session.rollback!=null) { failUnsubmitted(session,session.stop==null?Stop.ERROR:session.stop,now); return; }
            if (!valid(session) || session.cancelRequested!=null) { end(session,reason(session,Stop.BINDING_INVALID),now); return; }
            for (Grant grant:session.grants) if (now>=grant.end) grant.ledger.close();
            long due=add(session.readyTick,session.grants.size()*20L);
            if (session.grants.size()<session.plan.price().packages().size() && now>due) { end(session,Stop.MISSED_TICK,due); return; }
            if (now>=session.naturalEnd && session.grants.size()==session.plan.price().packages().size()) { end(session,Stop.COMPLETE,session.naturalEnd); return; }
            if (session.state==State.WINDUP && now>=session.readyTick) session.state=State.READY;
        } finally { operating=false; }
    }
    private void failUnsubmitted(Session session, Stop reason, long now) {
        session.state=State.ROLLBACK_PENDING; session.stop=reason;
        close(session); recordEnd(session,reason,now);
        Refund result;
        try { result=Objects.requireNonNull(session.rollback.refundUnsubmitted()); }
        catch (RuntimeException error) { result=Refund.PENDING; }
        if (result==Refund.UNCERTAIN) { session.state=State.QUARANTINED; close(session); recordEnd(session,reason,now); }
        else if (result==Refund.DONE) { session.rollback=null; end(session,reason,now); }
    }
    private void end(Session session, Stop reason, long now) {
        if (session.state==State.ENDED) return;
        session.state=State.ENDED; session.stop=reason; close(session); recordEnd(session,reason,now);
    }
    private void recordEnd(Session session, Stop reason, long now) {
        if (session.endRecorded) return;
        session.endRecorded=true;
        long endTick=Math.min(now,session.naturalEnd);
        if (session.channel && !session.grants.isEmpty())
            cooldowns.recordChannelEndDeadline(session.plan.cooldownKeys(),add(endTick,session.plan.cooldownTicks()));
        if (session.everPaid && (session.channel||session.charged) && reason!=Stop.COMPLETE)
            cooldowns.extendRecoveryLock(endTick,6);
        session.host.ended(reason);
    }
    private static void close(Session session) { for (Grant grant:session.grants) grant.ledger.close(); }
    private boolean valid(Session session) { return session.host.valid(); }
    private static Stop reason(Session session, Stop fallback) { return session.cancelRequested==null?fallback:session.cancelRequested; }
    private void own(Session session) { if (session==null || session.owner!=this) throw bad("Foreign session"); }
    private Session own(Grant grant) {
        if (grant==null) throw bad("Missing grant"); own(grant.session);
        if (!grant.session.grants.contains(grant)) throw bad("Unpublished grant"); return grant.session;
    }
    private static void validatePlan(ReworkCompiledPlan plan) {
        Objects.requireNonNull(plan);
        if (plan.syntax().normalizedWords().stream().anyMatch(w->w.label().equals(WordKey.CHARGE.label())))
            throw bad("Live charge input/hold timing is not connected yet");
        if (plan.wand().planCapabilities().contains(ReworkWandProfile.PlanCapability.CYCLE_REFUND))
            throw bad("Completion-return consumer is not connected yet");
        if (plan.effects().isEmpty() || plan.effects().size()>2 || plan.price().packages().isEmpty() || plan.price().packages().size()>6)
            throw bad("Invalid plan size");
        var topology=plan.effects().get(0).schedule().topology();
        boolean personalWard=plan.effects().size()==1 && plan.effects().get(0).word().label().equals(WordKey.WARD.label())
                && plan.syntax().mainDelivery() == MainDelivery.SELF
                && plan.effects().get(0).spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                && plan.effects().get(0).spatial().targetCapacity()==1 && plan.effects().get(0).spatial().branches()==1;
        if (topology!=ReworkSchedule.Topology.ONCE && topology!=ReworkSchedule.Topology.CHANNEL
                && !(topology==ReworkSchedule.Topology.STATE_ONCE && personalWard))
            throw bad("Detached/state/contact consumers are not connected yet");
        for (var effect:plan.effects()) if (effect.stage()!=0 || effect.schedule().topology()!=topology
                || effect.schedule().anchor()!=ReworkSchedule.Anchor.CAST_COMMIT || effect.schedule().startOffsetTicks()!=0
                || effect.output().components().size()!=1)
            throw bad("Plan needs a dedicated stage/anchor/component consumer");
    }
    private static long add(long tick,long delta) { if (delta<0 || tick>Long.MAX_VALUE-delta) throw bad("Session deadline overflow"); return tick+delta; }
    private void observe(long now) {
        tick(now);
        if (hasClock && now<observedTick) throw bad("Coordinator clock moved backwards");
        hasClock=true; observedTick=now;
    }
    private static void tick(long tick) { if (tick<0) throw bad("Negative server tick/intent"); }
    private static IllegalArgumentException bad(String reason) { return new IllegalArgumentException(reason); }
}
