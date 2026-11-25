package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

import static com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog.*;

/** Immutable exact three-part context for the v3.2 planner, deliberately not a world executor.
 * The caller supplies a single authoritative third-submission snapshot; this class does not
 * count casts, mutate items, grant variants or mix values from legacy WandPartDef.
 */
public final class ReworkWandProfile {
    public enum Source {
        SAN("san"), LIFE("life"), DARK("dark"), WHITE("white");
        private final String id;
        Source(String id) { this.id = id; }
        public String id() { return id; }
        public static Source require(String id) {
            for (Source source : values()) if (source.id.equals(id)) return source;
            throw new IllegalArgumentException("Unknown v3.2 source " + id);
        }
    }
    public enum Scope { MIND, HEAL, DEBUFF, DEFENSE }
    public enum PlanCapability {
        HEMISPHERE, FORWARD_CONE, TWO_TICK_FORCE, SAN_SCATTER_REDUCTION,
        HEAL_REDISTRIBUTION, BLACK_EYE_ERODE_SPLIT, CYCLE_REFUND, OVERFLOW,
        PERPETUAL_EMPTY_POOL_REGEN, TIDAL_REGEN, THIRD_COOLDOWN, THIRD_DEFENSE_POWER
    }
    /** Cooldown/windup factors here cover parts only. Plan-level ink-CD, G(N), quick and
     * minimum-tick checks remain separate; radius/range still need delivery/shape hard limits.
     */
    public record EffectContext(ReworkWordCatalog.Word effect, Source source, Ink wordInk,
                                Set<Scope> scopes, ExactValue efficacy, ExactValue power,
                                ExactValue thirdDefenseFactor, ExactValue wandOutputFactor,
                                ExactValue sourceOutputFactor, ExactValue inkOutputFactor,
                                ReworkPriceQuote.WordFactors wordCostFactors,
                                ExactValue rawCooldownFactor, ExactValue cooldownFactor,
                                ExactValue rawWindupFactor, ExactValue windupFactor,
                                ExactValue radiusFactor, ExactValue rangeFactor,
                                boolean thirdSubmissionSnapshot) {
        public EffectContext { scopes = Set.copyOf(scopes); }
        public ExactValue outputFactorBeforeGrowthAndCharge() {
            return wandOutputFactor.multiply(sourceOutputFactor).multiply(inkOutputFactor);
        }
        /** Excludes geometry/black-eye explicit structure fees, coverage and duration. */
        public ExactValue totalWordCostFactor() { return wordCostFactors.totalFactor(); }
    }
    /** Raw K or attributed raw F before source/parts. Never pass paid/discounted prices here. */
    public record InkCooldownWeight(String inkId, ExactValue rawCostU) {
        public InkCooldownWeight {
            requireInk(inkId);
            Objects.requireNonNull(rawCostU, "rawCostU");
            if (rawCostU.signum() < 0 || rawCostU.compareTo(ExactValue.of(1_000_000)) > 0
                    || rawCostU.numerator().bitLength() > 256 || rawCostU.denominator().bitLength() > 256)
                throw new IllegalArgumentException("Invalid raw ink-CD weight");
        }
    }
    private static final Set<String> MIND = Set.of("bind", "press", "pull", "push", "sever", "seal",
            "shift", "decoy", "mark", "sense", "conceal");
    private static final Set<String> HEAL = Set.of("heal", "siphon");
    private static final Set<String> DEFENSE = Set.of("ward", "screen", "guard_link", "cleanse", "empower", "recoil");
    private final List<Part> parts;
    private final ExactValue efficacy;
    private final Set<PlanCapability> capabilities;

