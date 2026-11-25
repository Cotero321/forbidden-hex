package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static com.example.akaishi.forbidden.magic.rework.ReworkPriceQuote.*;

/** Exercises exact quotation only. This does not submit or pay any Minecraft spell. */
public final class ReworkPriceQuoteSelfCheck {
    private ReworkPriceQuoteSelfCheck() {}
    public static void run() {
        WordFactors floor = new WordFactors(List.of(v(".74"), v(".65")), ExactValue.ONE, ExactValue.ONE);
        check(quote(List.of(effect("heal", "100", floor)), List.of()).totalPriceU().intValueExact() == 55, "100*.55 must cost 55");
        check(quote(List.of(effect("heal", "55.000001", WordFactors.neutral())), List.of()).totalPriceU().intValueExact() == 56,
                "Genuine excess above integer");
        WordFactors lifeJu = new WordFactors(List.of(v(".74"), v(".65")), v(".90"), v(".92"));
        Quote life = quote(List.of(effect("strike", "80", lifeJu)), List.of());
        check(life.totalPriceU().intValueExact() == 37, "Part floor is applied before life and ju");
        Contribution lifeLine = life.packages().get(0).contributions().get(0);
        check(lifeLine.rawPartProduct().equals(v(".481")) && lifeLine.clampedPartFactor().equals(v(".55")), "Clamp trace");

        List<ExactValue> ramp = SpellReworkMath.flowRampPackages(6).stream().map(SpellReworkMath.FlowPackage::effectFactor).toList();
        EffectCost channel = new EffectCost("strike", v("80"), SpellReworkMath.costGrowth(8), ExactValue.ONE, ExactValue.ONE,
                ramp, WordFactors.neutral(), ExactValue.ONE, ExactValue.ONE);
        Quote six = quote(List.of(channel), List.of(structure("first-structure", "84", "strike")));
        check(six.packages().stream().map(PackageQuote::priceU).toList().equals(
                List.of(BigInteger.valueOf(324), BigInteger.valueOf(282), BigInteger.valueOf(324),
                        BigInteger.valueOf(365), BigInteger.valueOf(407), BigInteger.valueOf(449))), "Six independently rounded packages");
        check(six.totalPriceU().intValueExact() == 2151 && six.perPackageRoundingExtraU().signum() >= 0
                && six.perPackageRoundingExtraU().intValueExact() <= 5, "No whole-session ceiling substitution");
        for (int j = 1; j < six.packages().size(); j++)
            check(six.packages().get(j).contributions().stream().noneMatch(c -> c.kind() == ContributionKind.STRUCTURE), "F appears only in package zero");

        ExactValue sqrt2 = SpellReworkMath.costSqrt(ExactValue.of(2));
        EffectCost ward = new EffectCost("ward", v("110"), SpellReworkMath.costGrowth(2), ExactValue.ONE, ExactValue.ONE,
                List.of(ExactValue.ONE), WordFactors.neutral(), ExactValue.ONE, sqrt2);
        Quote sustain = quote(List.of(ward), List.of(structure("sustain", "14", "ward")));
        check(sustain.totalPriceU().intValueExact() == 218, "Ward sustain 218U");

        // Both effect words remain neutral. The structure's own ink is charged after raw-K sharing.
        EffectCost strike = effect("strike", "80", WordFactors.neutral());
        EffectCost heal = effect("heal", "100", WordFactors.neutral());
        WordFactors structureForAttack = new WordFactors(List.of(v(".8")), v("1.1"), v("1.08"));
        WordFactors structureForDefense = new WordFactors(List.of(v(".9")), v(".9"), v("1.08"));
        StructureCost shared = new StructureCost("shared-area", v("18"), Map.of(
                "strike", new StructureAttribution(structureForAttack, ExactValue.ONE),
                "heal", new StructureAttribution(structureForDefense, ExactValue.ONE)));
        Quote mixed = quote(List.of(strike, heal), List.of(shared));
        List<Contribution> structureLines = mixed.packages().get(0).contributions().stream()
                .filter(c -> c.kind() == ContributionKind.STRUCTURE).toList();
        check(structureLines.size() == 2, "Shared F attributed once to each owner");
        check(structureLines.stream().map(Contribution::unmodifiedShareU).reduce(ExactValue.ZERO, ExactValue::add).equals(v("18")), "F is not duplicated");
        check(structureLines.stream().allMatch(c -> c.inkFactor().equals(v("1.08"))), "Structure keeps its own ink, not effect ink");
        ExactValue expectedStructure = v("8").multiply(v(".8")).multiply(v("1.1")).multiply(v("1.08"))
                .add(v("10").multiply(v(".9")).multiply(v(".9")).multiply(v("1.08")));
        check(mixed.totalExactCostU().equals(v("180").add(expectedStructure)), "Per-owner source/category factors after raw-K sharing");

        // A different duration or coverage factor belongs only to that effect and its F share.
        EffectCost wardWide = new EffectCost("ward", v("110"), ExactValue.ONE, ExactValue.ONE, ExactValue.ONE,
                List.of(ExactValue.ONE), WordFactors.neutral(), v("2"), sqrt2);
        StructureCost sharedOther = new StructureCost("shared", v("19"), Map.of(
                "strike", StructureAttribution.neutral(), "ward", StructureAttribution.neutral()));
        Quote isolated = quote(List.of(strike, wardWide), List.of(sharedOther));
        ExactValue expectedIsolated = v("88").add(v("121").multiply(2).multiply(sqrt2));
        check(isolated.totalExactCostU().equals(expectedIsolated), "Own H/D must not leak across effects");
        check(isolated.packages().get(0).contributions().stream().filter(c -> c.effectId().equals("strike"))
                .allMatch(c -> c.coverageFactor().equals(ExactValue.ONE) && c.durationFactor().equals(ExactValue.ONE)), "Strike remains instant and narrow");

        // Geometric 1.10 affects the geometric F only, not K. The explicit 8U item has one owner.
        EffectCost erode = effect("erode", "100", WordFactors.neutral());
        StructureCost geometry = new StructureCost("geometry", v("10"), Map.of("erode",
                new StructureAttribution(WordFactors.neutral(), v("1.10"))));
        StructureCost blackEye = structure("black-eye-erode-extra", "8", "erode");
        check(quote(List.of(erode), List.of(geometry, blackEye)).totalExactCostU().equals(v("119")), "Explicit geometry and black-eye attribution");
        EffectCost limited = new EffectCost("bind", v("693"), ExactValue.ONE, ExactValue.ONE, ExactValue.of(650, 693),
                List.of(ExactValue.ONE), WordFactors.neutral(), ExactValue.ONE, ExactValue.ONE);
        check(quote(List.of(limited), List.of()).totalPriceU().intValueExact() == 650, "Exact hard-limit price ratio");
        // Two fractional contributions ceil only after summation.
        check(quote(List.of(effect("a", ".1", WordFactors.neutral()), effect("b", ".1", WordFactors.neutral())), List.of())
                .totalPriceU().intValueExact() == 1, "No per-effect rounding");
        check(!six.paymentExecuted(), "Quote is not a payment");

        rejects(() -> quote(List.of(), List.of()), "No effects");
        rejects(() -> quote(List.of(strike, strike), List.of()), "Duplicate effects");
        rejects(() -> quote(List.of(strike), List.of(shared)), "Unknown structure owner");
        rejects(() -> quote(List.of(strike), List.of(structure("x", "1", "strike"), structure("x", "1", "strike"))), "Duplicate F");
        rejects(() -> quote(List.of(strike), Collections.nCopies(17, structure("x", "1", "strike"))), "Unbounded structure list");
        rejects(() -> new WordFactors(Collections.nCopies(13, ExactValue.ONE), ExactValue.ONE, ExactValue.ONE), "Unbounded part factors");
        rejects(() -> new WordFactors(List.of(v("-.1")), ExactValue.ONE, ExactValue.ONE), "Negative factor");
        rejects(() -> effect("a", "1000001", WordFactors.neutral()), "Base price bound");
        rejects(() -> effect("a", "0", WordFactors.neutral()), "Zero raw K would break structure ratios");
        rejects(() -> effect("a", "-1", WordFactors.neutral()), "Negative price");
        ExactValue hugeDenominator = ExactValue.of(BigInteger.ONE, BigInteger.ONE.shiftLeft(257).add(BigInteger.ONE));
        rejects(() -> effect("a", hugeDenominator, WordFactors.neutral()), "Rational bit limit");
        rejects(() -> new EffectCost("x", v("1"), ExactValue.ONE, ExactValue.ONE, ExactValue.ONE,
                Collections.nCopies(7, ExactValue.ONE), WordFactors.neutral(), ExactValue.ONE, ExactValue.ONE), "Package count bound");
        rejects(() -> new EffectCost("x", v("1"), ExactValue.ONE, v(".9"), ExactValue.ONE,
                List.of(ExactValue.ONE), WordFactors.neutral(), ExactValue.ONE, ExactValue.ONE), "Instant output .9 cannot discount Qcost");
        rejects(() -> new EffectCost("x", v("1"), ExactValue.ONE, ExactValue.ONE, v("1.01"),
                List.of(ExactValue.ONE), WordFactors.neutral(), ExactValue.ONE, ExactValue.ONE), "Usable ratio above one");
        rejects(() -> quote(List.of(heal, channel), List.of()), "Mismatched frozen package tables");
    }

    public static void main(String[] args) {
        run();
        System.out.println("ReworkPriceQuoteSelfCheck passed (quotation only; payment not checked)");
    }
    private static ExactValue v(String value) { return ExactValue.decimal(value); }
    private static EffectCost effect(String id, String k, WordFactors factors) { return effect(id, v(k), factors); }
    private static EffectCost effect(String id, ExactValue k, WordFactors factors) {
        return new EffectCost(id, k, ExactValue.ONE, ExactValue.ONE, ExactValue.ONE,
                List.of(ExactValue.ONE), factors, ExactValue.ONE, ExactValue.ONE);
    }
    private static StructureCost structure(String id, String f, String owner) {
        return new StructureCost(id, v(f), Map.of(owner, StructureAttribution.neutral()));
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("[ReworkPriceQuote] " + message);
    }
    private static void rejects(Runnable action, String message) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new IllegalStateException("[ReworkPriceQuote] Invalid input accepted: " + message);
    }
}
