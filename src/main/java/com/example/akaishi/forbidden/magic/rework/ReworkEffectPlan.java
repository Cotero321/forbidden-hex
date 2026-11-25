package com.example.akaishi.forbidden.magic.rework;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** World-free v3.2 effect quantities. A numeric plan is neither target permission nor payment.
 * Budgets are shared by all branches/targets; target-dependent resistance never reprices them.
 * Lifetime rounding drops incomplete ticks, without turning those fractions into a refund.
 */
public final class ReworkEffectPlan {
    public enum Mode { NORMAL, PREPAID_FIELD, FLOW }
    public enum Unit {
        DAMAGE_HP, HEAL_HP, ABSORPTION_HP, INTERCEPT_IP, TRANSFER_HP, EXTRA_OUTPUT_HP,
        MITIGATION_HP, COUNTER_HP, SLOW_RATIO_TICKS, CONTROL_POINTS, DISPLACEMENT_BLOCKS,
        ARMOR_POINT_TICKS, CLEANSE_POINTS, SEAL_LEVEL_POINTS, LIFETIME_TICKS, TARGET_TICKS
    }
    /** outputFactor is already G*W*S*I*Q_output*V, once. V must be excluded from unsupported
     * effects upstream. For FLOW, windowTicks is the FINAL frozen M*20 window (never doubled
     * here). PREPAID_FIELD receives its BASE window, optionally doubled by sustain to200.
     * NORMAL receives windowTicks=0. C is purchased capacity, never observed target count.
     */
    public record Request(ReworkWordCatalog.Word effect, ExactValue outputFactor, boolean sustain,
                          Mode mode, int targetCapacity, int windowTicks, int packageCount) {
        public Request {
            if (effect == null || !effect.effect() || ReworkWordCatalog.byId(effect.id()) != effect)
                throw invalid("Expected canonical v3 effect");
            boundedPositive(outputFactor, "output factor");
            if (outputFactor.compareTo(ExactValue.of(64)) > 0) throw invalid("Output factor beyond technical plan limit");
            Objects.requireNonNull(mode, "mode");
            range(targetCapacity, 1, 8, "purchased capacity");
            if (mode == Mode.NORMAL) {
                if (windowTicks != 0 || packageCount != 1) throw invalid("Normal effect has no field/package window");
            } else if (mode == Mode.FLOW) {
                range(packageCount, 1, 6, "flow packages");
                if (windowTicks != packageCount * 20) throw invalid("Flow window must equal frozen packages*20");
                if (!sustain && packageCount > 3) throw invalid("Long flow needs sustain");
            } else {
                range(windowTicks, 1, 200, "base field window");
                if (packageCount != 1) throw invalid("Prepaid field buys one shared package");
            }
        }
    }
    /** costShare is the component's fraction of the effect's unmodified K, not a unit conversion.
     * COMPONENT quantities are growth/hard-cap quantities before active sustain. Final lifetime
     * is explicit in Result; capacity-like components never refill when lifetime is extended.
     */
    public record Component(String id, Unit unit, ExactValue nominal, ExactValue usable,
                            ExactValue costShare) {
        public Component {
            Objects.requireNonNull(id, "component id"); Objects.requireNonNull(unit, "unit");
            boundedPositive(nominal, "component nominal");
            boundedPositive(usable, "component usable"); boundedPositive(costShare, "cost share");
            if (usable.compareTo(nominal) > 0 || costShare.compareTo(ExactValue.ONE) > 0)
                throw invalid("Invalid component cap/share");
        }
        public ExactValue usableRatio() { return usable.divide(nominal); }
    }
    /** nominal/usableBudget use the catalog's PRIMARY unit before active sustain. usableRatio
     * is the K-only hard-cap discount, always<=1. ledgerBudget is the final execution quantity:
     * lifetimes/target*ticks can grow with paid sustain, but shields/damage never refill.
     * Reflect additionally owns its COUNTER_HP component, separate from its mitigation ledger;
     * pressure owns two separately typed components. Never add their raw unlike-unit values.
     * planned_* parameters describe a C-way full-capacity allocation for UI/quotation. They
     * are not a state copy for each observed target: execution must divide the one purchased
     * quantity among its actual legal allocations and reroute each allocation within caps.
     * Fewer targets never changes the frozen quotation and never grants C complete budgets.
     */
    public record Result(ReworkWordCatalog.Word effect, Unit unit, ExactValue nominalBudget,
                         ExactValue usableBudget, ExactValue ledgerBudget, ExactValue usableRatio,
                         int baseDurationTicks, int finalDurationTicks, ExactValue durationCostFactor,
                         boolean sustainEffective, List<Component> components,
                         Map<String, ExactValue> parameters, List<String> caps) {
        public Result {
            components = List.copyOf(components); parameters = Map.copyOf(parameters); caps = List.copyOf(caps);
        }
        public boolean worldExecutable() { return false; }
    }
    private ReworkEffectPlan() {}