    private ReworkWandProfile(Part tip, Part handle, Part core) {
        if (tip.kind() != Kind.TIP || handle.kind() != Kind.HANDLE || core.kind() != Kind.CORE)
            throw new IllegalArgumentException("Expected exactly TIP, HANDLE, CORE in that order");
        parts = List.of(tip, handle, core);
        ExactValue e = ExactValue.ONE;
        for (Part part : parts) e = e.add(part.value(Stat.EFFICACY).subtract(ExactValue.ONE));
        efficacy = e;
        EnumSet<PlanCapability> planned = EnumSet.noneOf(PlanCapability.class);
        for (Part part : parts) {
            switch (part.id().substring("forbidden_hex:".length())) {
                case "forbidden_hex_wand_tip_wide" -> planned.add(PlanCapability.HEMISPHERE);
                case "forbidden_hex_wand_tip_sharp" -> planned.add(PlanCapability.FORWARD_CONE);
                case "forbidden_hex_wand_handle_bone" -> planned.add(PlanCapability.TWO_TICK_FORCE);
                case "forbidden_hex_wand_handle_cycle" -> planned.add(PlanCapability.CYCLE_REFUND);
                case "forbidden_hex_wand_core_san" -> planned.add(PlanCapability.SAN_SCATTER_REDUCTION);
                case "forbidden_hex_wand_core_life" -> planned.add(PlanCapability.HEAL_REDISTRIBUTION);
                case "forbidden_hex_wand_core_dark" -> planned.add(PlanCapability.BLACK_EYE_ERODE_SPLIT);
                case "forbidden_hex_wand_core_tidal" -> planned.add(PlanCapability.TIDAL_REGEN);
                default -> { }
            }
            if (part.flags().contains(Flag.OVERFLOW_TO_EXTRA)) planned.add(PlanCapability.OVERFLOW);
            if (part.flags().contains(Flag.MAIN_REGEN_DOUBLE_WHEN_EXTRA_EMPTY))
                planned.add(PlanCapability.PERPETUAL_EMPTY_POOL_REGEN);
            if (part.has(Stat.THIRD_COOLDOWN)) planned.add(PlanCapability.THIRD_COOLDOWN);
            if (part.has(Stat.THIRD_POWER)) planned.add(PlanCapability.THIRD_DEFENSE_POWER);
        }
        capabilities = Set.copyOf(planned);
    }
    public static ReworkWandProfile of(String tipId, String handleId, String coreId) {
        return new ReworkWandProfile(requirePart(tipId), requirePart(handleId), requirePart(coreId));
    }
    public List<Part> parts() { return parts; }
    public ExactValue efficacy() { return efficacy; }
    public Set<PlanCapability> planCapabilities() { return capabilities; }
    public boolean connectedToWorldExecutor() { return false; }

