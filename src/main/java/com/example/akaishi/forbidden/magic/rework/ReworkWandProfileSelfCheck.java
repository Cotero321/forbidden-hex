package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

import static com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog.*;
import static com.example.akaishi.forbidden.magic.rework.ReworkWandProfile.*;

/** Pure context/quotation checks. No item NBT, cast, third-cast counter or world is exercised. */
public final class ReworkWandProfileSelfCheck {
    private ReworkWandProfileSelfCheck() {}
    public static void run() {
        check(allParts().size() == 129 && allInks().size() == 11, "129 material parts and 11 inks");
        check(parts(Kind.TIP).size() == 40 && parts(Kind.HANDLE).size() == 36 && parts(Kind.CORE).size() == 53,
                "TIP/HANDLE/CORE coverage");
        Set<String> ids = new HashSet<>();
        Set<String> inks = new HashSet<>();
        for (Part part : allParts()) {
            check(part.id().startsWith("forbidden_hex:forbidden_hex_wand_") && ids.add(part.id()), "Formal unique registry IDs");
            check(requirePart(part.id()) == part, "Catalog resolution");
            check(!part.has(Stat.EFFICACY) && !part.has(Stat.POWER), "v2 parts use spell power, not E/POWER");
            check(part.value(Stat.SPELL_POWER).signum() >= 0, "Spell power is additive and non-negative");
            if (!part.inkId().isEmpty()) { requireInk(part.inkId()); inks.add(part.inkId()); }
            if (!part.sourceId().isEmpty()) Source.require(part.sourceId());
        }
        check(inks.size() == 11, "Material parts cover all 11 semantic inks");

        ReworkWandProfile basic = profile("copper", "wood", "string");
        EffectContext basicStrike = context(basic, "strike", "san", "hun", false);
        check(basic.efficacy().equals(ExactValue.ONE) && basicStrike.wandOutputFactor().equals(ExactValue.ONE), "No E on v2 parts");
        check(basic.spellPower().equals(v(".056")), "Spell power sums tip+handle+core");
        check(basicStrike.wordCostFactors().rawPartProduct().equals(v(".968")), "Copper COST");
        check(!basic.connectedToWorldExecutor(), "Pure planner context");

        ReworkWandProfile sourceTip = profile("moonshadow_silver", "wood", "string");
        check(context(sourceTip, "strike", "san", "hun", false).wordCostFactors().rawPartProduct().equals(v(".94")), "SOURCE_COST on matching source");
        check(context(sourceTip, "strike", "life", "hun", false).wordCostFactors().rawPartProduct().equals(ExactValue.ONE), "SOURCE_COST off on other source");
        ReworkWandProfile inkTip = profile("storm_copper", "wood", "string");
        check(context(inkTip, "strike", "san", "ju", false).wordCostFactors().rawPartProduct().equals(v(".925")), "Matched INK_COST once");
        check(context(inkTip, "strike", "san", "chi", false).wordCostFactors().rawPartProduct().equals(ExactValue.ONE), "Other word ink gets no tip discount");
        ReworkWandProfile attackTip = profile("molten_steel", "wood", "string");
        check(context(attackTip, "strike", "san", "hun", false).wordCostFactors().rawPartProduct().equals(v(".97")), "Attack axis cost");
        check(context(attackTip, "ward", "white", "hun", false).wordCostFactors().rawPartProduct().equals(v("1.015")), "Attack trait taxes defense");

        ReworkWandProfile sage = profile("sage_alloy_active", "sage_hide_active", "sage_brocade_active");
        EffectContext sageStrike = context(sage, "strike", "dark", "hun", false);
        check(sage.spellPower().equals(v(".45")), "Apex spell power .20+.25");
        check(sageStrike.wordCostFactors().rawPartProduct().equals(v(".592704")), "Apex COST product");
        check(sageStrike.rawCooldownFactor().equals(v(".7056")), "Apex COOLDOWN product");

        int mind = 0, heal = 0, debuff = 0, defense = 0, effects = 0;
        for (ReworkWordCatalog.Word word : ReworkWordCatalog.all()) if (word.effect()) {
            Set<Scope> scopes = scopes(word);
            if (scopes.contains(Scope.MIND)) mind++;
            if (scopes.contains(Scope.HEAL)) heal++;
            if (scopes.contains(Scope.DEBUFF)) debuff++;
            if (scopes.contains(Scope.DEFENSE)) defense++;
            effects++;
        }
        check(effects == 23 && mind == 11 && heal == 2 && debuff == 10 && defense == 6, "Exhaustive typed effect scope sets");
        check(context(basic, "bind", "san", "hun", false).sourceOutputFactor().equals(v("1.10")), "SAN mind bias");
        check(context(basic, "strike", "san", "hun", false).sourceOutputFactor().equals(ExactValue.ONE), "SAN not all attacks");
        check(context(basic, "ward", "life", "hun", false).sourceOutputFactor().equals(v("1.10")), "Life source ward bias");
        check(context(basic, "screen", "life", "hun", false).sourceOutputFactor().equals(ExactValue.ONE), "Life not all defense");
        check(context(basic, "ward", "dark", "an", false).wordCostFactors().sourceFactor().equals(v(".99")), "Dark defense and an price multiply outside clamp");
        check(context(basic, "strike", "white", "yao", false).wordCostFactors().sourceFactor().equals(v(".99")), "White attack and yao price multiply outside clamp");
        check(weightedInkCooldown(List.of(new InkCooldownWeight("ju", v("80")), new InkCooldownWeight("yuan", v("18"))))
                .equals(v("94.64").divide(98)), "Ink CD weighted by original effect/structure prices");

        rejects(() -> ReworkWandProfile.of("forbidden_hex_wand_tip_chi", "forbidden_hex_wand_handle_wood", "forbidden_hex_wand_core_string"), "Semantic ink is not registry suffix");
        rejects(() -> ReworkWandProfile.of("forbidden_hex_wand_handle_wood", "forbidden_hex_wand_tip_copper", "forbidden_hex_wand_core_string"), "Exact ordered slots");
        rejects(() -> ReworkWandProfile.of("forbidden_hex_wand_tip_copper", "forbidden_hex_wand_handle_wood", "forbidden_hex_wand_core_rate_rough"), "Retired v1 part rejected");
        rejects(() -> requirePart("other:forbidden_hex_wand_tip_copper"), "Wrong namespace");
        rejects(() -> context(basic, "strike", "water", "hun", false), "Unknown source");
        rejects(() -> context(basic, "strike", "san", "gale", false), "Registry ink alias rejected");
        rejects(() -> context(basic, "strike", "life", "xing", false), "Astral source restriction");
        rejects(() -> basic.effect(id("project"), "san", "hun", false), "Non-effect rejected");
        rejects(() -> basic.selectedGeometryStructureFactor(PlanCapability.HEMISPHERE), "Missing geometry part");
        rejects(basic::selectedBlackEyeExtraCostU, "Missing black-eye part");
        rejects(() -> weightedInkCooldown(List.of(new InkCooldownWeight("hun", ExactValue.ZERO))), "Zero ink-CD denominator");
        rejects(() -> weightedInkCooldown(Collections.nCopies(35, new InkCooldownWeight("hun", ExactValue.ONE))), "Ink-CD bounded list");
        combinationChecks();
    }
    private static void combinationChecks() {
        ExactValue minP = ExactValue.of(100), maxP = ExactValue.ZERO;
        int combinations = 0;
        for (Part tip : parts(Kind.TIP)) for (Part handle : parts(Kind.HANDLE)) for (Part core : parts(Kind.CORE)) {
            ReworkWandProfile profile = of(tip.id(), handle.id(), core.id());
            minP = minP.min(profile.spellPower()); maxP = maxP.max(profile.spellPower()); combinations++;
        }
        check(combinations == 40 * 36 * 53, "All tip/handle/core combinations build");
        check(minP.equals(v(".056")) && maxP.equals(v(".548")), "Wand spell power range .056...548");
        List<Part> tips = parts(Kind.TIP);
        for (Part tip : List.of(tips.get(0), tips.get(tips.size() - 1)))
            for (Part handle : parts(Kind.HANDLE)) for (Part core : parts(Kind.CORE)) {
                ReworkWandProfile profile = of(tip.id(), handle.id(), core.id());
                for (String[] selected : new String[][]{{"strike", "san"}, {"heal", "life"}, {"ward", "white"}}) {
                    EffectContext context = context(profile, selected[0], selected[1], "hun", false);
                    check(context.wordCostFactors().partFactor().compareTo(v(".55")) >= 0
                            && context.wordCostFactors().partFactor().compareTo(v("2.50")) <= 0, "Part cost clamp");
                    check(context.cooldownFactor().compareTo(v(".5")) >= 0 && context.cooldownFactor().compareTo(v("2.0")) <= 0, "Part CD clamp");
                }
            }
    }
    public static void main(String[] args) {
        run();
        System.out.println("ReworkWandProfileSelfCheck passed (exact context only; world/counters not checked)");
    }
    private static ReworkWandProfile profile(String tip, String handle, String core) {
        return of("forbidden_hex_wand_tip_" + tip, "forbidden_hex_wand_handle_" + handle, "forbidden_hex_wand_core_" + core);
    }
    private static String id(String key) { return "forbidden_hex:word_" + key; }
    private static EffectContext context(ReworkWandProfile profile, String effect, String source, String ink, boolean third) {
        return profile.effect(id(effect), source, ink, third);
    }
    private static ExactValue v(String value) { return ExactValue.decimal(value); }
    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException("[ReworkWandProfile] " + message);
    }
    private static void rejects(Runnable action, String message) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new IllegalStateException("[ReworkWandProfile] Invalid input accepted: " + message);
    }
}
