package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

/** Bounded per-player cooldown state, using the caller's dimension-independent server tick.
 * Own this through the player's MagicState, never a static UUID map. Logout/hand/item changes
 * do not clear it. No world, NBT, input, payment, event deduplication or flow-session ownership
 * is implemented here. Ledger readiness alone cannot authorize another channel session.
 */
public final class ReworkCooldownLedger {
    /** Timing, shapes, inks, sources, parts and templates do not create additional families. */
    public enum DeliveryFamily { PROJECT, CHANNEL, ATTACH, PLACE, SWEEP, ORBIT, SELF, FRONT, SELF_PULSE }
    public enum GcdMode {
        NORMAL(6), QUICK(4);
        private final long ticks;
        GcdMode(long ticks) { this.ticks = ticks; }
        public long ticks() { return ticks; }
    }
    public static final int MAX_EFFECTS = 23;
    public static final int MAX_KEYS = MAX_EFFECTS * DeliveryFamily.values().length;
    public record Key(String effectId, DeliveryFamily deliveryFamily) {
        public Key {
            ReworkWordCatalog.Word effect = ReworkWordCatalog.byId(effectId);
            if (effect == null || !effect.effect()) throw invalid("Expected a formal v3.2 effect ID");
            if (deliveryFamily == null) throw invalid("Missing typed primary delivery family");
        }
    }
    public record Entry(Key key, long deadlineTick) {
        public Entry {
            if (key == null) throw invalid("Missing cooldown key");
            tick(deadlineTick, "deadlineTick");
        }
    }
    /** hasSharedLock distinguishes an absent lock from a valid deadline at tick zero. */
    public record Snapshot(List<Entry> entries, boolean hasSharedLock, long sharedLockDeadlineTick) {
        public Snapshot {
            if (entries == null || entries.size() > MAX_KEYS) throw invalid("Invalid cooldown entry count");
            tick(sharedLockDeadlineTick, "sharedLockDeadlineTick");
            if (!hasSharedLock && sharedLockDeadlineTick != 0) throw invalid("Absent lock must have zero stored deadline");
            for (Entry entry : entries) if (entry == null) throw invalid("Null cooldown entry");
            entries = List.copyOf(entries);
        }
    }
    /** Only these ledger locks are represented; session/resource/target checks remain external. */
    public record Readiness(boolean ready, long sharedLockRemainingTicks, Map<Key, Long> effectRemainingTicks) {
        public Readiness { effectRemainingTicks = Map.copyOf(effectRemainingTicks); }
    }
    /** Opaque, owner-bound one-use start ticket. Never persisted, copied or publicly constructed.
     * Deadline arithmetic is frozen at reserveStart; the owning transaction must finish promptly.
     */
    public static final class Reservation {
        private final ReworkCooldownLedger owner;
        private final Object mutationEpoch;
        private final List<Key> keys;
        private final long effectDeadlineTick, gcdDeadlineTick;
        private final boolean channel;

        private Reservation(ReworkCooldownLedger owner, Object mutationEpoch, List<Key> keys,
                            long effectDeadlineTick, long gcdDeadlineTick, boolean channel) {
            this.owner = owner;
            this.mutationEpoch = mutationEpoch;
            this.keys = keys;
            this.effectDeadlineTick = effectDeadlineTick;
            this.gcdDeadlineTick = gcdDeadlineTick;
            this.channel = channel;
        }
    }
    private final Map<Key, Long> deadlines = new HashMap<>();
    private boolean hasSharedLock;
    private long sharedLockDeadlineTick;
    /** Identity, not an incrementing revision: it cannot wrap and accidentally validate an old ticket. */
    private Object mutationEpoch = new Object();
    private long presentationRevision;
    private Reservation pending;

    /** Change detection for the open wheel only. Never used as a reservation or persisted. */
    public synchronized long presentationRevision() { return presentationRevision; }
    private void changed() {
        mutationEpoch = new Object();
        presentationRevision++;
    }

