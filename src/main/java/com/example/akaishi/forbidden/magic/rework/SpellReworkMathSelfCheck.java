package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;
import java.util.List;

/** Checks the real Java numeric primitives; does not claim payment, collision or game validation. */
public final class SpellReworkMathSelfCheck {
    private SpellReworkMathSelfCheck() {}

    public static void run() {
        check(ExactValue.decimal("100").multiply(ExactValue.decimal("0.55"))
                .ceilPriceIntExact() == 55, "Exact integer price must not become 56");
        check(ExactValue.decimal("55.000001").ceilPriceIntExact() == 56, "True excess must ceil");
        check(ExactValue.decimal("54.999999").ceilPriceIntExact() == 55, "Below-integer ceil");
        check(ExactValue.of(-3, 2).ceil().equals(BigInteger.valueOf(-1)), "Signed ceiling");
        check(ExactValue.decimal("1e3").equals(ExactValue.of(1000)), "Decimal exponent");
        check(ExactValue.of(2, -4).equals(ExactValue.of(-1, 2)), "Normalized denominator");

        ExactValue part = SpellReworkMath.clampPartCost(
                ExactValue.decimal("0.74").multiply(ExactValue.decimal("0.65")));
        check(part.equals(ExactValue.decimal("0.55")), "Part clamp precedes source and ink");
        check(part.multiply(ExactValue.of(80)).multiply(ExactValue.decimal("0.9"))
                .multiply(ExactValue.decimal("0.92")).ceilPriceIntExact() == 37, "Life ju price");
        check(SpellReworkMath.growth(8).equals(ExactValue.decimal("3.765")), "N8 output growth");
        check(SpellReworkMath.costGrowth(8).equals(ExactValue.decimal("4.298742969885")), "N8 cost growth");
        for (int n = 1; n < 8; n++) {
            check(SpellReworkMath.growth(n + 1).compareTo(SpellReworkMath.growth(n)) > 0, "Growth monotonicity");
            check(SpellReworkMath.costGrowth(n + 1).compareTo(SpellReworkMath.costGrowth(n)) > 0, "Cost monotonicity");
        }

        check(SpellReworkMath.costSqrt(ExactValue.of(2)).equals(ExactValue.decimal("1.414213562373")), "sqrt(2)");
        check(SpellReworkMath.costSqrt(ExactValue.of(4)).equals(ExactValue.of(2)), "Exact square");
        ExactValue midpointEven = ExactValue.decimal("1.0000000000005");
        ExactValue midpointOdd = ExactValue.decimal("1.0000000000015");
        check(SpellReworkMath.costSqrt(midpointEven.multiply(midpointEven)).equals(ExactValue.ONE), "Half-even down");
        check(SpellReworkMath.costSqrt(midpointOdd.multiply(midpointOdd))
                .equals(ExactValue.decimal("1.000000000002")), "Half-even up");
        check(ExactValue.of(110).multiply(SpellReworkMath.costGrowth(2)).add(ExactValue.of(14))
                .multiply(SpellReworkMath.costSqrt(ExactValue.of(2))).ceilPriceIntExact() == 218, "Ward sustain price");

        for (int count = 2; count <= 6; count++) {
            List<SpellReworkMath.FlowPackage> packages = SpellReworkMath.flowRampPackages(count);
            ExactValue sum = ExactValue.ZERO;
            ExactValue outputSum = ExactValue.ZERO;
            for (SpellReworkMath.FlowPackage item : packages) {
                sum = sum.add(item.effectFactor());
                List<ExactValue> pulses = item.pulseAmounts(ExactValue.decimal("22.59"));
                check(pulses.get(0).add(pulses.get(1))
                        .equals(ExactValue.decimal("22.59").multiply(item.effectFactor())), "Local package conservation");
                outputSum = outputSum.add(pulses.get(0)).add(pulses.get(1));
            }
            check(sum.equals(ExactValue.of(count)), "Whole envelope mean");
            check(outputSum.equals(ExactValue.decimal("22.59").multiply(count)), "Whole output conservation");
        }
        List<BigInteger> prices = SpellReworkMath.flowRampPrices(6,
                ExactValue.of(80).multiply(SpellReworkMath.costGrowth(8)), ExactValue.of(84));
        check(prices.equals(List.of(BigInteger.valueOf(324), BigInteger.valueOf(282), BigInteger.valueOf(324),
                BigInteger.valueOf(365), BigInteger.valueOf(407), BigInteger.valueOf(449))), "Six separately rounded prices");
        check(prices.stream().reduce(BigInteger.ZERO, BigInteger::add).intValueExact() == 2151, "Total package price");

        SpellReworkMath.ControlBudget single = SpellReworkMath.controlFieldBudget(ExactValue.decimal("27.72"), 1, 40);
        check(single.usable().equals(ExactValue.of(26)), "Single-target control cap");
        check(single.priceRatio().equals(ExactValue.of(650, 693)), "Exact control price ratio");
        check(single.priceRatio().multiply(693).ceilPriceIntExact() == 650, "Control integer price boundary");
        check(SpellReworkMath.controlFieldBudget(ExactValue.decimal("27.72"), 4, 40)
                .usable().equals(ExactValue.decimal("27.72")), "Purchased capacity differs from actual population");
        check(SpellReworkMath.controlSliceAmount(single, 10, 40).equals(ExactValue.decimal("6.5")), "Local slice budget");
        check(SpellReworkMath.bounceRemaining(ExactValue.of(6), 2).equals(ExactValue.decimal("4.335")), "Remaining-only bounce decay");

        rejects(() -> ExactValue.of(1, 0), "Zero denominator");
        rejects(() -> ExactValue.decimal("NaN"), "Nonfinite decimal");
        rejects(() -> ExactValue.of(-1).ceilNonNegativePrice(), "Negative price");
        rejects(() -> ExactValue.of(BigInteger.ONE.shiftLeft(40), BigInteger.ONE).ceilPriceIntExact(), "Price int overflow");
        rejects(() -> SpellReworkMath.growth(0), "Zero words");
        rejects(() -> SpellReworkMath.costGrowth(9), "Too many words");
        rejects(() -> SpellReworkMath.costSqrt(ExactValue.ZERO), "Zero sqrt ratio");
        rejects(() -> SpellReworkMath.rampFactors(2), "Insufficient ramp pulses");
        rejects(() -> SpellReworkMath.rampFactors(13), "Excess ramp pulses");
        rejects(() -> SpellReworkMath.flowRampPackages(1), "Insufficient ramp packages");
        rejects(() -> SpellReworkMath.controlFieldBudget(ExactValue.ONE, 0, 40), "No purchased target capacity");
        rejects(() -> SpellReworkMath.controlFieldBudget(ExactValue.ONE, 1, 0), "No control window");
        rejects(() -> SpellReworkMath.bounceRemaining(ExactValue.ONE, 3), "Third bounce");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("[SpellReworkMath] " + message);
    }

    private static void rejects(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException | ArithmeticException expected) {
            return;
        }
        throw new IllegalStateException("[SpellReworkMath] Invalid input accepted: " + message);
    }
}
