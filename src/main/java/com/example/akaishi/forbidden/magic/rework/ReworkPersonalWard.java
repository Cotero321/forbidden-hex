package com.example.akaishi.forbidden.magic.rework;

import java.util.Objects;
import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;

/** One transient personal absorption pool, independent of native absorption hearts and cast lifetime.
 * No periodic refill, serialized resurrection, global player map or external callback.
 * A bounded, drain-once journal describes completed mutations for optional presentation.
 */
public final class ReworkPersonalWard {
    public enum End { NONE, EXHAUSTED, EXPIRED, CLEARED }
    public enum Change { CREATED, HIT, ENDED }
    public record Transition(Change change, Snapshot state, ExactValue absorbed, long tick) {}
    public record Snapshot(long revision, long castIntent, long startedTick, long expiresTick,
                           ExactValue initial, ExactValue remaining, End end) {
        public boolean active() { return end==End.NONE && remaining.signum()>0; }
    }
    private long revision, castIntent, started, expires;
    private ExactValue initial=ExactValue.ZERO, remaining=ExactValue.ZERO;
    private End end=End.CLEARED;
    private final UUID visualIdentity=UUID.randomUUID();
    private final ArrayDeque<Transition> transitions=new ArrayDeque<>();

    public UUID visualIdentity() { return visualIdentity; }
    /** No implicit expiry: callers inspecting a mutation must not mutate it again. */
    public Snapshot peek() { return new Snapshot(revision,castIntent,started,expires,initial,remaining,end); }
    public List<Transition> drainVisualTransitions() {
        var result=List.copyOf(transitions);transitions.clear();return result;
    }
    private void changed(Change change,ExactValue absorbed,long tick) {
        if (transitions.size()>=32) transitions.removeFirst();
        transitions.addLast(new Transition(change,peek(),absorbed,tick));
    }

    public Snapshot snapshot(long now) {
        expire(now);
        return peek();
    }
    /** Already-paid budget. Equal/weaker replacements do not refresh the original deadline. */
    public boolean install(long intent, ExactValue capacity, int durationTicks, long now) {
        Objects.requireNonNull(capacity);
        if (intent<0 || capacity.signum()<=0 || durationTicks<1 || durationTicks>200
                || now<0 || now>Long.MAX_VALUE-durationTicks)
            throw new IllegalArgumentException("Invalid finite personal ward");
        expire(now);
        if (end==End.NONE && capacity.compareTo(remaining)<=0) return false;
        castIntent=intent;initial=capacity;remaining=capacity;started=now;expires=now+durationTicks;
        end=End.NONE;revision++;
        changed(Change.CREATED,ExactValue.ZERO,now);
        return true;
    }
    /** Input is AFTER all native mitigation, native absorption and LivingDamage subscribers.
     * Round residual damage UP, so actual binary32 reduction never exceeds the exact remainder.
     * Only that actual reduction is consumed; sub-ULP dust stays until expiry, never grants free HP.
     */
    public float absorb(float damage, long now) {
        if (!Float.isFinite(damage) || damage<=0) return damage;
        expire(now);
        if (end!=End.NONE) return damage;
        ExactValue incoming=ReworkWorldAmounts.binary(damage);
        ExactValue residual=incoming.subtract(remaining.min(incoming));
        float result=ReworkWorldAmounts.hp(residual);
        if (ReworkWorldAmounts.binary(result).compareTo(residual)<0) result=Math.nextUp(result);
        ExactValue used=incoming.subtract(ReworkWorldAmounts.binary(result));
        if (used.signum()>0) {
            remaining=remaining.subtract(used);revision++;
            if (remaining.signum()==0) end=End.EXHAUSTED;
            changed(Change.HIT,used,now);
        }
        return result;
    }
    public void expire(long now) {
        if (now<0) throw new IllegalArgumentException("Negative ward clock");
        if (end==End.NONE && now>=expires) {
            remaining=ExactValue.ZERO;end=End.EXPIRED;revision++;changed(Change.ENDED,ExactValue.ZERO,now);
        }
    }
    public void clear() {
        if (end==End.CLEARED) return;
        remaining=ExactValue.ZERO;end=End.CLEARED;revision++;
        changed(Change.ENDED,ExactValue.ZERO,-1);
    }
}