    public synchronized Readiness readiness(long nowTick, List<Key> effectKeys) {
        tick(nowTick, "nowTick");
        return readinessChecked(nowTick, selection(effectKeys));
    }
    /** Reserve readiness without writing any deadline. Returns null when any key/shared lock or
     * another pending transaction blocks the start. All arithmetic validates before holding a ticket.
     * For channel, duration is validated but no effect deadline starts until the explicit end call.
     */
    public synchronized Reservation reserveStart(long nowTick, List<Key> effectKeys,
                                                   long uniformEffectDurationTicks, GcdMode gcdMode, boolean channel) {
        tick(nowTick, "nowTick"); tick(uniformEffectDurationTicks, "uniformEffectDurationTicks");
        mode(gcdMode);
        List<Key> keys = selection(effectKeys);
        long effectDeadline = channel ? 0 : deadline(nowTick, uniformEffectDurationTicks);
        long gcdDeadline = deadline(nowTick, gcdMode.ticks());
        if (!readinessChecked(nowTick, keys).ready()) return null;
        Reservation reservation = new Reservation(this, mutationEpoch, keys, effectDeadline, gcdDeadline, channel);
        pending = reservation;
        return reservation;
    }
    public synchronized Reservation reserveShared(long nowTick, GcdMode gcdMode) {
        tick(nowTick, "nowTick");
        mode(gcdMode);
        if (!readinessChecked(nowTick, List.of()).ready()) return null;
        Reservation reservation = new Reservation(this, mutationEpoch, List.of(), 0,
                deadline(nowTick, gcdMode.ticks()), true);
        pending = reservation;
        return reservation;
    }
    /** Commit one owned ticket with no external callbacks. A stale ticket is consumed/released,
     * returns false and preserves every independent intervening CD write; no snapshot is restored.
     * A different ledger's ticket cannot consume this ledger's pending ticket or its owner's ticket.
     */
    public synchronized boolean commitReserved(Reservation reservation) {
        if (reservation == null || reservation.owner != this || pending != reservation) return false;
        pending = null;
        if (reservation.mutationEpoch != mutationEpoch) return false;
        if (!reservation.channel) extendEffectsChecked(reservation.keys, reservation.effectDeadlineTick);
        extendSharedChecked(reservation.gcdDeadlineTick);
        changed();
        return true;
    }
    /** Release only this ledger's currently pending ticket, without changing any deadline/epoch. */
    public synchronized boolean abortReservation(Reservation reservation) {
        if (reservation == null || reservation.owner != this || pending != reservation) return false;
        pending = null;
        return true;
    }
    /** Instant/released field: invoke at the first irreversible successful commit.
     * Checks GCD/recovery and every effect key before atomically writing one uniform effect CD.
     * Caller must perform authoritative session/payment/target checks before this operation.
     */
    public synchronized boolean tryCommitInstant(long nowTick, List<Key> effectKeys,
                                                  long uniformEffectDurationTicks, GcdMode gcdMode) {
        Reservation reservation = reserveStart(nowTick, effectKeys, uniformEffectDurationTicks, gcdMode, false);
        return reservation != null && commitReserved(reservation);
    }
    /** Channel: at the first irreversible paid commit, check all keys and set GCD only.
     * The external player session state MUST prevent concurrent/repeated channel starts.
     * No effect CD is started until recordChannelEndCooldown is explicitly called.
     */
    public synchronized boolean tryCommitChannelStart(long nowTick, List<Key> effectKeys, GcdMode gcdMode) {
        Reservation reservation = reserveStart(nowTick, effectKeys, 0, gcdMode, true);
        return reservation != null && commitReserved(reservation);
    }
    /** Invoke once when the owning committed channel ends; caller validates session identity.
     * Does not require readiness, reset GCD or shorten an already later effect deadline.
     * A repeated event with a later timestamp would extend CD, so event deduplication is external.
     */
    public synchronized void recordChannelEndCooldown(long nowTick, List<Key> effectKeys,
                                                       long uniformEffectDurationTicks) {
        tick(nowTick, "nowTick"); tick(uniformEffectDurationTicks, "uniformEffectDurationTicks");
        List<Key> keys = selection(effectKeys);
        extendEffectsChecked(keys, deadline(nowTick, uniformEffectDurationTicks));
        changed();
    }
    /** Preferred replay-safe end write: freeze one absolute deadline in the owning session.
     * Repeating the same keys/deadline is idempotent even when delivered at a later real tick.
     * This does not validate who owns the session or prevent replay with a forged later deadline.
     */
    public synchronized void recordChannelEndDeadline(List<Key> effectKeys, long frozenDeadlineTick) {
        tick(frozenDeadlineTick, "frozenDeadlineTick");
        List<Key> keys = selection(effectKeys);
        extendEffectsChecked(keys, frozenDeadlineTick);
        changed();
    }
    /** Paid charge/channel cancellation: at least six ticks; shares the GCD blocking deadline. */
    public synchronized void extendRecoveryLock(long nowTick, long durationTicks) {
        tick(nowTick, "nowTick");
        if (durationTicks < 6) throw invalid("Paid cancellation recovery must be at least six ticks");
        extendSharedChecked(deadline(nowTick, durationTicks));
        changed();
    }
    public synchronized Snapshot snapshot() {
        List<Entry> entries = deadlines.entrySet().stream().map(e -> new Entry(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing((Entry e) -> e.key().effectId())
                        .thenComparingInt(e -> e.key().deliveryFamily().ordinal())).toList();
        return new Snapshot(entries, hasSharedLock, sharedLockDeadlineTick);
    }
    /** Validates everything before replacing current state; failure leaves this ledger intact.
     * Stored absolute ticks are preserved exactly, with no logout/reload countdown adjustment.
     * A current ticket remains exclusive but becomes stale; only its own commit/abort releases it.
     * Snapshots contain no ticket, so a new ledger restored from them has no pending transaction.
     */
    public synchronized void restore(Snapshot snapshot) {
        if (snapshot == null) throw invalid("Missing cooldown snapshot");
        Map<Key, Long> restored = new HashMap<>();
        for (Entry entry : snapshot.entries()) {
            // Revalidate formal catalog membership rather than allowing an arbitrary persisted key.
            Key key = new Key(entry.key().effectId(), entry.key().deliveryFamily());
            if (restored.putIfAbsent(key, entry.deadlineTick()) != null) throw invalid("Duplicate cooldown key");
        }
        deadlines.clear(); deadlines.putAll(restored);
        hasSharedLock = snapshot.hasSharedLock(); sharedLockDeadlineTick = snapshot.sharedLockDeadlineTick();
        changed();
    }
    public static ReworkCooldownLedger fromSnapshot(Snapshot snapshot) {
        ReworkCooldownLedger ledger = new ReworkCooldownLedger();
        ledger.restore(snapshot);
        return ledger;
    }
    public boolean connectedToWorldExecutor() { return false; }

    private Readiness readinessChecked(long nowTick, List<Key> keys) {
        long sharedRemaining = hasSharedLock ? remaining(sharedLockDeadlineTick, nowTick) : 0;
        boolean ready = pending == null && sharedRemaining == 0;
        Map<Key, Long> remaining = new LinkedHashMap<>();
        for (Key key : keys) {
            Long deadline = deadlines.get(key);
            long ticks = deadline == null ? 0 : remaining(deadline, nowTick);
            remaining.put(key, ticks);
            if (ticks != 0) ready = false;
        }
        return new Readiness(ready, sharedRemaining, remaining);
    }
    private void extendEffectsChecked(List<Key> keys, long newDeadline) {
        // Legal Key's finite catalog x enum space bounds this map without dynamic strings.
        for (Key key : keys) deadlines.merge(key, newDeadline, Math::max);
    }
    private void extendSharedChecked(long newDeadline) {
        if (!hasSharedLock || newDeadline > sharedLockDeadlineTick) sharedLockDeadlineTick = newDeadline;
        hasSharedLock = true;
    }
    private static List<Key> selection(List<Key> effectKeys) {
        if (effectKeys == null || effectKeys.isEmpty() || effectKeys.size() > 2)
            throw invalid("A submission needs one or two effect keys");
        Set<String> effects = new HashSet<>();
        for (Key key : effectKeys) {
            if (key == null || !effects.add(key.effectId())) throw invalid("Duplicate/null effect selection");
        }
        return List.copyOf(effectKeys);
    }
    private static long remaining(long deadline, long now) { return deadline > now ? deadline - now : 0; }
    /** Reject unrepresentable durations instead of shortening their required cooldown. */
    private static long deadline(long now, long duration) {
        if (duration > Long.MAX_VALUE - now) throw invalid("Cooldown deadline exceeds nonnegative long range");
        return now + duration;
    }
    private static void tick(long value, String name) { if (value < 0) throw invalid(name + " must be nonnegative"); }
    private static void mode(GcdMode mode) { if (mode == null) throw invalid("Missing GCD mode"); }
    private static IllegalArgumentException invalid(String message) { return new IllegalArgumentException(message); }
}