    public static Result compile(Request r) {
        Objects.requireNonNull(r, "request");
        String id = r.effect().id().substring("forbidden_hex:word_".length());
        Unit unit = unit(id);
        ExactValue nominal = ExactValue.decimal(r.effect().base()).multiply(r.outputFactor())
                .multiply(r.mode() == Mode.FLOW ? r.packageCount() : 1);
        ExactValue usable = nominal, ledger = nominal;
        int baseTicks = r.effect().durationTicks(), finalTicks = baseTicks;
        boolean sustainEffective = false;
        ExactValue durationCost = ExactValue.ONE;
        Map<String, ExactValue> p = new LinkedHashMap<>();
        List<Component> components = new ArrayList<>(); List<String> caps = new ArrayList<>();
        boolean windowed = r.mode() != Mode.NORMAL;
        if (id.equals("press") && windowed)
            throw invalid("Pressure has no v3.2 field/flow component executor contract");
        if (id.equals("shift") && r.targetCapacity() != 1)
            throw invalid("First-version shift purchases exactly one target");
        if ((id.equals("mark") || id.equals("decoy") || id.equals("conceal")) && r.targetCapacity() != 1)
            throw invalid("Lifetime effect creates one instance, not C copies");

        switch (id) {
            case "bind" -> {
                if (windowed) {
                    baseTicks = r.windowTicks();
                    finalTicks = finalWindow(r);
                    sustainEffective = r.sustain() && (r.mode() == Mode.FLOW ? r.packageCount() > 3 : finalTicks > baseTicks);
                    usable = SpellReworkMath.controlFieldBudget(nominal, r.targetCapacity(), finalTicks).usable();
                    p.put("local_slice_ticks", ExactValue.of(10));
                    p.put("maximum_strength_ratio", v(".65"));
                    caps.add("finite_field_control_integral_0.65*C*T");
                } else {
                    ExactValue perTarget = nominal.divide(r.targetCapacity());
                    baseTicks = ticks(perTarget.divide(v(".45")), 100);
                    finalTicks = extended(baseTicks, r.sustain(), 100);
                    sustainEffective = finalTicks > baseTicks;
                    usable = nominal.min(v(".65").multiply(r.targetCapacity()).multiply(finalTicks));
                    p.put("maximum_strength_ratio", v(".65"));
                    ExactValue strength = usable.divide(r.targetCapacity()).divide(finalTicks)
                            .min(baseTicks < 100 ? v(".45") : v(".65"));
                    p.put("planned_strength_ratio", strength);
                    // An incomplete lifetime tick must not be converted into early intensity.
                    // It remains unallocated in the ledger until discarded, without repricing.
                    p.put("planned_unallocated_ratio_ticks", usable.subtract(strength.multiply(r.targetCapacity()).multiply(finalTicks)));
                    caps.add("ordinary_bind_100_ticks_and_0.65_ratio");
                }
            }
            case "pull", "push" -> {
                usable = nominal.min(ExactValue.of(4L * r.targetCapacity()));
                p.put("session_per_target_maximum_blocks", ExactValue.of(4));
                caps.add("whole_session_displacement_4*C");
            }
            case "shift" -> {
                usable = nominal.min(ExactValue.of(8));
                p.put("per_target_maximum_blocks", ExactValue.of(8));
                caps.add("first_version_one_target_eight_blocks");
            }
            case "press" -> {
                ExactValue downNominal = nominal.divide(8); // 4 points * .25 blocks
                ExactValue slowNominal = nominal.multiply(5).divide(8); // 4 points *1.25 ratio*ticks
                ExactValue down = downNominal.min(v("1.5").multiply(r.targetCapacity()));
                baseTicks = ticks(slowNominal.divide(r.targetCapacity()).divide(v(".25")), 60);
                finalTicks = extended(baseTicks, r.sustain(), 60);
                sustainEffective = finalTicks > baseTicks;
                ExactValue slow = slowNominal.min(v(".35").multiply(r.targetCapacity()).multiply(finalTicks));
                components.add(new Component("downward", Unit.DISPLACEMENT_BLOCKS, downNominal, down, v(".5")));
                components.add(new Component("slow", Unit.SLOW_RATIO_TICKS, slowNominal, slow, v(".5")));
                // Explicit inverse conversions to the common control-point unit, not unlike-unit addition.
                usable = down.divide(v(".25")).add(slow.divide(v("1.25")));
                p.put("downward_point_to_blocks", v(".25"));
                p.put("slow_point_to_ratio_ticks", v("1.25"));
                p.put("maximum_slow_ratio", v(".35"));
                p.put("maximum_downward_blocks_per_target", v("1.5"));
                caps.add("pressure_fixed_half_components_and_separate_caps");
            }
            case "weaken" -> {
                baseTicks = ticks(nominal.divide(r.targetCapacity()).divide(4), 120);
                finalTicks = extended(baseTicks, r.sustain(), 120);
                sustainEffective = finalTicks > baseTicks;
                p.put("target_original_armor_fraction_limit", v(".5"));
                ExactValue armor = nominal.divide(r.targetCapacity()).divide(finalTicks);
                if (baseTicks < 120) armor = armor.min(ExactValue.of(4));
                p.put("planned_armor_points_per_target", armor);
                p.put("planned_unallocated_armor_point_ticks", nominal.subtract(armor.multiply(r.targetCapacity()).multiply(finalTicks)));
                caps.add("target_armor_50_percent_checked_at_execution_no_repricing");
            }
            case "mark", "decoy", "conceal" -> {
                int cap = id.equals("mark") ? 400 : 200;
                usable = nominal.min(ExactValue.of(cap));
                baseTicks = ticks(usable, cap);
                finalTicks = extended(baseTicks, r.sustain(), cap);
                sustainEffective = finalTicks > baseTicks;
                ledger = ExactValue.of(finalTicks);
                p.put("fixed_instance_count", ExactValue.ONE);
                caps.add("lifetime_" + cap + "_ticks");
            }
            case "sense" -> {
                usable = nominal.min(ExactValue.of(120L * r.targetCapacity()));
                baseTicks = ticks(usable.divide(r.targetCapacity()), 120);
                finalTicks = extended(baseTicks, r.sustain(), 120);
                sustainEffective = finalTicks > baseTicks;
                // C is frozen/purchased. Sustain cannot quietly raise target count to8.
                ledger = usable.multiply(finalTicks).divide(baseTicks).min(ExactValue.of(120L*r.targetCapacity()));
                p.put("purchased_target_capacity", ExactValue.of(r.targetCapacity()));
                p.put("maximum_target_count", ExactValue.of(8));
                p.put("requires_line_of_sight", ExactValue.ONE);
                caps.add("sense_purchased_C_times_120_ticks");
            }
            case "recoil" -> {
                ExactValue counterNominal = r.outputFactor().multiply(2)
                        .multiply(r.mode()==Mode.FLOW ? r.packageCount() : 1);
                ExactValue counter = counterNominal.min(ExactValue.of(4));
                components.add(new Component("mitigation", Unit.MITIGATION_HP, nominal, nominal, v(".75")));
                components.add(new Component("counter", Unit.COUNTER_HP, counterNominal, counter, v(".25")));
                baseTicks = 20; finalTicks = 20; // v3.2 fixed window;30 is safety-only, not hidden growth.
                p.put("mitigation_ratio", v(".25"));
                p.put("counter_maximum_count", ExactValue.ONE);
                caps.add("recoil_single_counter_four_hp_fixed_twenty_ticks");
            }
            default -> { }
        }

        // Field/flow owns the single schedule. It must not also attach a complete trailing state.
        if (windowed && !id.equals("bind")) {
            baseTicks = r.windowTicks(); finalTicks = finalWindow(r);
            sustainEffective = r.sustain() && (r.mode()==Mode.FLOW ? r.packageCount()>3 : finalTicks>baseTicks);
            if (unit==Unit.LIFETIME_TICKS || unit==Unit.TARGET_TICKS)
                throw invalid("Lifetime-owned effect needs a dedicated instance schedule, not field/flow pulses");
        } else if (!windowed && !specialDuration(id)) {
            int cap = switch(id) {
                case "erode", "ward", "screen", "guard_link", "empower" -> 200;
                // No new gameplay ceiling is inferred for seal; its declared40 doubles once.
                case "seal" -> 80;
                default -> baseTicks;
            };
            finalTicks = extended(baseTicks, r.sustain(), cap);
            sustainEffective = finalTicks > baseTicks;
        }
        if (components.isEmpty()) components.add(new Component("primary", unit, nominal, usable, ExactValue.ONE));
        if (unit!=Unit.LIFETIME_TICKS && unit!=Unit.TARGET_TICKS) ledger = usable;
        ExactValue ratio = ExactValue.ZERO, totalShare = ExactValue.ZERO;
        for (Component component:components) {
            totalShare=totalShare.add(component.costShare());
            ratio=ratio.add(component.costShare().multiply(component.usableRatio()));
        }
        if (!totalShare.equals(ExactValue.ONE)) throw new IllegalStateException("Component price shares must sum to one");
        if (!windowed && baseTicks>0 && finalTicks>baseTicks && !id.equals("erode"))
            durationCost=SpellReworkMath.costSqrt(ExactValue.of(finalTicks,baseTicks));
        // Erode/field pulses only spread a fixed payload over a longer allocation window.
        if (id.equals("siphon")) {
            p.put("heal_actual_damage_ratio", v(".25"));
            p.put("session_heal_cap_hp", ExactValue.of(2));
        }
        if (id.equals("empower")) p.put("extra_output_ratio", v(".20"));
        if (id.equals("guard_link")) p.put("transfer_ratio", v(".30"));
        if (id.equals("erode")) {
            p.put("healing_suppression_ratio", v(".20"));
            p.put("has_trailing_dot", windowed ? ExactValue.ZERO : ExactValue.ONE);
        }
        return new Result(r.effect(), unit, nominal, usable, ledger, ratio, baseTicks, finalTicks,
                durationCost, sustainEffective, components, p, caps);
    }

