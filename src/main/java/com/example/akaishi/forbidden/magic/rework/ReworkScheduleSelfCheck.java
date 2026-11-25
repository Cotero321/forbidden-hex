package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

import static com.example.akaishi.forbidden.magic.rework.ReworkSchedule.*;

/** Frozen topology only: no scheduler ticks, world effects, payment, contact or trigger is run. */
public final class ReworkScheduleSelfCheck {
    private ReworkScheduleSelfCheck() {}
    public static void run() {
        Schedule once = table("strike", Topology.ONCE, Anchor.FIRST_CONTACT, 0, false, 1, 1);
        check(ticks(once).equals(List.of(0)) && once.totalAmountFactor().equals(ExactValue.ONE), "One contact payload");
        check(once.packages().get(0).paymentAnchor() == Anchor.CAST_COMMIT
                && once.packages().get(0).startTickOffset() == 0, "Contact does not defer payment");
        Schedule state = table("ward", Topology.STATE_ONCE, Anchor.CAST_COMMIT, 160, false, 1, 1);
        check(state.pulses().size() == 1 && state.pulses().get(0).kind() == NodeKind.CREATE_STATE
                && state.pulses().get(0).localWindowTicks() == 160 && state.worstCaseNodes() == 1,
                "Sustained state creates once, never refills every tick");
        Schedule dot = table("erode", Topology.ERODE, Anchor.FIRST_CONTACT, 80, false, 1, 1);
        check(ticks(dot).equals(List.of(0, 20, 40, 60)) && dot.pulses().stream().allMatch(p -> p.amountFactor().equals(ExactValue.of(1, 4))
                && p.localWindowTicks() == 20), "Erode four quarter allocations across eighty ticks");
        Schedule sustainedDot = table("erode", Topology.ERODE, Anchor.FIRST_CONTACT, 160, false, 1, 1);
        check(ticks(sustainedDot).equals(List.of(0, 40, 80, 120)) && sustainedDot.pulses().size() == 4
                && sustainedDot.totalAmountFactor().equals(ExactValue.ONE), "Sustained intrinsic erode retains four opportunities");
        Schedule vortex = table("erode", Topology.VORTEX, Anchor.CAST_COMMIT, 40, false, 4, 1);
        check(ticks(vortex).equals(List.of(0, 10, 20, 30)) && vortex.suppressesIntrinsicErodeTable()
                && vortex.worstCaseNodes() == 16, "Vortex erode uses one field table, not 4x4 DOTs");
        Schedule vortexSustain = table("erode", Topology.VORTEX, Anchor.CAST_COMMIT, 80, false, 8, 1);
        check(vortexSustain.pulses().size() == 8 && vortexSustain.worstCaseNodes() == 64
                && vortexSustain.totalAmountFactor().equals(ExactValue.ONE), "Explicit eight-pulse sustained vortex remains one budget");
        Schedule rain = table("heal", Topology.RAIN, Anchor.CAST_COMMIT, 60, false, 1, 1);
        check(ticks(rain).equals(List.of(0, 10, 20, 30, 40, 50)) && rain.pulses().stream().allMatch(p -> p.kind() == NodeKind.RELEASE_CARRIER
                && p.amountFactor().equals(ExactValue.of(1, 6))), "Rain releases six fractions; arrival is not invented");
        Schedule rainSustain = table("heal", Topology.RAIN, Anchor.CAST_COMMIT, 120, false, 1, 1);
        check(rainSustain.pulses().size() == 12 && rainSustain.totalAmountFactor().equals(ExactValue.ONE), "Rain sustain shares original total across twelve releases");
        Schedule burst = table("strike", Topology.BURST, Anchor.CAST_COMMIT, 20, false, 1, 1);
        check(ticks(burst).equals(List.of(0, 10, 20)) && burst.pulses().stream().allMatch(p -> p.kind() == NodeKind.RELEASE_CARRIER
                && p.amountFactor().equals(ExactValue.of(1, 3))), "Burst emits at 0/10/20 and shares B thirds");
        Schedule echo = table("blast", Topology.ECHO, Anchor.FIRST_CONTACT, 20, false, 1, 1);
        check(ticks(echo).equals(List.of(0, 20)) && echo.pulses().stream().allMatch(p -> p.amountFactor().equals(ExactValue.of(1, 2))),
                "Echo uses same first-contact anchor, not another full budget");
        Schedule erodeFlow = table("erode", Topology.CHANNEL, Anchor.CAST_COMMIT, 60, false, 1, 1);
        check(erodeFlow.pulses().size() == 6 && erodeFlow.packages().size() == 3 && erodeFlow.suppressesIntrinsicErodeTable(),
                "Channel erode suppresses separate eighty-tick DOT table");
        check(erodeFlow.pulses().stream().allMatch(p -> p.localWindowTicks() == 10 && p.amountFactor().equals(ExactValue.of(1, 2))),
                "Flow local windows stop at next pulse/package boundary");

        Schedule rampFlow = table("strike", Topology.CHANNEL, Anchor.CAST_COMMIT, 120, true, 1, 1);
        List<ExactValue> envelope = SpellReworkMath.rampFactors(12);
        List<SpellReworkMath.FlowPackage> expectedPackages = SpellReworkMath.flowRampPackages(6);
        check(rampFlow.totalAmountFactor().equals(ExactValue.of(6)), "Six paid packets buy six B in total");
        for (int k = 0; k < 12; k++) check(rampFlow.pulses().get(k).amountFactor().equals(envelope.get(k).divide(2)), "One global envelope, no per-packet restart");
        for (int j = 0; j < 6; j++) {
            PaymentPackage pack = rampFlow.packages().get(j);
            check(pack.index() == j && pack.startTickOffset() == j * 20 && pack.paymentAnchor() == Anchor.CAST_COMMIT
                    && pack.includeStructureFees() == (j == 0) && pack.effectCostFactor().equals(expectedPackages.get(j).effectFactor()),
                    "Packet factors/payment offsets/first-only structure fee");
            ExactValue sum = ExactValue.ZERO, within = ExactValue.ZERO;
            for (int k : pack.pulseIndices()) {
                Pulse pulse = rampFlow.pulses().get(k); sum = sum.add(pulse.amountFactor()); within = within.add(pulse.withinPackageFactor());
                check(pulse.withinPackageFactor().multiply(pack.effectCostFactor()).equals(pulse.amountFactor()), "Packet fraction conserves purchased amount");
            }
            check(sum.equals(pack.effectCostFactor()) && within.equals(ExactValue.ONE), "Each paid packet is self-contained");
        }
        check(!rampFlow.pulses().get(0).withinPackageFactor().equals(ExactValue.of(1, 2)), "Ramp is not reset to equal local halves");
        Schedule prepaidRamp = table("strike", Topology.BURST, Anchor.CAST_COMMIT, 20, true, 1, 1);
        check(prepaidRamp.pulses().stream().map(Pulse::amountFactor).toList().equals(
                List.of(ExactValue.of(2, 9), ExactValue.of(1, 3), ExactValue.of(4, 9)))
                && prepaidRamp.totalAmountFactor().equals(ExactValue.ONE)
                && prepaidRamp.packages().get(0).effectCostFactor().equals(ExactValue.ONE), "Prepaid ramp uses e/P and charges original total once");

        Schedule delayed = shiftedBy(shiftedBy(echo, 20), 40);
        check(ticks(delayed).equals(List.of(60, 80)) && delayed.startOffsetTicks() == 60
                && delayed.packages().get(0).startTickOffset() == 0 && ticks(echo).equals(List.of(0, 20)), "Delay translates frozen payload only, preserving prepaid clock and original table");
        Schedule delayedFlow = shiftedBy(rampFlow, 20);
        check(delayedFlow.pulses().get(0).tickOffset() == 20 && delayedFlow.packages().get(0).startTickOffset() == 20,
                "Explicit channel shift keeps payments aligned with owned pulses");
        Schedule maxState = shiftedBy(table("mark", Topology.STATE_ONCE, Anchor.TRIGGER, 400, false, 1, 1), 60);
        check(maxState.endTickOffset() == 460, "Bounded maximum state/delay horizon");
        Schedule healFlow = table("heal", Topology.CHANNEL, Anchor.CAST_COMMIT, 120, false, 1, 1);
        check(combinedWorstCaseNodes(List.of(rampFlow, healFlow)) == 24, "Two effect-node allocations count independently");
        Set<Integer> sharedSlots = new HashSet<>(ticks(rampFlow)); sharedSlots.addAll(ticks(healFlow));
        check(sharedSlots.size() == 12, "Same-stage same-anchor two-effect channel has twelve temporal slots, not twenty-four");
        check(!rampFlow.connectedToWorldExecutor(), "No executor integration claimed");
        validatePrimaryTiming(List.of()); validatePrimaryTiming(List.of(PrimaryTiming.SUSTAIN));

        rejects(() -> table("missing", Topology.ONCE, Anchor.CAST_COMMIT, 0, false, 1, 1), "Unknown effect");
        rejects(() -> freeze(new Request("forbidden_hex:word_project", Topology.ONCE, Anchor.CAST_COMMIT, 0, false, 1, 1)), "Not an effect");
        rejects(() -> freeze(null), "Missing request");
        rejects(() -> table("strike", Topology.ONCE, Anchor.CAST_COMMIT, 1, false, 1, 1), "ONCE window is explicitly zero");
        rejects(() -> table("ward", Topology.STATE_ONCE, Anchor.CAST_COMMIT, 0, false, 1, 1), "State needs a finite positive lifetime");
        rejects(() -> table("mark", Topology.STATE_ONCE, Anchor.CAST_COMMIT, 401, false, 1, 1), "State horizon bound");
        rejects(() -> table("strike", Topology.ERODE, Anchor.FIRST_CONTACT, 80, false, 1, 1), "Intrinsic DOT type mismatch");
        rejects(() -> table("erode", Topology.ERODE, Anchor.FIRST_CONTACT, 120, false, 1, 1), "Ambiguous erode cadence");
        rejects(() -> table("erode", Topology.BURST, Anchor.CAST_COMMIT, 20, false, 1, 1), "Nested erode burst unsupported");
        rejects(() -> table("erode", Topology.ECHO, Anchor.FIRST_CONTACT, 20, false, 1, 1), "Nested erode echo unsupported");
        rejects(() -> table("strike", Topology.VORTEX, Anchor.CAST_COMMIT, 60, false, 1, 1), "Undefined vortex window");
        rejects(() -> table("heal", Topology.RAIN, Anchor.CAST_COMMIT, 80, false, 1, 1), "Undefined rain cadence");
        rejects(() -> table("strike", Topology.CHANNEL, Anchor.CAST_COMMIT, 30, false, 1, 1), "Partial payment packet rejected");
        rejects(() -> table("strike", Topology.CHANNEL, Anchor.CAST_COMMIT, 200, false, 1, 1), "Twenty channel pulses exceed twelve; never truncate");
        rejects(() -> table("strike", Topology.CHANNEL, Anchor.CAST_COMMIT, 140, false, 1, 1), "Seven packets exceed twelve pulses");
        rejects(() -> table("strike", Topology.CHANNEL, Anchor.FIRST_CONTACT, 60, false, 1, 1), "Channel payment clock is not contact anchored");
        rejects(() -> table("strike", Topology.CHANNEL, Anchor.CAST_COMMIT, 20, true, 1, 1), "Ramp needs three global pulses");
        rejects(() -> table("blast", Topology.ECHO, Anchor.FIRST_CONTACT, 20, true, 1, 1), "Ramp effect/type/pulse restriction");
        rejects(() -> table("bind", Topology.VORTEX, Anchor.CAST_COMMIT, 40, true, 1, 1), "Control never uses HP ramp");
        rejects(() -> table("strike", Topology.ONCE, Anchor.CAST_COMMIT, 0, false, 9, 1), "Target bound");
        rejects(() -> table("strike", Topology.ONCE, Anchor.CAST_COMMIT, 0, false, 1, 4), "Branch bound");
        rejects(() -> table("strike", Topology.RAIN, Anchor.CAST_COMMIT, 120, false, 6, 1), "Cross-product nodes exceed sixty-four");
        rejects(() -> combinedWorstCaseNodes(List.of(vortexSustain, state)), "Mixed effects cannot each spend whole node ceiling");
        rejects(() -> combinedWorstCaseNodes(List.of(rampFlow, rampFlow)), "Duplicate effect tables rejected");
        rejects(() -> validatePrimaryTiming(List.of(PrimaryTiming.SUSTAIN, PrimaryTiming.BURST)), "Two main schedulers unsupported");
        rejects(() -> validatePrimaryTiming(List.of(PrimaryTiming.DELAY, PrimaryTiming.ECHO)), "No delay/echo recursive table expansion");
        rejects(() -> shiftedBy(delayed, 1), "Total delay stays bounded across repeated shifts");
        rejects(() -> shiftedBy(once, -1), "Negative delay");
        rejects(() -> new Pulse(12, 0, 0, ExactValue.ONE, ExactValue.ONE, 0, NodeKind.APPLY_PAYLOAD), "Pulse index bound");
        rejects(() -> new PaymentPackage(0, Anchor.CAST_COMMIT, 0, ExactValue.ONE, true, List.of(0, 0)), "Duplicate package node attribution");
        rejects(() -> new Schedule(once.effectId(), once.topology(), once.anchor(), 0, 0, false, 1, 1,
                once.pulses(), once.packages(), 2), "Record constructor refuses forged node count");
        rejects(() -> new Schedule(once.effectId(), once.topology(), once.anchor(), 0, 0, false, 1, 1,
                once.pulses(), List.of(new PaymentPackage(0, Anchor.FIRST_CONTACT, 0, ExactValue.ONE, true, List.of(0))), 1),
                "Record constructor refuses impact-time prepaid billing");
        immutable(() -> rampFlow.pulses().clear()); immutable(() -> rampFlow.packages().get(0).pulseIndices().clear());
    }
    public static void main(String[] args) {
        run();
        System.out.println("ReworkScheduleSelfCheck passed (frozen topology only; world/payment execution not checked)");
    }
    private static Schedule table(String effect, Topology topology, Anchor anchor, int window, boolean ramp, int targets, int branches) {
        return freeze(new Request("forbidden_hex:word_" + effect, topology, anchor, window, ramp, targets, branches));
    }
    private static List<Integer> ticks(Schedule schedule) { return schedule.pulses().stream().map(Pulse::tickOffset).toList(); }
    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException("[ReworkSchedule] " + message);
    }
    private static void rejects(Runnable action, String message) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new IllegalStateException("[ReworkSchedule] Invalid input accepted: " + message);
    }
    private static void immutable(Runnable mutation) {
        try { mutation.run(); } catch (UnsupportedOperationException expected) { return; }
        throw new IllegalStateException("[ReworkSchedule] Frozen collection was mutable");
    }
}
