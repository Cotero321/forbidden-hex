package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.math.BigInteger;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;

/** One player's transient server-thread coordinator. No client input or world effect is executed.
 * Package commit is an opaque paid-budget handoff to a separately authorized world consumer.
 * Direct instant/channel clocks and one personal ward creation are admitted.
 */
public final class ReworkCastSessions {
    private static final int MAX_TARGETS = 8;

    /** Filter sorted, distinct candidates before splitting a pulse. Only reserve() records actual targets. */
    private static <T> List<T> eligible(Set<UUID> previous, List<T> sorted, int cap, Function<T, UUID> id) {
        int remaining = MAX_TARGETS - previous.size();
        if (remaining >= cap) return sorted.subList(0, Math.min(cap, sorted.size()));
        List<T> selected = new ArrayList<>(cap);
        for (T candidate : sorted) {
            if (!previous.contains(id.apply(candidate))) {
                if (remaining == 0) continue;
                remaining--;
            }
            selected.add(candidate);
            if (selected.size() == cap) break;
        }
        return selected;
    }
    public enum State { WINDUP, READY, ACTIVE, ROLLBACK_PENDING, QUARANTINED, ENDED }
    public enum Stop { COMPLETE, RELEASED, BINDING_INVALID, NO_RESOURCES, COOLDOWN_CHANGED, MISSED_TICK, ERROR }
    public enum Refund { DONE, PENDING, UNCERTAIN }
    public interface Payment { Refund refundUnsubmitted(); }
    public interface Host {
        boolean valid();
        Payment pay(int packageIndex, BigInteger priceU);
        boolean permitsTarget(String effectId, UUID target);
        default void ended(Stop reason) {}
        /** After launch a carrier no longer needs the hand/slot binding: owner alive, same level, same state. */
        default boolean releasedValid() { return valid(); }
        default boolean permitsReleasedTarget(String effectId, UUID target) { return permitsTarget(effectId, target); }
    }
    record StandingWindup(ExactValue boosted, ExactValue normal, LongSupplier clock, BooleanSupplier retained) {}

    public static final class Session {
        private final ReworkCastSessions owner;
        private final long intent, started;
        private long readyTick, naturalEnd;
        private StandingWindup standing;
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
        /** Opened through {@link #beginDetached}; bought only by {@link #launch}. */
        private boolean detached;
        private Payment rollback;
        private Session(ReworkCastSessions owner, long intent, long readyTick, long naturalEnd,
                        ReworkCompiledPlan plan, Host host, boolean channel, boolean charged) {
            this.owner=owner; this.intent=intent; this.readyTick=readyTick; this.naturalEnd=naturalEnd;
            this.plan=plan; this.host=host; this.channel=channel; this.charged=charged;
            this.started=readyTick-plan.windupTicks();
        }
        public State state() { return state; }
        public Stop stopReason() { return stop; }
        public long intent() { return intent; }
        public long readyTick() {
            // Direct executors can query or commit before the owner's end-of-tick advance.
            if (standing != null) refreshWindup(standing.clock().getAsLong());
            return readyTick;
        }

