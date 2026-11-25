package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

import static com.example.akaishi.forbidden.magic.rework.ReworkCooldownLedger.*;

/** Pure bounded-state checks; event ordering, NBT and channel-session ownership are not tested. */
public final class ReworkCooldownLedgerSelfCheck {
    private ReworkCooldownLedgerSelfCheck() {}
    public static void run() {
        Key strike = key("strike", DeliveryFamily.PROJECT);
        Key mark = key("mark", DeliveryFamily.PROJECT);
        Key cleanse = key("cleanse", DeliveryFamily.PROJECT);
        List<Key> strikeOnly = List.of(strike), strikeMark = List.of(strike, mark), strikeCleanse = List.of(strike, cleanse);
        ReworkCooldownLedger ledger = new ReworkCooldownLedger();
        check(ledger.readiness(0, strikeOnly).ready(), "Tick zero is initially ready");
        check(!ledger.snapshot().hasSharedLock() && ledger.snapshot().sharedLockDeadlineTick() == 0, "Absent shared lock");
        check(ledger.tryCommitInstant(0, strikeOnly, 24, GcdMode.NORMAL), "Instant commit at tick zero");
        check(!ledger.readiness(6, strikeMark).ready() && !ledger.readiness(6, strikeCleanse).ready(), "Strike+mark/cleanse reuse strike key");
        Snapshot before = ledger.snapshot();
        check(!ledger.tryCommitInstant(6, strikeMark, 100, GcdMode.NORMAL), "Mixed commit rejected as a whole");
        check(ledger.snapshot().equals(before), "Blocked mixed commit mutates neither fresh key nor GCD");
        check(ledger.readiness(24, strikeOnly).ready(), "Exact deadline ready");
        check(ledger.tryCommitInstant(24, strikeCleanse, 40, GcdMode.NORMAL), "Valid mixed commit");
        check(ledger.readiness(30, strikeCleanse).effectRemainingTicks().values().stream().allMatch(v -> v == 34), "Uniform CD on both effect keys");
        check(!ledger.readiness(63, strikeOnly).ready() && ledger.readiness(64, strikeOnly).ready(), "One tick before and at deadline");

        Key selfStrike = key("strike", DeliveryFamily.SELF);
        check(ledger.readiness(30, List.of(selfStrike)).ready(), "Different explicit delivery family independent after GCD");
        check(ledger.tryCommitInstant(30, List.of(selfStrike), 10, GcdMode.QUICK), "Self-family commit");
        check(!ledger.readiness(33, List.of(mark)).ready() && ledger.readiness(34, List.of(mark)).ready(), "Quick GCD4 shared across unrelated effect families");
        check(!ledger.readiness(34, strikeOnly).ready(), "New family cannot erase old family CD");

        ReworkCooldownLedger extended = new ReworkCooldownLedger();
        extended.recordChannelEndCooldown(0, strikeMark, 100);
        extended.recordChannelEndCooldown(10, strikeMark, 5);
        check(extended.readiness(20, strikeMark).effectRemainingTicks().values().stream().allMatch(v -> v == 80), "Shorter item CD cannot shorten existing deadlines");
        extended.recordChannelEndCooldown(20, strikeMark, 120);
        check(extended.readiness(30, strikeMark).effectRemainingTicks().values().stream().allMatch(v -> v == 110), "Later CD extends both keys uniformly");
        extended.extendRecoveryLock(1, 40);
        extended.extendRecoveryLock(2, 6);
        check(extended.readiness(10, List.of(cleanse)).sharedLockRemainingTicks() == 31, "Shared recovery max cannot shorten");

        ReworkCooldownLedger channel = new ReworkCooldownLedger();
        Key channelStrike = key("strike", DeliveryFamily.CHANNEL);
        List<Key> channelKeys = List.of(channelStrike);
        check(channel.tryCommitChannelStart(0, channelKeys, GcdMode.NORMAL), "Channel first irreversible commit");
        check(channel.snapshot().entries().isEmpty(), "Channel start sets no effect CD");
        check(!channel.readiness(5, channelKeys).ready() && channel.readiness(6, channelKeys).ready(), "Ledger alone does not own flow-session lock");
        channel.recordChannelEndCooldown(60, channelKeys, 24);
        check(!channel.readiness(83, channelKeys).ready() && channel.readiness(84, channelKeys).ready(), "Effect CD starts at channel end");
        Snapshot ended = channel.snapshot();
        channel.recordChannelEndDeadline(channelKeys, 84);
        channel.recordChannelEndDeadline(channelKeys, 84);
        check(channel.snapshot().equals(ended), "Frozen absolute end deadline replay is idempotent");
        channel.extendRecoveryLock(61, 6);
        check(channel.readiness(66, List.of(cleanse)).sharedLockRemainingTicks() == 1, "Paid cancellation recovery");
        check(channel.readiness(67, List.of(cleanse)).ready(), "Recovery expires exactly at deadline");

        Snapshot saved = extended.snapshot();
        ReworkCooldownLedger loaded = fromSnapshot(saved);
        check(loaded.snapshot().equals(saved), "Save/load preserves all absolute deadlines");
        check(loaded.readiness(35, strikeMark).equals(extended.readiness(35, strikeMark)), "Mid-cooldown restore retains readiness");
        check(!loaded.readiness(100, strikeMark).ready() && loaded.readiness(140, strikeMark).ready(), "No login reset or alternate dimension clock");
        Snapshot withZero = new Snapshot(List.of(new Entry(strike, 0)), true, 0);
        ReworkCooldownLedger zero = fromSnapshot(withZero);
        check(zero.snapshot().equals(withZero) && zero.readiness(0, strikeOnly).ready(), "Zero deadlines preserved without sentinel confusion");

        ReworkCooldownLedger edge = new ReworkCooldownLedger();
        Snapshot edgeBefore = edge.snapshot();
        rejects(() -> edge.tryCommitInstant(Long.MAX_VALUE - 2, strikeMark, 10, GcdMode.NORMAL), "Effect deadline overflow rejected");
        check(edge.snapshot().equals(edgeBefore), "Effect overflow leaves ledger untouched");
        rejects(() -> edge.tryCommitInstant(Long.MAX_VALUE - 2, strikeMark, 1, GcdMode.NORMAL), "GCD overflow despite representable effect deadline");
        check(edge.snapshot().equals(edgeBefore), "GCD overflow cannot leave a partial effect write");
        rejects(() -> edge.tryCommitChannelStart(Long.MAX_VALUE - 2, channelKeys, GcdMode.QUICK), "Channel GCD overflow rejected");
        check(edge.snapshot().equals(edgeBefore), "Channel overflow leaves ledger untouched");
        rejects(() -> edge.extendRecoveryLock(Long.MAX_VALUE - 2, 6), "Recovery overflow rejected");
        check(edge.snapshot().equals(edgeBefore), "Recovery overflow leaves ledger untouched");
        rejects(() -> edge.recordChannelEndCooldown(Long.MAX_VALUE - 2, channelKeys, 10), "Channel end duration overflow rejected");
        check(edge.snapshot().equals(edgeBefore), "Channel end overflow leaves ledger untouched");
        rejects(() -> edge.tryCommitInstant(Long.MAX_VALUE, strikeOnly, 0, GcdMode.NORMAL), "No zero-length normal GCD at max tick");
        rejects(() -> edge.tryCommitInstant(Long.MAX_VALUE, strikeOnly, 0, GcdMode.QUICK), "No zero-length quick GCD at max tick");
        check(edge.snapshot().equals(edgeBefore), "Repeated max-tick commits cannot mutate state");
        check(edge.tryCommitInstant(Long.MAX_VALUE - 6, strikeMark, 6, GcdMode.NORMAL), "Exactly representable max deadline accepted");
        check(edge.snapshot().entries().stream().allMatch(e -> e.deadlineTick() == Long.MAX_VALUE)
                && edge.snapshot().sharedLockDeadlineTick() == Long.MAX_VALUE, "Exact final deadline retains full duration");
        check(!edge.readiness(Long.MAX_VALUE - 1, strikeOnly).ready() && edge.readiness(Long.MAX_VALUE, strikeOnly).ready(), "Exact boundary expires at max tick");
        edge.recordChannelEndDeadline(channelKeys, Long.MAX_VALUE);
        check(!edge.readiness(Long.MAX_VALUE - 1, channelKeys).ready() && edge.readiness(Long.MAX_VALUE, channelKeys).ready(), "Absolute max deadline remains legal");
        ReworkCooldownLedger noDuration = new ReworkCooldownLedger();
        check(noDuration.tryCommitInstant(0, strikeOnly, 0, GcdMode.NORMAL), "Nonnegative zero duration is legal ledger input");
        check(noDuration.snapshot().entries().get(0).deadlineTick() == 0 && !noDuration.readiness(0, strikeOnly).ready(), "Zero effect CD still has GCD");

        ReworkCooldownLedger full = new ReworkCooldownLedger();
        int count = 0;
        for (ReworkWordCatalog.Word word : ReworkWordCatalog.all()) if (word.effect()) {
            for (DeliveryFamily delivery : DeliveryFamily.values()) {
                full.recordChannelEndCooldown(0, List.of(new Key(word.id(), delivery)), 1);
                count++;
            }
        }
        check(count == 207 && count == MAX_KEYS && full.snapshot().entries().size() == MAX_KEYS, "Finite 23x9 key space");
        check(fromSnapshot(full.snapshot()).snapshot().equals(full.snapshot()), "Full bounded round trip");
        rejects(() -> new Key("forbidden_hex:word_project", DeliveryFamily.PROJECT), "Not an effect");
        rejects(() -> new Key("forbidden_hex:word_old_unlock", DeliveryFamily.PROJECT), "Unknown effect");
        rejects(() -> new Key("forbidden_hex:word_strike:life:ju", DeliveryFamily.PROJECT), "Source/ink cannot extend a key");
        rejects(() -> new Key("word_strike", DeliveryFamily.PROJECT), "Formal effect ID required");
        rejects(() -> new Key(strike.effectId(), null), "Typed delivery required");
        rejects(() -> new Entry(strike, -1), "Negative saved deadline");
        rejects(() -> new Snapshot(Collections.nCopies(MAX_KEYS + 1, new Entry(strike, 1)), false, 0), "Oversized saved list");
        rejects(() -> new Snapshot(List.of(), false, 1), "Absent shared lock with nonzero deadline");
        rejects(() -> ledger.readiness(-1, strikeOnly), "Negative current tick");
        rejects(() -> ledger.readiness(0, List.of()), "Empty submission");
        rejects(() -> ledger.readiness(0, List.of(strike, mark, cleanse)), "Too many effects");
        rejects(() -> ledger.readiness(0, List.of(strike, strike)), "Duplicate effect key");
        rejects(() -> ledger.readiness(0, List.of(strike, selfStrike)), "One effect cannot occupy multiple selected families");
        rejects(() -> ledger.tryCommitInstant(0, strikeOnly, -1, GcdMode.NORMAL), "Negative effect duration");
        rejects(() -> ledger.tryCommitInstant(0, strikeOnly, 1, null), "Missing GCD mode");
        rejects(() -> ledger.extendRecoveryLock(0, 5), "Paid recovery minimum six ticks");
        Snapshot unchanged = ledger.snapshot();
        rejects(() -> ledger.restore(new Snapshot(List.of(new Entry(strike, 1), new Entry(strike, 2)), false, 0)), "Duplicate persisted keys");
        check(ledger.snapshot().equals(unchanged), "Invalid restore is atomic");
        rejects(() -> ledger.recordChannelEndCooldown(0, List.of(strike, strike), 100), "Invalid end selection rejected before writes");
        check(ledger.snapshot().equals(unchanged), "Invalid end leaves all state intact");
        checkReservations(strikeOnly, strikeMark, List.of(cleanse), channelKeys);
        check(!ledger.connectedToWorldExecutor(), "No connected executor claim");
    }
    private static void checkReservations(List<Key> strikeOnly, List<Key> strikeMark,
                                          List<Key> unrelated, List<Key> channelKeys) {
        ReworkCooldownLedger reserved = new ReworkCooldownLedger();
        Snapshot empty = reserved.snapshot();
        Reservation instant = reserved.reserveStart(10, strikeMark, 24, GcdMode.NORMAL, false);
        check(instant != null && reserved.snapshot().equals(empty), "Reservation freezes without writing deadlines");
        Readiness pending = reserved.readiness(10, unrelated);
        check(!pending.ready() && pending.sharedLockRemainingTicks() == 0
                && pending.effectRemainingTicks().values().stream().allMatch(v -> v == 0), "Pending blocks unrelated readiness without inventing cooldown");
        check(reserved.reserveStart(10, unrelated, 1, GcdMode.NORMAL, false) == null, "Only one pending reservation");
        check(!reserved.tryCommitInstant(10, unrelated, 1, GcdMode.NORMAL)
                && !reserved.tryCommitChannelStart(10, channelKeys, GcdMode.NORMAL), "Legacy commit paths cannot bypass a pending ticket");
        check(reserved.snapshot().equals(empty), "Blocked starts do not mutate deadlines");
        check(reserved.commitReserved(instant), "Owned instant reservation commits");
        Snapshot committed = reserved.snapshot();
        check(committed.entries().size() == 2 && committed.entries().stream().allMatch(e -> e.deadlineTick() == 34)
                && committed.hasSharedLock() && committed.sharedLockDeadlineTick() == 16, "Commit uses frozen uniform effect and GCD deadlines");
        check(!reserved.commitReserved(instant) && !reserved.abortReservation(instant)
                && reserved.snapshot().equals(committed), "Consumed ticket cannot commit or abort again");
        Reservation later = reserved.reserveStart(34, strikeOnly, 8, GcdMode.QUICK, false);
        check(later != null && !reserved.abortReservation(instant) && !reserved.commitReserved(instant), "Old ticket cannot consume a newer pending ticket");
        check(!reserved.readiness(34, unrelated).ready() && reserved.commitReserved(later), "New ticket survives old-ticket attempts");
        check(reserved.snapshot().sharedLockDeadlineTick() == 38, "New ticket freezes quick GCD");

        ReworkCooldownLedger channel = new ReworkCooldownLedger();
        Reservation channelStart = channel.reserveStart(1, channelKeys, Long.MAX_VALUE, GcdMode.QUICK, true);
        check(channelStart != null && channel.snapshot().equals(empty), "Channel reservation does not write an effect deadline");
        check(channel.commitReserved(channelStart) && channel.snapshot().entries().isEmpty()
                && channel.snapshot().sharedLockDeadlineTick() == 5, "Channel commit writes only frozen GCD; unused effect duration is not added");
        ReworkCooldownLedger aborted = new ReworkCooldownLedger();
        Reservation discarded = aborted.reserveStart(5, strikeMark, 20, GcdMode.NORMAL, false);
        check(aborted.abortReservation(discarded) && aborted.snapshot().equals(empty), "Abort writes no deadline");
        check(!aborted.abortReservation(discarded) && !aborted.commitReserved(discarded)
                && aborted.readiness(5, strikeOnly).ready(), "Abort consumes ticket and restores readiness");
        Reservation retry = aborted.reserveStart(5, strikeOnly, 20, GcdMode.NORMAL, false);
        check(retry != null && aborted.commitReserved(retry), "An aborted start can be retried");

        ReworkCooldownLedger ownerA = new ReworkCooldownLedger(), ownerB = new ReworkCooldownLedger();
        Reservation ticketA = ownerA.reserveStart(0, strikeOnly, 10, GcdMode.NORMAL, false);
        Reservation ticketB = ownerB.reserveStart(0, unrelated, 20, GcdMode.NORMAL, false);
        check(!ownerA.commitReserved(ticketB) && !ownerA.abortReservation(ticketB)
                && !ownerB.commitReserved(ticketA) && !ownerB.abortReservation(ticketA), "Cross-ledger tickets rejected");
        check(!ownerA.commitReserved(null) && !ownerA.abortReservation(null), "Null ticket rejected");
        check(ownerA.snapshot().equals(empty) && ownerB.snapshot().equals(empty)
                && !ownerA.readiness(0, unrelated).ready() && !ownerB.readiness(0, strikeOnly).ready(), "Foreign attempts preserve both pending tickets");
        check(ownerA.commitReserved(ticketA) && ownerB.commitReserved(ticketB), "Each owner retains its valid ticket");

        ReworkCooldownLedger recovery = new ReworkCooldownLedger();
        Reservation recoveryTicket = recovery.reserveStart(0, strikeOnly, 30, GcdMode.NORMAL, false);
        recovery.extendRecoveryLock(1, 40);
        Snapshot independentRecovery = recovery.snapshot();
        check(!recovery.commitReserved(recoveryTicket) && recovery.snapshot().equals(independentRecovery), "Independent recovery invalidates ticket without rollback");
        check(recovery.readiness(10, unrelated).sharedLockRemainingTicks() == 31
                && recovery.readiness(41, strikeOnly).ready(), "Stale commit releases its pending ticket and preserves recovery");

        ReworkCooldownLedger absoluteEnd = new ReworkCooldownLedger();
        Reservation absoluteTicket = absoluteEnd.reserveStart(0, strikeOnly, 30, GcdMode.NORMAL, false);
        absoluteEnd.recordChannelEndDeadline(unrelated, 90);
        Snapshot independentEnd = absoluteEnd.snapshot();
        check(!absoluteEnd.commitReserved(absoluteTicket) && absoluteEnd.snapshot().equals(independentEnd)
                && absoluteEnd.readiness(0, strikeOnly).ready(), "Independent absolute end write survives stale commit");
        ReworkCooldownLedger relativeEnd = new ReworkCooldownLedger();
        Reservation relativeTicket = relativeEnd.reserveStart(0, strikeOnly, 30, GcdMode.NORMAL, false);
        relativeEnd.recordChannelEndCooldown(2, unrelated, 80);
        Snapshot independentRelative = relativeEnd.snapshot();
        check(!relativeEnd.commitReserved(relativeTicket) && relativeEnd.snapshot().equals(independentRelative)
                && relativeEnd.readiness(0, strikeOnly).ready(), "Independent relative end write invalidates ticket without rollback");

        ReworkCooldownLedger restored = new ReworkCooldownLedger();
        Reservation restoreTicket = restored.reserveStart(0, strikeOnly, 30, GcdMode.NORMAL, false);
        Snapshot replacement = new Snapshot(List.of(new Entry(unrelated.get(0), 70)), true, 12);
        restored.restore(replacement);
        check(!restored.readiness(100, strikeOnly).ready(), "Restore retains exclusivity until stale ticket is released");
        check(!restored.commitReserved(restoreTicket) && restored.snapshot().equals(replacement)
                && restored.readiness(100, strikeOnly).ready(), "Restore invalidates ticket and retains replacement state");
        ReworkCooldownLedger identicalRestore = new ReworkCooldownLedger();
        Reservation identicalTicket = identicalRestore.reserveStart(0, strikeOnly, 30, GcdMode.NORMAL, false);
        identicalRestore.restore(identicalRestore.snapshot());
        check(!identicalRestore.commitReserved(identicalTicket)
                && identicalRestore.readiness(0, strikeOnly).ready(), "Even identical restore is a mutation boundary");
        ReworkCooldownLedger original = new ReworkCooldownLedger();
        Reservation originalTicket = original.reserveStart(0, strikeOnly, 30, GcdMode.NORMAL, false);
        ReworkCooldownLedger copied = fromSnapshot(original.snapshot());
        check(copied.readiness(0, strikeOnly).ready() && !original.readiness(0, strikeOnly).ready(), "Snapshot excludes pending ticket");
        check(!copied.commitReserved(originalTicket) && !copied.abortReservation(originalTicket)
                && original.abortReservation(originalTicket), "Snapshot clone cannot consume original ticket");

        ReworkCooldownLedger noChange = new ReworkCooldownLedger();
        noChange.recordChannelEndDeadline(unrelated, 100);
        Reservation noChangeTicket = noChange.reserveStart(0, strikeOnly, 30, GcdMode.NORMAL, false);
        Snapshot sameDeadlines = noChange.snapshot();
        noChange.recordChannelEndDeadline(unrelated, 10);
        check(noChange.snapshot().equals(sameDeadlines) && !noChange.commitReserved(noChangeTicket)
                && noChange.readiness(0, strikeOnly).ready(), "Successful max-no-change write still invalidates ticket");

        ReworkCooldownLedger invalid = new ReworkCooldownLedger();
        Reservation validTicket = invalid.reserveStart(0, strikeOnly, 30, GcdMode.NORMAL, false);
        rejects(() -> invalid.extendRecoveryLock(0, 5), "Invalid recovery while reserved");
        rejects(() -> invalid.recordChannelEndCooldown(Long.MAX_VALUE - 2, unrelated, 10), "Invalid end overflow while reserved");
        rejects(() -> invalid.recordChannelEndDeadline(List.of(strikeOnly.get(0), strikeOnly.get(0)), 10), "Invalid absolute end while reserved");
        rejects(() -> invalid.restore(new Snapshot(List.of(new Entry(strikeOnly.get(0), 1),
                new Entry(strikeOnly.get(0), 2)), false, 0)), "Invalid restore while reserved");
        check(invalid.snapshot().equals(empty) && invalid.commitReserved(validTicket), "Failed mutations leave ticket valid and state unchanged");

        ReworkCooldownLedger overflow = new ReworkCooldownLedger();
        rejects(() -> overflow.reserveStart(Long.MAX_VALUE - 2, strikeMark, 10, GcdMode.NORMAL, false), "Reserved effect deadline overflow rejected");
        rejects(() -> overflow.reserveStart(Long.MAX_VALUE - 2, strikeMark, 1, GcdMode.NORMAL, false), "Reserved GCD overflow rejected before holding ticket");
        rejects(() -> overflow.reserveStart(Long.MAX_VALUE - 2, channelKeys, 0, GcdMode.QUICK, true), "Reserved channel GCD overflow rejected");
        check(overflow.snapshot().equals(empty) && overflow.readiness(0, strikeOnly).ready(), "Overflow never strands a pending ticket");
        Reservation afterOverflow = overflow.reserveStart(0, strikeOnly, 10, GcdMode.NORMAL, false);
        check(afterOverflow != null && overflow.commitReserved(afterOverflow), "Normal reservation works after rejected overflows");
    }
    public static void main(String[] args) {
        run();
        System.out.println("ReworkCooldownLedgerSelfCheck passed (ledger only; NBT/session/event integration not checked)");
    }
    private static Key key(String effect, DeliveryFamily delivery) { return new Key("forbidden_hex:word_" + effect, delivery); }
    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException("[ReworkCooldownLedger] " + message);
    }
    private static void rejects(Runnable action, String message) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new IllegalStateException("[ReworkCooldownLedger] Invalid input accepted: " + message);
    }
}