    private static int finalWindow(Request r) {
        return r.mode()==Mode.FLOW ? r.windowTicks() : extended(r.windowTicks(),r.sustain(),200);
    }
    private static boolean specialDuration(String id) {
        return switch(id) {case "bind","press","weaken","mark","decoy","conceal","sense","recoil" -> true; default -> false;};
    }
    private static int extended(int base, boolean sustain, int cap) {
        return base==0 ? 0 : Math.min(cap, sustain ? Math.multiplyExact(base,2) : base);
    }
    /** Exact floor has the specified integer-boundary behavior without binary epsilon. */
    private static int ticks(ExactValue value, int cap) {
        int floor=value.numerator().divide(value.denominator()).min(java.math.BigInteger.valueOf(cap)).intValueExact();
        if (floor<1) throw invalid("Effect has no complete usable lifetime tick");
        return floor;
    }
    private static Unit unit(String id) {
        return switch(id) {
            case "strike","blast","erode","siphon" -> Unit.DAMAGE_HP;
            case "heal" -> Unit.HEAL_HP;
            case "ward" -> Unit.ABSORPTION_HP;
            case "screen" -> Unit.INTERCEPT_IP;
            case "guard_link" -> Unit.TRANSFER_HP;
            case "empower" -> Unit.EXTRA_OUTPUT_HP;
            case "recoil" -> Unit.MITIGATION_HP;
            case "bind" -> Unit.SLOW_RATIO_TICKS;
            case "press" -> Unit.CONTROL_POINTS;
            case "pull","push","shift" -> Unit.DISPLACEMENT_BLOCKS;
            case "weaken" -> Unit.ARMOR_POINT_TICKS;
            case "cleanse","sever" -> Unit.CLEANSE_POINTS;
            case "seal" -> Unit.SEAL_LEVEL_POINTS;
            case "mark","decoy","conceal" -> Unit.LIFETIME_TICKS;
            case "sense" -> Unit.TARGET_TICKS;
            default -> throw invalid("No numeric route for effect");
        };
    }
    private static void range(int value,int min,int max,String name) {
        if(value<min || value>max)throw invalid(name+" out of bounds");
    }
    private static void boundedPositive(ExactValue value,String name) {
        if(value==null || value.signum()<=0 || value.numerator().abs().bitLength()>256 || value.denominator().bitLength()>256)
            throw invalid("Invalid "+name);
    }
    private static ExactValue v(String token) {return ExactValue.decimal(token);}
    private static IllegalArgumentException invalid(String message) {return new IllegalArgumentException(message);}
}