        private void refreshWindup(long now) {
            if (standing == null) return;
            if (now > readyTick || state != State.WINDUP && state != State.READY) {
                standing = null;
                return;
            }
            if (standing.retained().getAsBoolean()) return;
            // The first interrupted tick earns normal speed. Only earlier ticks earned the boost.
            long completedTicks = Math.max(0, now - started - 1);
            ExactValue remaining = standing.boosted().subtract(ExactValue.of(completedTicks));
            long normalTicks = remaining.multiply(standing.normal()).divide(standing.boosted()).ceilPriceIntExact();
            long revised = add(add(started, completedTicks), normalTicks);
            naturalEnd = add(naturalEnd, revised - readyTick);
            readyTick = revised;
            if (now < revised) state = State.WINDUP;
            standing = null;
        }
        Host host() { return host; }
        /** The frozen plan this session was admitted with (package-private: executors in this package only). */
        ReworkCompiledPlan plan() { return plan; }
        public int purchasedPackages() { return grants.size(); }
        public int uniqueTargets() { return targets.size(); }
        <T> List<T> eligibleTargets(List<T> sorted, int cap, Function<T, UUID> id) {
            return eligible(targets, sorted, cap, id);
        }
    }
    public static final class Grant {
        private final Session session;
        private final int index;
        private final long start, end;
        private final ReworkBudgetLedger ledger;
        /** Ledger handed to a {@link Released} carrier; the ended session must not close it. */
        private boolean transferred;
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
    /**
     * Paid package-0 budget of a detached carrier plan (投), owned after its session commits (2026-11-25).
     * The session ends COMPLETE at launch, so flight time never blocks the next cast. A released carrier keeps only
     * owner/level/state validity (hand, slot and release do not stop it), consumes at contact, and its unspent
     * budget is discarded at the frozen deadline: nothing is refunded, re-bought or carried to another cast.
     */
    public static final class Released {
        private final ReworkCastSessions owner;
        private final long intent, start, deadline;
        private final ReworkCompiledPlan plan;
        private final Host host;
        private final ReworkBudgetLedger ledger;
        private final Map<NodeKey, ContactTicket> nodes = new LinkedHashMap<>();
        private final Set<UUID> targets = new HashSet<>();
        private final Map<String, ExactValue> allocated = new HashMap<>();
        private boolean closed;
        private Released(ReworkCastSessions owner, long intent, long start, long deadline, ReworkCompiledPlan plan,
                         Host host, ReworkBudgetLedger ledger) {
            this.owner=owner; this.intent=intent; this.start=start; this.deadline=deadline;
            this.plan=plan; this.host=host; this.ledger=ledger;
        }
        public long intent() { return intent; }
        public long start() { return start; }
        public long deadline() { return deadline; }
        public ReworkCompiledPlan plan() { return plan; }
        public boolean closed() { return closed; }
        public int uniqueTargets() { return targets.size(); }
        <T> List<T> eligibleTargets(List<T> sorted, int cap, Function<T, UUID> id) {
            return eligible(targets, sorted, cap, id);
        }
        public ReworkBudgetLedger.Snapshot snapshot(String effectId) { return ledger.snapshot(effectId); }
    }
    /** One contact node of a released carrier; reserve and deliver happen on the contact tick. */
    public static final class ContactTicket {
        private final Released carrier;
        private final NodeKey key;
        private final long due;
        private final ReworkBudgetLedger.Ticket allocation;
        private ContactTicket(Released carrier, NodeKey key, long due, ReworkBudgetLedger.Ticket allocation) {
            this.carrier=carrier; this.key=key; this.due=due; this.allocation=allocation;
        }
        public ExactValue amount() { return allocation.amount(); }
        public ReworkBudgetLedger.State state() { return allocation.state(); }
    }
    /** Released carriers per player across both hands; extra launches are refused before payment. */
    public static final int MAX_RELEASED = 4;
    /** Hard bound on one carrier's frozen lifetime. */
    public static final int MAX_CARRIER_TICKS = 200;
    private final List<Released> released = new ArrayList<>();

