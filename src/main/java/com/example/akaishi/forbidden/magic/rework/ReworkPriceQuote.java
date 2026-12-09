package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Exact, world-free U-price quotation. Inputs are already normalized and attributed.
 * This class does not resolve parts, sources, inks, targets, permissions or payment accounts.
 * Each effect and each structure/owner pair carries its own word-specific price factors.
 */
public final class ReworkPriceQuote {
    public static final int MAX_EFFECTS = 2;
    public static final int MAX_PACKAGES = 6;
    public static final int MAX_STRUCTURES = 16;
    public static final int MAX_PART_FACTORS = 12;
    public static final int MAX_INPUT_RATIONAL_BITS = 256;
    public static final int MAX_IDENTIFIER_CHARACTERS = 128;
    /** Technical quotation limits, not permission to select these values in game. */
    public static final ExactValue MAX_BASE_COST_U = ExactValue.of(1_000_000);
    private static final ExactValue MAX_FACTOR = ExactValue.of(16);
    private static final ExactValue MAX_COVERAGE = ExactValue.decimal("2.5");
    private static final ExactValue MAX_CHARGE_COST = ExactValue.decimal("1.35");
    private static final ExactValue MAX_PACKAGE_WEIGHT = ExactValue.of(2);
    private ReworkPriceQuote() {}

    /** Include global COST, matching SOURCE_COST, category COST and matching word INK_COST
     * in partFactors exactly once. Their complete product is clamped before source/ink.
     * sourceFactor is the source's intrinsic pricing rule, including applicable category/ink
     * tendencies. inkFactor is this word's own ink price. No second clamp is applied.
     */
    public record WordFactors(List<ExactValue> partFactors, ExactValue sourceFactor, ExactValue inkFactor) {
        public WordFactors {
            Objects.requireNonNull(partFactors, "partFactors");
            if (partFactors.size() > MAX_PART_FACTORS) throw invalid("Too many part factors");
            for (ExactValue factor : partFactors) positiveFactor(factor, "part factor");
            positiveFactor(sourceFactor, "sourceFactor");
            positiveFactor(inkFactor, "inkFactor");
            partFactors = List.copyOf(partFactors);
        }
        public static WordFactors neutral() { return new WordFactors(List.of(), ExactValue.ONE, ExactValue.ONE); }
        public ExactValue rawPartProduct() {
            ExactValue product = ExactValue.ONE;
            for (ExactValue factor : partFactors) product = product.multiply(factor);
            return product;
        }
        public ExactValue partFactor() { return SpellReworkMath.clampPartCost(rawPartProduct()); }
        public ExactValue totalFactor() { return partFactor().multiply(sourceFactor).multiply(inkFactor); }
    }

    /** All amounts here are prices in U, never HP, IP, displacement or control integrals.
     * growthCostFactor is the published G(N)^1.10 coefficient, not the output-growth G(N).
     * packageWeights contains a_ij; unbound/non-ramp effects normally use 1 in every package.
     */
    public record EffectCost(String effectId, ExactValue baseCostU, ExactValue growthCostFactor,
                             ExactValue chargeCostFactor, ExactValue usableRatio,
                             List<ExactValue> packageWeights, WordFactors ownWordFactors,
                             ExactValue coverageFactor, ExactValue durationFactor) {
        public EffectCost {
            identifier(effectId, "effectId");
            range(baseCostU, ExactValue.ZERO, MAX_BASE_COST_U, false, "baseCostU");
            range(growthCostFactor, ExactValue.ONE, ExactValue.of(8), true, "growthCostFactor");
            range(chargeCostFactor, ExactValue.ONE, MAX_CHARGE_COST, true, "chargeCostFactor");
            range(usableRatio, ExactValue.ZERO, ExactValue.ONE, true, "usableRatio");
            Objects.requireNonNull(packageWeights, "packageWeights");
            if (packageWeights.isEmpty() || packageWeights.size() > MAX_PACKAGES)
                throw invalid("Package weights must contain 1..6 entries");
            for (ExactValue weight : packageWeights)
                range(weight, ExactValue.ZERO, MAX_PACKAGE_WEIGHT, true, "package weight");
            packageWeights = List.copyOf(packageWeights);
            Objects.requireNonNull(ownWordFactors, "ownWordFactors");
            range(coverageFactor, ExactValue.ONE, MAX_COVERAGE, true, "coverageFactor");
            range(durationFactor, ExactValue.ONE, MAX_FACTOR, true, "durationFactor");
        }
        public ExactValue rawEffectPrice(int packageIndex) {
            return baseCostU.multiply(growthCostFactor).multiply(chargeCostFactor)
                    .multiply(usableRatio).multiply(packageWeights.get(packageIndex));
        }
    }

