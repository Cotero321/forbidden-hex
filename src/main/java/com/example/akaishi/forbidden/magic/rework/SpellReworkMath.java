package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Version 3.2 numeric primitives. These functions do not compile or execute a spell. */
public final class SpellReworkMath {
    public static final String RULE_VERSION = "3.2";
    public static final int COEFFICIENT_DECIMAL_PLACES = 12;
    public static final int PACKAGE_TICKS = 20;
    public static final int PULSES_PER_PACKAGE = 2;
    public static final int CONTROL_SLICE_TICKS = 10;
    public static final int MAX_BOUNCES = 2;
    public static final ExactValue PART_COST_MIN = ExactValue.decimal("0.55");
    public static final ExactValue PART_COST_MAX = ExactValue.decimal("2.50");
    public static final ExactValue BIND_STRENGTH_CAP = ExactValue.decimal("0.65");
    public static final ExactValue BOUNCE_REMAINING_FACTOR = ExactValue.decimal("0.85");

    private static final BigInteger COEFFICIENT_SCALE = BigInteger.TEN.pow(COEFFICIENT_DECIMAL_PLACES);
    // Published execution_contracts.cost.growth_coefficients, rounded half-even before pricing.
    private static final List<ExactValue> COST_GROWTH = List.of(
            ExactValue.decimal("1"), ExactValue.decimal("1.272583495874"),
            ExactValue.decimal("1.607950936345"), ExactValue.decimal("2.008364286570"),
            ExactValue.decimal("2.475872817190"), ExactValue.decimal("3.012334233042"),
            ExactValue.decimal("3.619440643441"), ExactValue.decimal("4.298742969885"));

    private SpellReworkMath() {}

    /** Exact output-growth curve; N must already be a normalized effective word count. */
    public static ExactValue growth(int effectiveWords) {
        requireRange(effectiveWords, 1, 8, "effectiveWords");
        int extra = effectiveWords - 1;
        return ExactValue.of(1000 + 220L * extra + 25L * extra * extra, 1000);
    }

    public static ExactValue costGrowth(int effectiveWords) {
        requireRange(effectiveWords, 1, 8, "effectiveWords");
        return COST_GROWTH.get(effectiveWords - 1);
    }

    /** sqrt(ratio), rounded to 12 decimal places with exact half-even midpoint comparison. */
    public static ExactValue costSqrt(ExactValue ratio) {
        requirePositive(ratio, "ratio");
        BigInteger scaledNumerator = ratio.numerator().multiply(COEFFICIENT_SCALE.pow(2));
        BigInteger denominator = ratio.denominator();
        BigInteger floor = scaledNumerator.divide(denominator).sqrt();
        BigInteger twicePlusOne = floor.shiftLeft(1).add(BigInteger.ONE);
        int midpoint = scaledNumerator.shiftLeft(2)
                .compareTo(twicePlusOne.pow(2).multiply(denominator));
        if (midpoint > 0 || (midpoint == 0 && floor.testBit(0))) floor = floor.add(BigInteger.ONE);
        return ExactValue.of(floor, COEFFICIENT_SCALE);
    }

    /** All part factors, including matching INK_COST, must be multiplied before this clamp. */
    public static ExactValue clampPartCost(ExactValue combinedPartFactor) {
        requireNonNegative(combinedPartFactor, "combinedPartFactor");
        return combinedPartFactor.clamp(PART_COST_MIN, PART_COST_MAX);
    }

    /** Mean-one pulse weights for the entire frozen plan, never independently per package. */
    public static List<ExactValue> rampFactors(int plannedPulses) {
        requireRange(plannedPulses, 3, 12, "plannedPulses");
        List<ExactValue> weights = new ArrayList<>(plannedPulses);
        ExactValue start = ExactValue.decimal("0.6");
        ExactValue span = ExactValue.decimal("0.6");
        ExactValue sum = ExactValue.ZERO;
        for (int k = 0; k < plannedPulses; k++) {
            ExactValue raw = start.add(span.multiply(k).divide(plannedPulses - 1));
            weights.add(raw);
            sum = sum.add(raw);
        }
        ExactValue normalization = ExactValue.of(plannedPulses).divide(sum);
        return weights.stream().map(weight -> weight.multiply(normalization)).toList();
    }

