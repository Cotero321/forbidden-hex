package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

/** Frozen per-effect v3.2 topology, not an executor. All times are bounded relative offsets.
 * The typed compiler supplies legal effects, stages, anchors and final state durations.
 * Root-plan validation merges slots by (stage, anchor, tick), then checks the union <=12;
 * two effects using the same channel table do not become 24 temporal slots.
 */
public final class ReworkSchedule {
    public static final int MAX_PULSES = 12, MAX_NODES = 64, MAX_PACKAGES = 6;
    public static final int MAX_DELAY_TICKS = 60, MAX_WINDOW_TICKS = 400, MAX_OFFSET_TICKS = 460;
    public enum Topology { ONCE, STATE_ONCE, ERODE, VORTEX, RAIN, CHANNEL, BURST, ECHO }
    public enum Anchor { CAST_COMMIT, FIRST_CONTACT, TRIGGER }
    public enum NodeKind { APPLY_PAYLOAD, RELEASE_CARRIER, CREATE_STATE }
    public enum PrimaryTiming { DELAY, SUSTAIN, TRIGGER, ECHO, BURST }

    public record Request(String effectId, Topology topology, Anchor anchor, int windowTicks,
                          boolean rampBound, int targetCapacity, int branchCount) {
        public Request {
            requireEffect(effectId);
            if (topology == null || anchor == null) throw invalid("Missing typed topology/anchor");
            if (targetCapacity < 1 || targetCapacity > 8 || branchCount < 1 || branchCount > 3)
                throw invalid("Target capacity must be 1..8 and branches 1..3");
            validateWindow(topology, windowTicks);
            if (topology == Topology.ERODE && !effectId.equals("forbidden_hex:word_erode"))
                throw invalid("ERODE is the intrinsic erode-state table");
            if (effectId.equals("forbidden_hex:word_erode") && (topology == Topology.BURST || topology == Topology.ECHO))
                throw invalid("Nested erode burst/echo anchors are unsupported in this version");
            if ((topology == Topology.CHANNEL || topology == Topology.BURST) && anchor != Anchor.CAST_COMMIT)
                throw invalid("Channel and burst emission clocks start at cast commit");
            int pulses = pulseCount(topology, windowTicks);
            if (pulses > MAX_PULSES) throw invalid("Schedule exceeds twelve pulses");
            if (rampBound && (!RAMP_EFFECTS.contains(effectId) || pulses < 3))
                throw invalid("Ramp needs a permitted HP effect and at least three planned pulses");
            if (pulses * targetCapacity * branchCount > MAX_NODES) throw invalid("Schedule exceeds 64 worst-case payload nodes");
        }
    }
    /** amountFactor is relative to one unweighted base B. For channel its sum is M, else 1.
     * withinPackageFactor divides only that already-purchased package; no future borrowing.
     * localWindowTicks ends at the next pulse/package/field boundary, never a fresh DOT lifetime.
     */
    public record Pulse(int index, int tickOffset, int packageIndex, ExactValue amountFactor,
                        ExactValue withinPackageFactor, int localWindowTicks, NodeKind kind) {
        public Pulse {
            if (index < 0 || index >= MAX_PULSES || packageIndex < 0 || packageIndex >= MAX_PACKAGES
                    || tickOffset < 0 || tickOffset > MAX_OFFSET_TICKS || localWindowTicks < 0
                    || localWindowTicks > MAX_WINDOW_TICKS || kind == null) throw invalid("Invalid bounded pulse");
            factor(amountFactor, ExactValue.of(2), "amountFactor");
            factor(withinPackageFactor, ExactValue.ONE, "withinPackageFactor");
        }
    }
    /** Payment and payload anchors are explicit and separate. Prepaid packages are CAST_COMMIT/0,
     * even when contact/trigger/delay decides when payload is consumed. Only channel has M packages.
     */
    public record PaymentPackage(int index, Anchor paymentAnchor, int startTickOffset,
                                 ExactValue effectCostFactor, boolean includeStructureFees,
                                 List<Integer> pulseIndices) {
        public PaymentPackage {
            if (index < 0 || index >= MAX_PACKAGES || paymentAnchor == null || startTickOffset < 0
                    || startTickOffset > MAX_OFFSET_TICKS || pulseIndices == null || pulseIndices.isEmpty()
                    || pulseIndices.size() > MAX_PULSES) throw invalid("Invalid payment package");
            factor(effectCostFactor, ExactValue.of(2), "effectCostFactor");
            Set<Integer> unique = new HashSet<>();
            for (Integer indexInTable : pulseIndices)
                if (indexInTable == null || indexInTable < 0 || indexInTable >= MAX_PULSES || !unique.add(indexInTable))
                    throw invalid("Invalid/duplicate package pulse index");
            pulseIndices = List.copyOf(pulseIndices);
        }
    }
    /** ONCE has window 0. BURST/ECHO window 20 includes the final event at offset 20;
     * it is a schedule span, not an exclusive carrier-expiry tick. Other topologies use their
     * declared allocation/state window, with every periodic pulse strictly before its end.
     */
    public record Schedule(String effectId, Topology topology, Anchor anchor, int startOffsetTicks,
                           int windowTicks, boolean rampBound, int targetCapacity, int branchCount,
                           List<Pulse> pulses, List<PaymentPackage> packages, int worstCaseNodes) {
        public Schedule {
            Request request = new Request(effectId, topology, anchor, windowTicks, rampBound, targetCapacity, branchCount);
            if (startOffsetTicks < 0 || startOffsetTicks > MAX_DELAY_TICKS || pulses == null || packages == null)
                throw invalid("Invalid schedule start/list");
            int count = pulseCount(topology, windowTicks);
            int packageCount = topology == Topology.CHANNEL ? windowTicks / 20 : 1;
            if (pulses.size() != count || packages.size() != packageCount
                    || worstCaseNodes != count * targetCapacity * branchCount) throw invalid("Inconsistent bounded schedule sizes");
            pulses = List.copyOf(pulses); packages = List.copyOf(packages);
            List<ExactValue> amounts = amounts(request);
            for (int j = 0; j < packageCount; j++) {
                PaymentPackage pack = packages.get(j);
                List<Integer> expectedIndices = new ArrayList<>();
                ExactValue packFactor = ExactValue.ZERO;
                for (int k = 0; k < count; k++) if (packageIndex(topology, k) == j) {
                    expectedIndices.add(k); packFactor = packFactor.add(amounts.get(k));
                }
                if (pack.index() != j || pack.paymentAnchor() != Anchor.CAST_COMMIT
                        || pack.startTickOffset() != (topology == Topology.CHANNEL ? startOffsetTicks + j * 20 : 0)
                        || !pack.effectCostFactor().equals(packFactor) || pack.includeStructureFees() != (j == 0)
                        || !pack.pulseIndices().equals(expectedIndices)) throw invalid("Inconsistent payment package table");
            }
            for (int k = 0; k < count; k++) {
                Pulse pulse = pulses.get(k); int j = packageIndex(topology, k);
                if (pulse.index() != k || pulse.packageIndex() != j
                        || pulse.tickOffset() != startOffsetTicks + tickOffset(topology, windowTicks, k)
                        || pulse.localWindowTicks() != localWindow(topology, windowTicks, k, count)
                        || pulse.kind() != nodeKind(topology) || !pulse.amountFactor().equals(amounts.get(k))
                        || !pulse.withinPackageFactor().equals(amounts.get(k).divide(packages.get(j).effectCostFactor())))
                    throw invalid("Inconsistent single pulse table");
            }
        }
        public int endTickOffset() { return startOffsetTicks + windowTicks; }
        public ExactValue totalAmountFactor() {
            ExactValue sum = ExactValue.ZERO;
            for (Pulse pulse : pulses) sum = sum.add(pulse.amountFactor());
            return sum;
        }
        public boolean suppressesIntrinsicErodeTable() {
            return effectId.equals("forbidden_hex:word_erode") && topology != Topology.ERODE;
        }
        public boolean connectedToWorldExecutor() { return false; }
    }
    private static final Set<String> RAMP_EFFECTS = Set.of("forbidden_hex:word_strike", "forbidden_hex:word_erode",
            "forbidden_hex:word_heal", "forbidden_hex:word_siphon");
    private ReworkSchedule() {}