    private ReworkCooldownLedger cooldowns;
    private Session current;
    private boolean operating, hasIntent;
    private long lastIntent, observedTick;
    private boolean hasClock;
    public ReworkCastSessions(ReworkCooldownLedger cooldowns) { this.cooldowns=Objects.requireNonNull(cooldowns); }
    public boolean busy() { return current!=null && current.state!=State.ENDED; }
    /** Frozen estimate, before live payment modifiers. Negative outside an active channel, zero for its last paid package. */
    public long nextChannelQuote() {
        if (!busy() || !current.channel || current.state!=State.ACTIVE) return -1;
        var packages = current.plan.price().packages();
        int next = current.purchasedPackages();
        return next < packages.size() ? packages.get(next).priceU().longValueExact() : 0;
    }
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
        return begin(intent,plan,host,now,false,null);
    }
    /** Only the detached-carrier world consumer may open these; a plain begin still rejects them. */
    public Session beginDetached(long intent, ReworkCompiledPlan plan, Host host, long now) {
        return begin(intent,plan,host,now,true,null);
    }
    Session begin(long intent, ReworkCompiledPlan plan, Host host, long now, boolean allowDetached, StandingWindup standing) {
        if (allowDetached && !detached(plan)) throw bad("Plan is not a detached carrier plan");
        observe(now); tick(intent); Objects.requireNonNull(host); validatePlan(plan,allowDetached);
        if (operating || busy() || hasIntent && intent<=lastIntent) return null;
        long ready=add(now,plan.windupTicks());
        boolean channel=plan.effects().get(0).schedule().topology()==ReworkSchedule.Topology.CHANNEL;
        long end=add(ready,channel?plan.price().packages().size()*20L:1);
        long maxDelay = standing == null ? 0 : standing.normal().ceilPriceIntExact() - plan.windupTicks();
        if (plan.effects().get(0).schedule().topology()==ReworkSchedule.Topology.STATE_ONCE)
            add(add(ready,maxDelay),plan.effects().get(0).output().finalDurationTicks());
        add(add(end,maxDelay),Math.max(plan.cooldownTicks(),6)); // Includes losing the opening standing bonus.
        operating=true;
        try {
            if (!host.valid() || !cooldowns.readiness(now,plan.cooldownKeys()).ready()) return null;
            current=new Session(this,intent,ready,end,plan,host,channel,
                    plan.syntax().normalizedWords().stream().anyMatch(w->w.label().equals(WordKey.CHARGE.label())));
            current.detached=allowDetached;
            if (maxDelay > 0) current.standing=standing;
            hasIntent=true; lastIntent=intent;
            return current;
        } finally { operating=false; }
    }