    public EffectContext effect(String effectId, String sourceId, String wordInkId, boolean thirdSubmission) {
        ReworkWordCatalog.Word effect = ReworkWordCatalog.byId(effectId);
        if (effect == null || !effect.effect()) throw new IllegalArgumentException("Expected known v3.2 effect ID " + effectId);
        Source source = Source.require(sourceId);
        Ink ink = requireInk(wordInkId);
        if (ink.id().equals("xing") && source != Source.SAN)
            throw new IllegalArgumentException("Astral ink requires san source");
        String key = effect.id().substring("forbidden_hex:word_".length());
        Set<Scope> scopes = scopes(effect);
        ExactValue power = ExactValue.ONE;
        for (Part part : parts) {
            if (part.sourceId().equals(source.id()) && part.has(Stat.POWER)
                    && scopes.stream().anyMatch(s -> s.name().equalsIgnoreCase(part.powerScope())))
                power = power.add(part.value(Stat.POWER).subtract(ExactValue.ONE));
        }
        power = power.min(v("1.25"));
        ExactValue thirdDefense = thirdSubmission && scopes.contains(Scope.DEFENSE)
                ? product(Stat.THIRD_POWER) : ExactValue.ONE;
        ExactValue wandOutput = efficacy.multiply(power).multiply(thirdDefense).clamp(v(".75"), v("2.20"));
        List<ExactValue> costFactors = new ArrayList<>();
        ExactValue cd = ExactValue.ONE;
        for (Part part : parts) {
            addIfPresent(costFactors, part, Stat.COST);
            if (part.sourceId().equals(source.id())) addIfPresent(costFactors, part, Stat.SOURCE_COST);
            if (effect.axis() == ReworkWordCatalog.Axis.ATTACK) addIfPresent(costFactors, part, Stat.ATTACK_COST);
            if (effect.axis() == ReworkWordCatalog.Axis.DEFENSE) addIfPresent(costFactors, part, Stat.DEFENSE_COST);
            if (part.inkId().equals(ink.id())) addIfPresent(costFactors, part, Stat.INK_COST);
            cd = cd.multiply(part.value(Stat.COOLDOWN));
            if (part.sourceId().equals(source.id())) cd = cd.multiply(part.value(Stat.SOURCE_COOLDOWN));
            if (effect.axis() == ReworkWordCatalog.Axis.ATTACK) cd = cd.multiply(part.value(Stat.ATTACK_COOLDOWN));
            if (effect.axis() == ReworkWordCatalog.Axis.DEFENSE) cd = cd.multiply(part.value(Stat.DEFENSE_COOLDOWN));
            if (thirdSubmission) cd = cd.multiply(part.value(Stat.THIRD_COOLDOWN));
        }
        ExactValue sourceOutput = switch (source) {
            case SAN -> scopes.contains(Scope.MIND) ? v("1.10") : ExactValue.ONE;
            case LIFE -> key.equals("heal") || key.equals("siphon") || key.equals("ward") ? v("1.10") : ExactValue.ONE;
            case DARK -> axisFactor(effect.axis(), "1.15", ".95");
            case WHITE -> axisFactor(effect.axis(), ".95", "1.15");
        };
        ExactValue windup = product(Stat.CAST_TIME);
        return new EffectContext(effect, source, ink, scopes, efficacy, power, thirdDefense, wandOutput,
                sourceOutput, ExactValue.ONE, new ReworkPriceQuote.WordFactors(costFactors,
                sourceCost(source, effect.axis(), ink.id()), ink.cost()), cd, cd.clamp(v(".50"), v("2.00")),
                windup, windup.clamp(v(".50"), v("1.50")), product(Stat.RADIUS), product(Stat.RANGE), thirdSubmission);
    }
    /** Scope sets are exhaustive for all 23 effects. Multiple membership never duplicates a POWER entry. */
    public static Set<Scope> scopes(ReworkWordCatalog.Word effect) {
        if (effect == null || !effect.effect() || ReworkWordCatalog.byId(effect.id()) != effect)
            throw new IllegalArgumentException("Expected catalog effect");
        String key = effect.id().substring("forbidden_hex:word_".length());
        EnumSet<Scope> found = EnumSet.noneOf(Scope.class);
        if (MIND.contains(key)) found.add(Scope.MIND);
        if (HEAL.contains(key)) found.add(Scope.HEAL);
        if (effect.axis() == ReworkWordCatalog.Axis.ATTACK) found.add(Scope.DEBUFF);
        if (DEFENSE.contains(key)) found.add(Scope.DEFENSE);
        return Set.copyOf(found);
    }
    /** One uniform plan ink-CD factor; feed normalized active K/F contributions, each exactly once.
     * Each owner's raw F share may be separate. At most 2 effects + 16 structures x 2 owners.
     */
    public static ExactValue weightedInkCooldown(List<InkCooldownWeight> contributions) {
        if (contributions == null || contributions.isEmpty() || contributions.size() > 34)
            throw new IllegalArgumentException("Ink-CD needs 1..34 active raw-price contributions");
        ExactValue total = ExactValue.ZERO, weighted = ExactValue.ZERO;
        for (InkCooldownWeight contribution : List.copyOf(contributions)) {
            total = total.add(contribution.rawCostU());
            weighted = weighted.add(contribution.rawCostU().multiply(requireInk(contribution.inkId()).cooldown()));
        }
        if (total.signum() <= 0) throw new IllegalArgumentException("Ink-CD needs positive raw price");
        return weighted.divide(total);
    }
    /** Explicit variant quote only. The planner must additionally validate delivery/shape and selection. */
    public ExactValue selectedGeometryStructureFactor(PlanCapability geometry) {
        if ((geometry != PlanCapability.HEMISPHERE && geometry != PlanCapability.FORWARD_CONE)
                || !capabilities.contains(geometry)) throw new IllegalArgumentException("Unavailable geometry variant");
        return v("1.10");
    }
    /** Explicit erode-attributed structure item, not an extra automatic effect or output multiplier. */
    public ExactValue selectedBlackEyeExtraCostU() {
        if (!capabilities.contains(PlanCapability.BLACK_EYE_ERODE_SPLIT))
            throw new IllegalArgumentException("Black-eye part absent");
        return ExactValue.of(8);
    }
    private static ExactValue sourceCost(Source source, ReworkWordCatalog.Axis axis, String ink) {
        ExactValue factor = source == Source.LIFE ? v(".90") : ExactValue.ONE;
        if (source == Source.DARK) {
            if (axis == ReworkWordCatalog.Axis.DEFENSE) factor = factor.multiply(v("1.10"));
            if (ink.equals("an")) factor = factor.multiply(v(".90"));
            if (ink.equals("yao")) factor = factor.multiply(v("1.15"));
        } else if (source == Source.WHITE) {
            if (axis == ReworkWordCatalog.Axis.ATTACK) factor = factor.multiply(v("1.10"));
            if (ink.equals("yao")) factor = factor.multiply(v(".90"));
            if (ink.equals("an")) factor = factor.multiply(v("1.15"));
        }
        return factor;
    }
    private static ExactValue axisFactor(ReworkWordCatalog.Axis axis, String attack, String defense) {
        return axis == ReworkWordCatalog.Axis.ATTACK ? v(attack)
                : axis == ReworkWordCatalog.Axis.DEFENSE ? v(defense) : ExactValue.ONE;
    }
    private static void addIfPresent(List<ExactValue> factors, Part part, Stat stat) {
        if (part.has(stat)) factors.add(part.value(stat));
    }
    private ExactValue product(Stat stat) {
        ExactValue value = ExactValue.ONE;
        for (Part part : parts) value = value.multiply(part.value(stat));
        return value;
    }
    private static ExactValue v(String value) { return ExactValue.decimal(value); }
}