    /** The structure's own word ink/part/source factors as seen by this effect's category.
     * structureOnlyFactor is explicit: e.g. 1.10 for a matching geometric fee, otherwise 1.
     * It is not applied to the effect's K price.
     */
    public record StructureAttribution(WordFactors ownWordFactors, ExactValue structureOnlyFactor) {
        public StructureAttribution {
            Objects.requireNonNull(ownWordFactors, "ownWordFactors");
            positiveFactor(structureOnlyFactor, "structureOnlyFactor");
        }
        public static StructureAttribution neutral() {
            return new StructureAttribution(WordFactors.neutral(), ExactValue.ONE);
        }
    }

    /** Only the listed effects own/share this F. Their unmodified K values determine the shares.
     * Add black-eye erode's extra 8U explicitly as its own item attributed to the erode effect;
     * no part IDs or hidden extras are inferred here. A shared structure appears exactly once.
     */
    public record StructureCost(String structureId, ExactValue baseCostU,
                                Map<String, StructureAttribution> byEffect) {
        public StructureCost {
            identifier(structureId, "structureId");
            range(baseCostU, ExactValue.ZERO, MAX_BASE_COST_U, true, "structure baseCostU");
            Objects.requireNonNull(byEffect, "byEffect");
            if (byEffect.isEmpty() || byEffect.size() > MAX_EFFECTS)
                throw invalid("Structure must have 1..2 explicit effect owners");
            Map<String, StructureAttribution> copy = new LinkedHashMap<>();
            for (var entry : byEffect.entrySet()) {
                identifier(entry.getKey(), "structure effectId");
                copy.put(entry.getKey(), Objects.requireNonNull(entry.getValue(), "structure attribution"));
            }
            byEffect = Map.copyOf(copy);
        }
    }

    public enum ContributionKind { EFFECT, STRUCTURE }
    /** unmodifiedShareU is the raw package effect price or F*K_i/sum(K_owners).
     * It already includes a for EFFECT but never for STRUCTURE. exactCostU includes all factors.
     */
    public record Contribution(ContributionKind kind, String effectId, String wordId,
                               ExactValue unmodifiedShareU, ExactValue rawPartProduct,
                               ExactValue clampedPartFactor, ExactValue sourceFactor, ExactValue inkFactor,
                               ExactValue structureOnlyFactor, ExactValue coverageFactor,
                               ExactValue durationFactor, ExactValue exactCostU) {}
    public record PackageQuote(int packageIndex, List<Contribution> contributions,
                               ExactValue exactCostU, BigInteger priceU) {
        public PackageQuote { contributions = List.copyOf(contributions); }
    }
    /** totalPriceU is sum(package.ceil), not ceil(sum(package)). No resource channels are split. */
    public record Quote(List<PackageQuote> packages, ExactValue totalExactCostU,
                        BigInteger totalPriceU, BigInteger aggregateCeilU, BigInteger perPackageRoundingExtraU) {
        public Quote { packages = List.copyOf(packages); }
        public boolean paymentExecuted() { return false; }
    }

    public static Quote quote(List<EffectCost> effects, List<StructureCost> structures) {
        return quote(effects, structures, ExactValue.ONE);
    }