    public record FlowPackage(ExactValue firstPulseFactor, ExactValue secondPulseFactor,
                              ExactValue effectFactor) {
        public FlowPackage {
            requirePositive(firstPulseFactor, "firstPulseFactor");
            requirePositive(secondPulseFactor, "secondPulseFactor");
            requirePositive(effectFactor, "effectFactor");
            if (!firstPulseFactor.add(secondPulseFactor).divide(2).equals(effectFactor))
                throw new IllegalArgumentException("Package factor must equal its pulse mean");
        }

        /** The two pulse amounts sum to the exact amount bought by this package. */
        public List<ExactValue> pulseAmounts(ExactValue unweightedPackageAmount) {
            requireNonNegative(unweightedPackageAmount, "unweightedPackageAmount");
            return List.of(unweightedPackageAmount.multiply(firstPulseFactor).divide(2),
                    unweightedPackageAmount.multiply(secondPulseFactor).divide(2));
        }
    }

    public static List<FlowPackage> flowRampPackages(int plannedPackages) {
        requireRange(plannedPackages, 2, 6, "plannedPackages");
        List<ExactValue> pulses = rampFactors(plannedPackages * PULSES_PER_PACKAGE);
        List<FlowPackage> packages = new ArrayList<>(plannedPackages);
        for (int i = 0; i < pulses.size(); i += 2) {
            ExactValue first = pulses.get(i), second = pulses.get(i + 1);
            packages.add(new FlowPackage(first, second, first.add(second).divide(2)));
        }
        return List.copyOf(packages);
    }

    /** Price of one already-attributed HP effect with ramp; structure is paid only in package 0.
     * For mixed effects, sum each effect's exact contribution before calling ceil on that segment.
     */
    public static List<BigInteger> flowRampPrices(int plannedPackages, ExactValue unweightedEffectPrice,
                                                 ExactValue firstPackageStructurePrice) {
        requireNonNegative(unweightedEffectPrice, "unweightedEffectPrice");
        requireNonNegative(firstPackageStructurePrice, "firstPackageStructurePrice");
        List<FlowPackage> packages = flowRampPackages(plannedPackages);
        List<BigInteger> prices = new ArrayList<>(plannedPackages);
        for (int i = 0; i < packages.size(); i++) {
            ExactValue exactPrice = unweightedEffectPrice.multiply(packages.get(i).effectFactor());
            if (i == 0) exactPrice = exactPrice.add(firstPackageStructurePrice);
            prices.add(exactPrice.ceilNonNegativePrice());
        }
        return List.copyOf(prices);
    }

    public record ControlBudget(ExactValue nominal, ExactValue usable, ExactValue priceRatio) {
        public ControlBudget {
            requirePositive(nominal, "nominal");
            requirePositive(usable, "usable");
            Objects.requireNonNull(priceRatio, "priceRatio");
            if (usable.compareTo(nominal) > 0 || !usable.divide(nominal).equals(priceRatio))
                throw new IllegalArgumentException("Invalid control budget ratio");
        }
    }

    /** C is purchased target capacity, not the number of targets actually present. */
    public static ControlBudget controlFieldBudget(ExactValue nominal, int targetCapacity, int durationTicks) {
        requirePositive(nominal, "nominal");
        requireRange(targetCapacity, 1, 8, "targetCapacity");
        if (durationTicks <= 0) throw new IllegalArgumentException("durationTicks must be positive");
        ExactValue cap = BIND_STRENGTH_CAP.multiply(targetCapacity).multiply(durationTicks);
        ExactValue usable = nominal.min(cap);
        return new ControlBudget(nominal, usable, usable.divide(nominal));
    }

    /** Budget reserved for one local slice, before actual-target division and resistance. */
    public static ExactValue controlSliceAmount(ControlBudget budget, int windowTicks, int totalTicks) {
        Objects.requireNonNull(budget, "budget");
        requireRange(windowTicks, 1, CONTROL_SLICE_TICKS, "windowTicks");
        if (totalTicks < windowTicks) throw new IllegalArgumentException("Invalid totalTicks");
        return budget.usable().multiply(windowTicks).divide(totalTicks);
    }

    /** Only unspent payload is supplied here; lifetime and traveled distance are not altered. */
    public static ExactValue bounceRemaining(ExactValue remaining, int bounceCount) {
        requireNonNegative(remaining, "remaining");
        requireRange(bounceCount, 0, MAX_BOUNCES, "bounceCount");
        for (int i = 0; i < bounceCount; i++) remaining = remaining.multiply(BOUNCE_REMAINING_FACTOR);
        return remaining;
    }

    private static void requireRange(int value, int minimum, int maximum, String name) {
        if (value < minimum || value > maximum) throw new IllegalArgumentException(name + " out of bounds");
    }

    private static void requirePositive(ExactValue value, String name) {
        if (Objects.requireNonNull(value, name).signum() <= 0)
            throw new IllegalArgumentException(name + " must be positive");
    }

    private static void requireNonNegative(ExactValue value, String name) {
        if (Objects.requireNonNull(value, name).signum() < 0)
            throw new IllegalArgumentException(name + " must not be negative");
    }
}