    /** Explicit world-consumer handoff. Must be called at the original package tick, never catch up.
     * Payment callbacks run with this coordinator occupied; final CD + grant publication has no callbacks.
     */
    public Grant purchase(Session session, long now) {
        own(session);
        if (session.detached) throw bad("Detached carrier sessions are bought through launch");
        return buy(session,now);
    }
    private Grant buy(Session session, long now) {
        observe(now); own(session);
        if (operating || session!=current || session.state==State.ENDED
                || session.state==State.ROLLBACK_PENDING || session.state==State.QUARANTINED) return null;
        int index=session.grants.size();
        if (index>=session.plan.price().packages().size()) return null;
        long due=add(session.readyTick(),index*20L);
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

    /**
     * Detached carrier plans: buy package 0 exactly like {@link #purchase} (same payment, CD/GCD commit and
     * rollback), then hand the paid ledger to a {@link Released} owner and end the session COMPLETE.
     */
    public Released launch(Session session, long now) {
        observe(now); own(session);
        if (!session.detached || !detached(session.plan)) throw bad("Session was not opened for a detached carrier");
        if (operating || session!=current) return null;
        released.removeIf(r->r.closed);
        if (released.size()>=MAX_RELEASED) { cancel(session,Stop.NO_RESOURCES,now); return null; }
        long lifetime=carrierLifetimeTicks(session.plan);
        Grant grant=buy(session,now);
        if (grant==null) return null;
        Released carrier=new Released(this,session.intent,now,add(now,lifetime),session.plan,session.host,grant.ledger);
        grant.transferred=true;
        released.add(carrier);
        operating=true;
        try { end(session,Stop.COMPLETE,now); } finally { operating=false; }
        return carrier;
    }

    /** One node per effect/branch/target for the whole carrier; the amount is capped by the frozen pulse share. */
    public ContactTicket reserveContact(Released carrier, String effectId, int branch, UUID target,
                                        ExactValue amount, long now) {
        return reserveContact(carrier, effectId, 0, branch, target, amount, now);
    }

    /**
     * 旋/雨 (batch 3, 2026-11-27): a prepaid field carrier settles pulse {@code pulseIndex} of its frozen table. One node
     * per effect/pulse/branch/target; each pulse is capped by its own frozen share (B/total factor x pulse factor), so an
     * empty or short pulse never lends its share to a later one. Pulse 0 is the single-contact case of every other carrier.
     */
    public ContactTicket reserveContact(Released carrier, String effectId, int pulseIndex, int branch, UUID target,
                                        ExactValue amount, long now) {
        return reserveContact(carrier, effectId, pulseIndex, branch, target, amount, now, now);
    }

    /** A real burst contact may reserve its due tick up to 20 ticks later. */
    ContactTicket reserveContact(Released carrier, String effectId, int pulseIndex, int branch, UUID target,
                                 ExactValue amount, long now, long due) {
        observe(now); own(carrier); Objects.requireNonNull(target); Objects.requireNonNull(amount);
        if (operating || carrier.closed || now<carrier.start || due<now || due>=carrier.deadline || due-now>20) return null;
        var effect=carrier.plan.effects().stream().filter(e->e.word().id().equals(effectId)).findFirst()
                .orElseThrow(()->bad("Effect not in this carrier"));
        if (branch<0 || branch>=effect.spatial().branches()) throw bad("Branch outside frozen table");
        if (pulseIndex<0 || pulseIndex>=effect.schedule().pulses().size()) throw bad("Pulse outside frozen table");
        var topology=effect.schedule().topology();
        if (due!=now && topology!=ReworkSchedule.Topology.BURST) return null;
        boolean erodeTable=topology==ReworkSchedule.Topology.ERODE;
        if (erodeTable && pulseIndex!=0) return null;
        var pulse=effect.schedule().pulses().get(pulseIndex);
        // An erode contact buys the whole intrinsic table at once; its state then spends it as B/4 pulses.
        ExactValue contactFactor=erodeTable?effect.schedule().totalAmountFactor():pulse.amountFactor();
        NodeKey key=new NodeKey(effectId,pulseIndex,branch,target);
        ContactTicket previous=carrier.nodes.get(key);
        if (previous!=null) {
            if (!previous.amount().equals(amount)) throw bad("Repeated node changed its amount");
            return previous;
        }
        if (amount.signum()<=0) throw bad("Payload must be positive");
        operating=true;
        try {
            if (!carrier.host.releasedValid()) { closeReleased(carrier); return null; }
            if (!carrier.host.permitsReleasedTarget(effectId,target)) return null;
            if (!carrier.targets.contains(target) && carrier.targets.size()>=MAX_TARGETS) return null;
            long inBranch=carrier.nodes.keySet().stream().filter(k->k.effect.equals(effectId)&&k.pulse==pulseIndex&&k.branch==branch).count();
            if (inBranch>=effect.spatial().targetCapacity() || carrier.nodes.size()>=carrier.plan.worstCaseNodes()) return null;
            String pulseKey=effectId+":"+pulseIndex;
            ExactValue allocated=carrier.allocated.getOrDefault(pulseKey,ExactValue.ZERO);
            ExactValue limit=effect.output().ledgerBudget().divide(effect.schedule().totalAmountFactor()).multiply(contactFactor);
            if (allocated.add(amount).compareTo(limit)>0) return null;
            var allocation=carrier.ledger.reserve(carrier.nodes.size(),effectId,amount);
            if (allocation==null) return null;
            ContactTicket ticket=new ContactTicket(carrier,key,due,allocation);
            carrier.nodes.put(key,ticket); carrier.targets.add(target); carrier.allocated.put(pulseKey,allocated.add(amount));
            return ticket;
        } finally { operating=false; }
    }

    /** Commit before the irreversible effect, on the reserve tick only. A refused target returns its share. */
    public boolean deliverContact(ContactTicket ticket, long now, Runnable effect) {
        Objects.requireNonNull(effect); observe(now); if (ticket==null) throw bad("Missing ticket");
        Released carrier=ticket.carrier; own(carrier);
        if (operating || carrier.closed || now!=ticket.due || now>=carrier.deadline) return false;
        operating=true;
        try {
            if (!carrier.host.releasedValid()) { closeReleased(carrier); return false; }
            if (!carrier.host.permitsReleasedTarget(ticket.key.effect,ticket.key.target)) { unreserve(ticket); return false; }
            if (!carrier.ledger.commit(ticket.allocation)) return false;
            effect.run();
            return true;
        } finally { operating=false; }
    }

    void discardContact(ContactTicket ticket, long now) {
        observe(now);
        own(ticket.carrier);
        if (!operating && !ticket.carrier.closed && now>=ticket.due) unreserve(ticket);
    }

    /** Carrier ended early (impact, path or bounce limit): discard what it did not spend. */
    public void finish(Released carrier, long now) {
        observe(now); own(carrier);
        if (operating) throw bad("Finish during an active callback");
        closeReleased(carrier);
        released.removeIf(r->r.closed);
    }

    /** Per-tick: frozen deadlines and owner validity, independent of whether a session is busy. */
    public void expireReleased(long now) {
        observe(now);
        if (operating || released.isEmpty()) return;
        operating=true;
        try {
            for (Released carrier:released) if (now>=carrier.deadline || !carrier.host.releasedValid()) closeReleased(carrier);
        } finally { operating=false; }
        released.removeIf(r->r.closed);
    }

    /** Death, logout, dimension change, server stop or a tick error: no carrier outlives its owner binding. */
    public void clearReleased(long now) {
        observe(now);
        for (Released carrier:released) closeReleased(carrier);
        released.clear();
    }

    public List<Released> released() { return List.copyOf(released); }

    private void unreserve(ContactTicket ticket) {
        Released carrier=ticket.carrier;
        if (carrier.ledger.release(ticket.allocation)) {
            String pulseKey=ticket.key.effect+":"+ticket.key.pulse;
            ExactValue left=carrier.allocated.getOrDefault(pulseKey,ExactValue.ZERO).subtract(ticket.amount());
            carrier.allocated.put(pulseKey,left.max(ExactValue.ZERO));
        }
    }

    private static void closeReleased(Released carrier) {
        if (carrier.closed) return;
        carrier.closed=true;
        carrier.ledger.close();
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
            if (!session.targets.contains(target) && session.targets.size()>=MAX_TARGETS) return null;
            long inBranch=session.nodes.keySet().stream().filter(k->k.effect.equals(effectId)&&k.pulse==pulseIndex&&k.branch==branch).count();
            if (inBranch>=effect.spatial().targetCapacity() || session.nodes.size()>=session.plan.worstCaseNodes()) return null;
            String pulseKey=effectId+":"+pulseIndex;
            ExactValue allocated=session.pulseAllocated.getOrDefault(pulseKey,ExactValue.ZERO);
            // 附蚀 (2026-11-26): pulse 0 buys the whole intrinsic table; the attached state then spends it as B/4 pulses.
            boolean erodeTable=effect.schedule().topology()==ReworkSchedule.Topology.ERODE;
            if (erodeTable && pulseIndex!=0) return null;
            ExactValue limit=effect.output().ledgerBudget().divide(effect.schedule().totalAmountFactor())
                    .multiply(erodeTable?effect.schedule().totalAmountFactor():pulse.amountFactor());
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
        session.refreshWindup(now);
        session.lastAdvance=now; operating=true;
        try {
            if (session.rollback!=null) { failUnsubmitted(session,session.stop==null?Stop.ERROR:session.stop,now); return; }
            if (!valid(session) || session.cancelRequested!=null) { end(session,reason(session,Stop.BINDING_INVALID),now); return; }
            for (Grant grant:session.grants) if (!grant.transferred && now>=grant.end) grant.ledger.close();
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
    private static void close(Session session) { for (Grant grant:session.grants) if (!grant.transferred) grant.ledger.close(); }
    private void own(Released carrier) { if (carrier==null || carrier.owner!=this) throw bad("Foreign carrier"); }

    /** 投 with every effect on a single first-contact pulse at stage 0. Later batches add bounded variants. */
    static boolean detached(ReworkCompiledPlan plan) {
        if (plan.syntax().mainDelivery()==MainDelivery.SWEEP) return sweep(plan);
        if (plan.syntax().mainDelivery()==MainDelivery.ORBIT) return orbit(plan);
        // 置扩词 (2026-11-27, Q4=A): 置+延 / 置+坠 hand package 0 to an anchor carrier; other 置 plans stay attached.
        if (plan.syntax().mainDelivery()==MainDelivery.PLACE) return ReworkPlacements.releasedPlan(plan);
        // 附旋 (batch 3): the following field runs on a released carrier; every other 附 plan stays attached.
        if (plan.syntax().mainDelivery()==MainDelivery.ATTACH) return ReworkAttachedFields.supported(plan);
        if (plan.syntax().mainDelivery()!=MainDelivery.PROJECT || plan.effects().isEmpty()) return false;
        for (var effect:plan.effects()) {
            var schedule=effect.schedule();
            // Control (缚压牵斥削, 2026-11-26): one first-contact state node; 压 owns its two typed components.
            boolean control=ReworkControl.supported(effect.word().label());
            // 蚀 (2026-11-26): the contact commits B once; the attached state owns its four intrinsic pulses.
            boolean erode=effect.word().label().equals(WordKey.ERODE.label());
            // 封首批 (2026-11-26): one first-contact seal state, single component.
            boolean seal=effect.word().label().equals(WordKey.SEAL.label());
            // 佑隐感标 (2026-11-26, Q4=A): 投标 is one first-contact mark state, single component, no damage.
            boolean mark=effect.word().label().equals(WordKey.MARK.label());
            var topology=schedule.topology();
            boolean echo=topology==ReworkSchedule.Topology.ECHO && effect.word().key()==WordKey.BLAST;
            boolean burst=topology==ReworkSchedule.Topology.BURST && ReworkProjectiles.burstEffect(effect.word().key());
            var anchor=burst?ReworkSchedule.Anchor.CAST_COMMIT:ReworkSchedule.Anchor.FIRST_CONTACT;
            if (effect.stage()!=0 || !(echo || burst || topology==ReworkSchedule.Topology.ONCE
                    || (control || seal || mark) && topology==ReworkSchedule.Topology.STATE_ONCE
                    || erode && topology==ReworkSchedule.Topology.ERODE)
                    || schedule.anchor()!=anchor || schedule.startOffsetTicks()!=0
                    || schedule.pulses().size()!=(erode?ReworkErode.PULSES:burst?3:echo?2:1)
                    || !(control?ReworkControl.components(effect):effect.output().components().size()==1)) return false;
        }
        return plan.price().packages().size()==1;
    }

    /** 挥 (2026-11-27, Q3=A): one 击 on a single cast-commit pulse, capacity 1, swept from the real wand tip as a
     * released carrier so the one contact may land on any of the sweep ticks. Everything else is refused before payment. */
    static boolean sweep(ReworkCompiledPlan plan) {
        if (plan.effects().size()!=1 || plan.price().packages().size()!=1) return false;
        var effect=plan.effects().get(0);var schedule=effect.schedule();
        // 汲 (2026-11-27, Q1=A): 挥+汲 shares the 挥+击 gate; the carrier owns the per-session restore cap.
        return (effect.word().label().equals(WordKey.STRIKE.label()) || effect.word().label().equals(WordKey.SIPHON.label()))
                && effect.stage()==0
                && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                && effect.spatial().branches()==1 && effect.spatial().targetCapacity()==1
                && effect.spatial().range().signum()>0
                && schedule.topology()==ReworkSchedule.Topology.ONCE && schedule.anchor()==ReworkSchedule.Anchor.CAST_COMMIT
                && schedule.startOffsetTicks()==0 && schedule.pulses().size()==1
                && effect.output().components().size()==1;
    }

    /** 绕 (2026-11-27, Q4=A): 绕+击 (2 carriers) or 绕+击+叉 (3), one shared B, one CAST_COMMIT state window
     * (80 ticks, 160 with 续). Each carrier settles its own share once; 绕+屏 runs as a direct state, not here. */
    static boolean orbit(ReworkCompiledPlan plan) {
        if (plan.effects().size()!=1 || plan.price().packages().size()!=1) return false;
        var effect=plan.effects().get(0);var schedule=effect.schedule();
        int branches=effect.spatial().branches();
        return effect.word().label().equals(WordKey.STRIKE.label()) && effect.stage()==0
                && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                && (branches==2 || branches==3) && effect.spatial().targetCapacity()==branches
                && effect.spatial().range().signum()>0
                && schedule.topology()==ReworkSchedule.Topology.STATE_ONCE && schedule.anchor()==ReworkSchedule.Anchor.CAST_COMMIT
                && schedule.startOffsetTicks()==0 && schedule.pulses().size()==1
                && schedule.windowTicks()>=1 && schedule.windowTicks()<=MAX_CARRIER_TICKS
                && effect.impactBudgetShare().signum()==0 && effect.output().components().size()==1;
    }

    /** Frozen flight bound: path (return uses its total path; bounces never reset it) over speed, plus two ticks.
     * 绕 carriers live for their frozen orbit window instead (they never travel a path). */
    static long carrierLifetimeTicks(ReworkCompiledPlan plan) {
        // 置+延/坠: the 延 offset plus the longest 坠 drop plus the settle tick (ReworkPlacements).
        if (plan.syntax().mainDelivery()==MainDelivery.PLACE) {
            long lifetime=ReworkPlacements.releasedLifetime(plan);
            int max=ReworkTriggers.decoyTemplate(plan)?ReworkDecoys.MAX_TICKS+1:MAX_CARRIER_TICKS;
            if (lifetime<1 || lifetime>max) throw bad("Carrier lifetime exceeds bound");
            return lifetime;
        }
        // 附旋 (batch 3): the frozen field window (ReworkFields.lifetime).
        if (plan.syntax().mainDelivery()==MainDelivery.ATTACH) {
            long lifetime=ReworkAttachedFields.releasedLifetime(plan);
            int max=ReworkTriggers.markTemplate(plan)?ReworkTriggers.MAX_MARK_TICKS+1:MAX_CARRIER_TICKS;
            if (lifetime<1 || lifetime>max) throw bad("Carrier lifetime exceeds bound");
            return lifetime;
        }
        if (plan.syntax().mainDelivery()==MainDelivery.ORBIT) {
            long window=plan.effects().get(0).schedule().windowTicks();
            if (window<1 || window>MAX_CARRIER_TICKS) throw bad("Carrier lifetime exceeds bound");
            return window;
        }
        long longest=1;
        for (var effect:plan.effects()) {
            ExactValue path=plan.modifiers().returnPathLimit().signum()>0?plan.modifiers().returnPathLimit():effect.spatial().range();
            ExactValue speed=effect.spatial().speed();
            if (speed.signum()<=0 || path.signum()<=0) throw bad("Carrier path and speed must be positive");
            var schedule=effect.schedule();
            long extra=schedule.topology()==ReworkSchedule.Topology.BURST ? schedule.windowTicks()+20L
                    : schedule.topology()==ReworkSchedule.Topology.ECHO ? schedule.windowTicks() : 0;
            longest=Math.max(longest,(long)path.divide(speed).ceilPriceIntExact()+2L+extra);
        }
        if (longest>MAX_CARRIER_TICKS) throw bad("Carrier lifetime exceeds bound");
        return longest;
    }
    private boolean valid(Session session) { return session.host.valid(); }
    private static Stop reason(Session session, Stop fallback) { return session.cancelRequested==null?fallback:session.cancelRequested; }
    private void own(Session session) { if (session==null || session.owner!=this) throw bad("Foreign session"); }
    private Session own(Grant grant) {
        if (grant==null) throw bad("Missing grant"); own(grant.session);
        if (!grant.session.grants.contains(grant)) throw bad("Unpublished grant"); return grant.session;
    }
    private static void validatePlan(ReworkCompiledPlan plan, boolean allowDetached) {
        Objects.requireNonNull(plan);
        if (plan.effects().isEmpty() || plan.effects().size()>2 || plan.price().packages().isEmpty() || plan.price().packages().size()>6)
            throw bad("Invalid plan size");
        if (detached(plan)) {
            if (!allowDetached) throw bad("Detached/state/contact consumers are not connected yet");
            return;
        }
        var topology=plan.effects().get(0).schedule().topology();
        boolean personalWard=plan.effects().size()==1 && plan.effects().get(0).word().label().equals(WordKey.WARD.label())
                && plan.syntax().mainDelivery() == MainDelivery.SELF
                && plan.effects().get(0).spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                && plan.effects().get(0).spatial().targetCapacity()==1 && plan.effects().get(0).spatial().branches()==1;
        boolean attachedControl=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.ATTACH
                && ReworkControl.supported(plan.effects().get(0).word().label());
        // 自身四词 (2026-11-26): 强/反 are finite self states; 反 carries the mitigation + counter components.
        String selfLabel=plan.effects().get(0).word().label();
        boolean selfState=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.SELF
                && (selfLabel.equals(WordKey.EMPOWER.label()) || selfLabel.equals(WordKey.RECOIL.label()));
        boolean selfRecoil=selfState && selfLabel.equals(WordKey.RECOIL.label());
        // 附蚀 (2026-11-26): one attached target; pulse 0 commits B, the erode state owns the four intrinsic pulses.
        boolean attachedErode=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.ATTACH
                && plan.effects().get(0).word().label().equals(WordKey.ERODE.label());
        // 佑隐感标 (2026-11-26, all A): 附佑 one ally link state; 自身隐/自身感 one self state each, single component.
        boolean attachedGuard=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.ATTACH
                && selfLabel.equals(WordKey.GUARD_LINK.label());
        // 感's catalog default delivery is 自身脉冲 (SELF_PULSE), 隐's is 自身 (SELF); each is admitted only on its own.
        boolean selfStealth=plan.effects().size()==1
                && (plan.syntax().mainDelivery() == MainDelivery.SELF && selfLabel.equals(WordKey.CONCEAL.label())
                    || plan.syntax().mainDelivery() == MainDelivery.SELF_PULSE && selfLabel.equals(WordKey.SENSE.label()));
        // 屏 (2026-11-27, Q1=A): 前方定向 one world-fixed screen state, single IP component.
        boolean frontScreen=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.FRONT
                && selfLabel.equals(WordKey.SCREEN.label())
                && plan.effects().get(0).spatial().footprint()==ReworkSpatialPlan.Footprint.SCREEN;
        // 绕+屏 (2026-11-27, Q4=A): one orbiting screen state around the caster; its carriers share one IP pool.
        boolean orbitScreen=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.ORBIT
                && selfLabel.equals(WordKey.SCREEN.label())
                && plan.effects().get(0).spatial().footprint()==ReworkSpatialPlan.Footprint.SCREEN;
        // 影 (2026-11-27, Q3=A): 置影/附影 install one owner-bound decoy state, single lifetime component.
        boolean decoyState=plan.effects().size()==1 && selfLabel.equals(WordKey.DECOY.label())
                && (plan.syntax().mainDelivery() == MainDelivery.PLACE || plan.syntax().mainDelivery() == MainDelivery.ATTACH)
                && plan.effects().get(0).spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                && plan.effects().get(0).spatial().targetCapacity()==1 && plan.effects().get(0).spatial().branches()==1;
        // 置扩词 (2026-11-27, Q1=A): 置缚/置压 one-shot control snapshots (压 owns two components); 置蚀 pulse 0 buys the
        // whole table and each selected body's attached state owns the four intrinsic pulses, exactly like 附蚀.
        boolean placedControl=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.PLACE
                && (selfLabel.equals(WordKey.BIND.label()) || selfLabel.equals(WordKey.PRESS.label()));
        boolean placedErode=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.PLACE
                && selfLabel.equals(WordKey.ERODE.label());
        // 置护 / 置屏 / 置屏笼 (Q2=A/Q3=A): one anchored state each, single component (置缚笼 is a detached carrier).
        boolean placedState=plan.effects().size()==1 && plan.syntax().mainDelivery() == MainDelivery.PLACE
                && (selfLabel.equals(WordKey.WARD.label()) || selfLabel.equals(WordKey.SCREEN.label()));
        if (topology!=ReworkSchedule.Topology.ONCE && topology!=ReworkSchedule.Topology.CHANNEL
                && !(topology==ReworkSchedule.Topology.STATE_ONCE && (personalWard || attachedControl || placedControl || placedState || selfState || attachedGuard || selfStealth || frontScreen || orbitScreen || decoyState))
                && !(topology==ReworkSchedule.Topology.ERODE && (attachedErode || placedErode)))
            throw bad("Detached/state/contact consumers are not connected yet");
        for (var effect:plan.effects()) if (effect.stage()!=0 || effect.schedule().topology()!=topology
                || effect.schedule().anchor()!=ReworkSchedule.Anchor.CAST_COMMIT || effect.schedule().startOffsetTicks()!=0
                || !(attachedControl||placedControl?ReworkControl.components(effect):effect.output().components().size()==(selfRecoil?2:1)))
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