    static Quote quote(List<EffectCost> effects, List<StructureCost> structures, ExactValue equipmentCost) {
        Objects.requireNonNull(effects, "effects"); Objects.requireNonNull(structures, "structures");
        if (effects.isEmpty() || effects.size() > MAX_EFFECTS) throw invalid("Quote needs 1..2 effects");
        if (structures.size() > MAX_STRUCTURES) throw invalid("Too many structure items");
        effects = List.copyOf(effects); structures = List.copyOf(structures);
        Map<String, EffectCost> byId = new LinkedHashMap<>();
        int packageCount = effects.get(0).packageWeights().size();
        for (EffectCost effect : effects) {
            if (byId.putIfAbsent(effect.effectId(), effect) != null) throw invalid("Duplicate effectId");
            if (effect.packageWeights().size() != packageCount) throw invalid("Effects must use the same frozen package table");
        }
        Set<String> structureIds = new HashSet<>();
        for (StructureCost structure : structures) {
            if (!structureIds.add(structure.structureId())) throw invalid("Duplicate structure item");
            if (byId.containsKey(structure.structureId())) throw invalid("An effect price cannot also be submitted as a structure");
            if (!byId.keySet().containsAll(structure.byEffect().keySet())) throw invalid("Structure owner is absent from this quote");
        }

        List<PackageQuote> quotedPackages = new ArrayList<>(packageCount);
        ExactValue totalExact = ExactValue.ZERO;
        BigInteger totalPrice = BigInteger.ZERO;
        for (int j = 0; j < packageCount; j++) {
            List<Contribution> lines = new ArrayList<>(effects.size() * (structures.size() + 1));
            for (EffectCost effect : effects) {
                lines.add(contribution(ContributionKind.EFFECT, effect, effect.effectId(),
                        effect.rawEffectPrice(j), effect.ownWordFactors(), ExactValue.ONE, equipmentCost));
            }
            if (j == 0) {
                for (StructureCost structure : structures) {
                    ExactValue ownerK = ExactValue.ZERO;
                    for (EffectCost effect : effects)
                        if (structure.byEffect().containsKey(effect.effectId())) ownerK = ownerK.add(effect.baseCostU());
                    for (EffectCost effect : effects) {
                        StructureAttribution ownership = structure.byEffect().get(effect.effectId());
                        if (ownership == null) continue;
                        ExactValue share = structure.baseCostU().multiply(effect.baseCostU()).divide(ownerK);
                        lines.add(contribution(ContributionKind.STRUCTURE, effect, structure.structureId(), share,
                                ownership.ownWordFactors(), ownership.structureOnlyFactor(), equipmentCost));
                    }
                }
            }
            ExactValue packageExact = ExactValue.ZERO;
            for (Contribution line : lines) packageExact = packageExact.add(line.exactCostU());
            BigInteger packagePrice = packageExact.ceilNonNegativePrice();
            quotedPackages.add(new PackageQuote(j, lines, packageExact, packagePrice));
            totalExact = totalExact.add(packageExact); totalPrice = totalPrice.add(packagePrice);
        }
        BigInteger aggregateCeil = totalExact.ceilNonNegativePrice();
        return new Quote(quotedPackages, totalExact, totalPrice, aggregateCeil, totalPrice.subtract(aggregateCeil));
    }

    private static Contribution contribution(ContributionKind kind, EffectCost owner, String word,
                                               ExactValue unmodified, WordFactors factors, ExactValue structureOnly, ExactValue equipmentCost) {
        ExactValue rawPart = factors.rawPartProduct();
        ExactValue clampedPart = SpellReworkMath.clampPartCost(rawPart);
        ExactValue price = unmodified.multiply(clampedPart).multiply(factors.sourceFactor())
                .multiply(factors.inkFactor()).multiply(structureOnly)
                .multiply(owner.coverageFactor()).multiply(owner.durationFactor()).multiply(equipmentCost);
        return new Contribution(kind, owner.effectId(), word, unmodified, rawPart, clampedPart,
                factors.sourceFactor(), factors.inkFactor(), structureOnly,
                owner.coverageFactor(), owner.durationFactor(), price);
    }

    private static void identifier(String value, String name) {
        if (value == null || value.isBlank() || value.length() > MAX_IDENTIFIER_CHARACTERS)
            throw invalid(name + " must be a nonblank bounded identifier");
    }
    private static void positiveFactor(ExactValue value, String name) {
        range(value, ExactValue.ZERO, MAX_FACTOR, false, name);
    }
    private static void range(ExactValue value, ExactValue min, ExactValue max, boolean allowMinimum, String name) {
        Objects.requireNonNull(value, name);
        if (value.numerator().bitLength() > MAX_INPUT_RATIONAL_BITS || value.denominator().bitLength() > MAX_INPUT_RATIONAL_BITS)
            throw invalid(name + " exceeds the 256-bit input rational limit");
        int lower = value.compareTo(min);
        if (lower < 0 || (!allowMinimum && lower == 0) || value.compareTo(max) > 0)
            throw invalid(name + " out of quotation bounds");
    }
    private static IllegalArgumentException invalid(String message) { return new IllegalArgumentException(message); }
}