    public static Schedule freeze(Request request) {
        if (request == null) throw invalid("Missing schedule request");
        return build(request, 0);
    }
    /** Shift one existing table only. Prepaid cost remains at cast commit; channel pay packets shift
     * with their pulses. This method grants no permission to combine conflicting primary timings.
     */
    public static Schedule shiftedBy(Schedule schedule, int delayTicks) {
        if (schedule == null || delayTicks < 0 || delayTicks > MAX_DELAY_TICKS
                || schedule.startOffsetTicks() + delayTicks > MAX_DELAY_TICKS) throw invalid("Delay exceeds sixty ticks");
        return build(new Request(schedule.effectId(), schedule.topology(), schedule.anchor(), schedule.windowTicks(),
                schedule.rampBound(), schedule.targetCapacity(), schedule.branchCount()), schedule.startOffsetTicks() + delayTicks);
    }
    public static void validatePrimaryTiming(List<PrimaryTiming> primaryTimings) {
        if (primaryTimings == null || primaryTimings.size() > 1) throw invalid("At most one primary timing is supported");
        for (PrimaryTiming timing : primaryTimings) if (timing == null) throw invalid("Missing primary timing");
    }
    /** Node budget is additive across effects/stages. Temporal-slot deduplication is separately
     * performed by the root compiler using its stage IDs; this method does not guess those IDs.
     */
    public static int combinedWorstCaseNodes(List<Schedule> schedules) {
        if (schedules == null || schedules.isEmpty() || schedules.size() > 2) throw invalid("Expected one or two effect schedules");
        int count = 0; Set<String> effects = new HashSet<>();
        for (Schedule schedule : schedules) {
            if (schedule == null || !effects.add(schedule.effectId())) throw invalid("Duplicate/null effect schedule");
            count += schedule.worstCaseNodes();
        }
        if (count > MAX_NODES) throw invalid("Combined effects exceed 64 nodes");
        return count;
    }
    private static Schedule build(Request request, int startOffset) {
        int count = pulseCount(request.topology(), request.windowTicks());
        int packageCount = request.topology() == Topology.CHANNEL ? request.windowTicks() / 20 : 1;
        List<ExactValue> amounts = amounts(request);
        List<PaymentPackage> packages = new ArrayList<>(packageCount);
        for (int j = 0; j < packageCount; j++) {
            List<Integer> indices = new ArrayList<>(); ExactValue cost = ExactValue.ZERO;
            for (int k = 0; k < count; k++) if (packageIndex(request.topology(), k) == j) {
                indices.add(k); cost = cost.add(amounts.get(k));
            }
            packages.add(new PaymentPackage(j, Anchor.CAST_COMMIT,
                    request.topology() == Topology.CHANNEL ? startOffset + j * 20 : 0, cost, j == 0, indices));
        }
        List<Pulse> pulses = new ArrayList<>(count);
        for (int k = 0; k < count; k++) {
            int j = packageIndex(request.topology(), k);
            pulses.add(new Pulse(k, startOffset + tickOffset(request.topology(), request.windowTicks(), k), j,
                    amounts.get(k), amounts.get(k).divide(packages.get(j).effectCostFactor()),
                    localWindow(request.topology(), request.windowTicks(), k, count), nodeKind(request.topology())));
        }
        return new Schedule(request.effectId(), request.topology(), request.anchor(), startOffset, request.windowTicks(),
                request.rampBound(), request.targetCapacity(), request.branchCount(), pulses, packages,
                count * request.targetCapacity() * request.branchCount());
    }
    private static List<ExactValue> amounts(Request request) {
        int count = pulseCount(request.topology(), request.windowTicks());
        List<ExactValue> envelope = request.rampBound() ? SpellReworkMath.rampFactors(count)
                : Collections.nCopies(count, ExactValue.ONE);
        long divisor = request.topology() == Topology.CHANNEL ? 2 : count;
        return envelope.stream().map(e -> e.divide(divisor)).toList();
    }
    private static int pulseCount(Topology topology, int window) {
        return switch (topology) {
            case ONCE, STATE_ONCE -> 1;
            case ERODE -> 4;
            case VORTEX, RAIN, CHANNEL -> window / 10;
            case BURST -> 3;
            case ECHO -> 2;
        };
    }
    private static int tickOffset(Topology topology, int window, int index) {
        return switch (topology) {
            case ONCE, STATE_ONCE -> 0;
            case ERODE -> index * (window / 4);
            case VORTEX, RAIN, CHANNEL, BURST -> index * 10;
            case ECHO -> index * 20;
        };
    }
    private static int localWindow(Topology topology, int window, int index, int count) {
        int next = index + 1 < count ? tickOffset(topology, window, index + 1) : window;
        return next - tickOffset(topology, window, index);
    }
    private static int packageIndex(Topology topology, int index) { return topology == Topology.CHANNEL ? index / 2 : 0; }
    private static NodeKind nodeKind(Topology topology) {
        return switch (topology) {
            case RAIN, BURST -> NodeKind.RELEASE_CARRIER;
            case STATE_ONCE -> NodeKind.CREATE_STATE;
            default -> NodeKind.APPLY_PAYLOAD;
        };
    }
    private static void validateWindow(Topology topology, int window) {
        boolean valid = switch (topology) {
            case ONCE -> window == 0;
            case STATE_ONCE -> window >= 1 && window <= MAX_WINDOW_TICKS;
            case ERODE -> window == 80 || window == 160;
            case VORTEX -> window == 40 || window == 80;
            case RAIN -> window == 60 || window == 120;
            case CHANNEL -> window >= 20 && window <= 200 && window % 20 == 0;
            case BURST, ECHO -> window == 20;
        };
        if (!valid) throw invalid("Unsupported explicit timing window");
    }
    private static void requireEffect(String id) {
        ReworkWordCatalog.Word effect = ReworkWordCatalog.byId(id);
        if (effect == null || !effect.effect()) throw invalid("Unknown formal v3.2 effect ID");
    }
    private static void factor(ExactValue value, ExactValue maximum, String name) {
        if (value == null || value.signum() <= 0 || value.compareTo(maximum) > 0
                || value.numerator().bitLength() > 256 || value.denominator().bitLength() > 256)
            throw invalid("Invalid bounded " + name);
    }
    private static IllegalArgumentException invalid(String message) { return new IllegalArgumentException(message); }
}
