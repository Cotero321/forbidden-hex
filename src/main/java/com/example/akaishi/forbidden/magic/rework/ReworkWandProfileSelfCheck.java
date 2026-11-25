package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

import static com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog.*;
import static com.example.akaishi.forbidden.magic.rework.ReworkWandProfile.*;

/** Pure context/quotation checks. No item NBT, cast, third-cast counter or world is exercised. */
public final class ReworkWandProfileSelfCheck {
    private ReworkWandProfileSelfCheck() {}
    public static void run() {
        check(allParts().size() == 68 && allInks().size() == 11, "68 parts and 11 inks");
        check(parts(Kind.TIP).size() == 31 && parts(Kind.HANDLE).size() == 20 && parts(Kind.CORE).size() == 17,
                "TIP/HANDLE/CORE coverage");
        Set<String> ids = new HashSet<>();
        Set<String> inks = new HashSet<>();
        for (Part part : allParts()) {
            check(part.id().startsWith("forbidden_hex:forbidden_hex_wand_") && ids.add(part.id()), "Formal unique registry IDs");
            check(requirePart(part.id()) == part, "Catalog resolution");
            check(part.has(Stat.EFFICACY) && part.value(Stat.EFFICACY).compareTo(ExactValue.ONE) > 0, "Every row has new E");
            if (!part.inkId().isEmpty()) { requireInk(part.inkId()); inks.add(part.inkId()); }
            if (!part.sourceId().isEmpty()) Source.require(part.sourceId());
        }
        check(inks.size() == 11, "All 11 tips mapped to distinct semantic inks");
        check(requirePart("forbidden_hex_wand_tip_ink_ember").inkId().equals("chi")
                && requirePart("forbidden_hex_wand_tip_ink_astral").inkId().equals("xing"), "Ink semantic vs part IDs");

        ReworkWandProfile basic = profile("copper", "wood", "rate_rough");
        EffectContext basicStrike = context(basic, "strike", "san", "hun", false);
        check(basic.efficacy().equals(v("1.22")) && basicStrike.wandOutputFactor().equals(v("1.22")), "Additive E and basic W");
        check(basicStrike.totalWordCostFactor().equals(v("1.06")) && basicStrike.cooldownFactor().equals(v(".88")), "Basic cost/CD");
        check(v("6").multiply(basicStrike.wandOutputFactor()).equals(v("7.32")), "Basic output 7.32HP before G/Q");
        check(v("80").multiply(basicStrike.totalWordCostFactor()).ceilPriceIntExact() == 85, "Basic 85U");
        check(!basic.connectedToWorldExecutor(), "Pure planner context");

        ReworkWandProfile close = profile("close", "wood", "convert_perfect");
        EffectContext life = context(close, "strike", "life", "ju", false);
        check(life.wordCostFactors().rawPartProduct().equals(v(".481"))
                && life.wordCostFactors().partFactor().equals(v(".55")), "Full product clamped only once");
        check(v("80").multiply(life.totalWordCostFactor()).ceilPriceIntExact() == 37, "Life/ju 37U not 44");
        check(context(close, "heal", "white", "hun", false).totalWordCostFactor().multiply(100).ceilPriceIntExact() == 55,
                "Exact white hun heal 55U");
        ReworkWandProfile inkTip = profile("ink_gale", "wood", "rate_rough");
        check(context(inkTip, "strike", "san", "ju", false).wordCostFactors().rawPartProduct().equals(v(".8268")), "Matched INK_COST once");
        check(context(inkTip, "strike", "san", "chi", false).wordCostFactors().rawPartProduct().equals(v("1.06")), "Other word ink gets no tip discount");

        ReworkWandProfile specialized = profile("source_life", "life_perfect", "life");
        EffectContext matching = context(specialized, "heal", "life", "hun", false);
        check(matching.power().equals(v("1.25")), "Source POWER contributions add then cap");
        check(context(specialized, "ward", "life", "hun", false).power().equals(ExactValue.ONE), "Life heal specialization excludes ward");
        EffectContext mismatching = context(specialized, "heal", "white", "hun", false);
        check(mismatching.power().equals(ExactValue.ONE) && mismatching.efficacy().equals(specialized.efficacy()), "E global, POWER source-limited");
        check(mismatching.wordCostFactors().rawPartProduct().equals(ExactValue.ONE), "SOURCE_COST disabled on other source");
        check(mismatching.cooldownFactor().equals(v("1.06")), "Global core CD remains on other source");
        ReworkWandProfile dark = profile("source_dark", "wood", "dark");
        check(context(dark, "strike", "white", "hun", false).wordCostFactors().rawPartProduct().equals(v(".92")), "Dark core global cost remains across sources");
        check(context(dark, "strike", "white", "hun", false).cooldownFactor().equals(v(".82")), "Dark global CD remains across sources");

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
        check(context(basic, "ward", "life", "hun", false).sourceOutputFactor().equals(v("1.10")), "Life source ward bias distinct from heal POWER");
        check(context(basic, "screen", "life", "hun", false).sourceOutputFactor().equals(ExactValue.ONE), "Life not all defense");
        check(context(basic, "ward", "dark", "an", false).wordCostFactors().sourceFactor().equals(v(".99")), "Dark defense and an price multiply outside clamp");
        check(context(basic, "strike", "white", "yao", false).wordCostFactors().sourceFactor().equals(v(".99")), "White attack and yao price multiply outside clamp");

        ReworkWandProfile bulwark = profile("copper", "wood", "bulwark");
        check(context(bulwark, "ward", "white", "hun", true).thirdDefenseFactor().equals(v("1.15")), "Third defense only");
        check(context(bulwark, "strike", "dark", "hun", true).thirdDefenseFactor().equals(ExactValue.ONE), "Third attack unchanged");
        check(context(bulwark, "heal", "life", "hun", true).thirdDefenseFactor().equals(ExactValue.ONE), "Heal not in defense POWER scope");
        check(context(bulwark, "ward", "white", "hun", false).thirdDefenseFactor().equals(ExactValue.ONE), "No persistent third bonus");
        ReworkWandProfile collapse = profile("copper", "wood", "collapse");
        check(context(collapse, "strike", "dark", "hun", true).rawCooldownFactor().equals(v(".45"))
                && context(collapse, "strike", "dark", "hun", true).cooldownFactor().equals(v(".50")), "Third CD inside part-CD clamp");
        check(context(collapse, "strike", "dark", "hun", false).cooldownFactor().equals(v(".6")), "Ordinary collapse CD");
        check(context(collapse, "ward", "white", "hun", true).wordCostFactors().partFactor().equals(v("1.3")), "Defense cost is effect-local");

        check(weightedInkCooldown(List.of(new InkCooldownWeight("ju", v("80")), new InkCooldownWeight("yuan", v("18"))))
                .equals(v("94.64").divide(98)), "Ink CD weighted by original effect/structure prices");
        check(profile("wide", "bone", "dark").selectedGeometryStructureFactor(PlanCapability.HEMISPHERE).equals(v("1.10")), "Geometry cost explicit");
        check(profile("wide", "bone", "dark").selectedBlackEyeExtraCostU().equals(ExactValue.of(8)), "Black-eye 8U explicit");
        check(profile("wide", "bone", "dark").planCapabilities().contains(PlanCapability.TWO_TICK_FORCE), "Behavior capability retained");
        check(profile("far", "wood", "domain_perfect").effect(id("strike"), "dark", "hun", false).rangeFactor().equals(v("1.131")), "Range multiplies before world cap");
        check(context(profile("wide", "wood", "domain_perfect"), "ward", "white", "hun", false).radiusFactor().equals(v("2.2475")), "Radius product before world cap");

        rejects(() -> ReworkWandProfile.of("forbidden_hex_wand_tip_chi", "forbidden_hex_wand_handle_wood", "forbidden_hex_wand_core_rate"), "Semantic ink is not registry suffix");
        rejects(() -> ReworkWandProfile.of("forbidden_hex_wand_handle_wood", "forbidden_hex_wand_tip_copper", "forbidden_hex_wand_core_rate"), "Exact ordered slots");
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
        ExactValue minE = ExactValue.of(100), maxE = ExactValue.ZERO, maxW = ExactValue.ZERO;
        String[][] contexts = {{"strike", "san"}, {"bind", "san"}, {"heal", "life"}, {"strike", "dark"}, {"ward", "white"}};
        int combinations = 0, checkedContexts = 0;
        for (Part tip : parts(Kind.TIP)) for (Part handle : parts(Kind.HANDLE)) for (Part core : parts(Kind.CORE)) {
            ReworkWandProfile profile = of(tip.id(), handle.id(), core.id());
            minE = minE.min(profile.efficacy()); maxE = maxE.max(profile.efficacy()); combinations++;
            for (String[] selected : contexts) for (boolean third : new boolean[]{false, true}) {
                EffectContext context = context(profile, selected[0], selected[1], "hun", third);
                ExactValue w = context.wandOutputFactor(); maxW = maxW.max(w); checkedContexts++;
                check(w.compareTo(v(".75")) >= 0 && w.compareTo(v("2.20")) <= 0, "Output clamp");
                check(context.wordCostFactors().partFactor().compareTo(v(".55")) >= 0
                        && context.wordCostFactors().partFactor().compareTo(v("2.50")) <= 0, "Part cost clamp");
            }
        }
        check(combinations == 10540 && checkedContexts == 105400, "All parts across five source/scope contexts and third snapshots");
        check(minE.equals(v("1.22")) && maxE.equals(v("1.66")), "E range 1.22..1.66");
        check(maxW.equals(v("2.1528")), "Published context maximum W=2.1528");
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
