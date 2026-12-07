package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.akaishi.forbidden.magic.rework.ReworkSpellNormalizer.*;

/** Calls the real frontend; no legacy execution, player permissions or world state is simulated. */
public final class ReworkSpellNormalizerSelfCheck {
    private ReworkSpellNormalizerSelfCheck() {}

    public static void run() {
        Result strike = normal("击");
        Result explicitStrike = normal("投+击");
        require(strike.effectiveWordCount() == 1 && strike.mainDelivery() == MainDelivery.PROJECT, "Strike implicit projectile");
        require(strike.normalizedWords().equals(explicitStrike.normalizedWords()), "Explicit default must not buy N");
        require(explicitStrike.deliveryWasExplicit(), "Remember explicit delivery syntax");
        require(normal("愈").effectiveWordCount() == 1 && normal("愈").mainDelivery() == MainDelivery.SELF, "Self heal default");
        require(normal("投+愈").effectiveWordCount() == 2, "Projectile heal changes behavior");
        Result repeated = normal("投+击+击+投");
        require(repeated.effectiveWordCount() == 1 && has(repeated, Kind.SYNONYM), "Duplicate IDs and words merge");
        require(normal("爆").normalizedWords().equals(normal("投+爆+域").normalizedWords()), "Blast volume synonym");
        require(normal("投+击+散").normalizedWords().equals(normal("投+击+散+叉").normalizedWords()), "Scatter fork synonym");
        require(normal("绕+击+叉").effectiveWordCount() == 3, "Orbit fork is not a default synonym");
        require(normal("forbidden_hex:word_strike").normalizedWords().equals(strike.normalizedWords()), "Full ID lookup");
        require(normal("击").normalizedWords().equals(normal("击击投").normalizedWords()), "Compact Chinese input");

        invalid("投+破+连", Kind.MISSING_CONDITION);
        invalid("投+置+击", Kind.HARD_CONFLICT);
        invalid("投+爆+扩+凝", Kind.HARD_CONFLICT);
        invalid("投+击+疾+滞", Kind.HARD_CONFLICT);
        invalid("击+瞬+蓄", Kind.HARD_CONFLICT);
        invalid("置+护+域+环", Kind.HARD_CONFLICT);
        invalid("爆+域+环", Kind.HARD_CONFLICT);
        invalid("爆+域+笼", Kind.HARD_CONFLICT);
        rejected("置+爆+域+坠"); // Preserve 域 until the special-footprint conflict is checked.
        invalid("击+稳", Kind.MISSING_CONDITION);
        invalid("愈+远", Kind.MISSING_CONDITION);
        invalid("护+破", Kind.MISSING_CONDITION);
        invalid("击+续", Kind.MISSING_CONDITION);
        invalid("击+渐", Kind.MISSING_CONDITION);
        invalid("护+渐", Kind.HARD_CONFLICT);
        invalid("置+击+触", Kind.MISSING_CONDITION);
        invalid("分+击", Kind.INVALID_INPUT); // Not a v3 word or an approved alias.
        invalid("ji+击", Kind.INVALID_INPUT); // Do not silently reinterpret old IDs.
        invalid("击+愈+护", Kind.HARD_CONFLICT);
        invalid("流+击+线+续+渐+稳+远+敛+蓄", Kind.HARD_CONFLICT);

        rejected("投+击+贯+返"); rejected("投+击+返+弹");
        rejected("投+击+链+散"); rejected("置+爆+旋");
        rejected("置+蚀+旋+连"); rejected("置+击+延+回");
        rejected("流+护"); rejected("投+屏"); rejected("附+击+引");
        require(normal("击+愈").semanticStatus() == SemanticStatus.INCOMPLETE, "Mixed defaults cannot be guessed");
        require(normal("投+击+愈").semanticStatus() == SemanticStatus.INCOMPLETE, "Mixed phases must be explicit");
        Result mixed = normalize(new Request(List.of("投", "击", "愈"), Map.of("击", 0, "愈", 0), Set.of()));
        require(mixed.semanticStatus() == SemanticStatus.NORMALIZED && mixed.effectiveWordCount() == 3, "Explicit simultaneous mixed front-end structure");
        Result missingDelivery = normalize(new Request(List.of("击", "蚀"), Map.of("击", 0, "蚀", 0), Set.of()));
        require(missingDelivery.semanticStatus() == SemanticStatus.INCOMPLETE, "Even matching mixed defaults require an explicit main delivery");
        Result mixedDefault = normalize(new Request(List.of("投", "击", "蚀"), Map.of("击", 0, "蚀", 0), Set.of()));
        require(mixedDefault.effectiveWordCount() == 2, "An explicit shared default does not buy N");
        Result orphanStage = normalize(new Request(List.of("击"), Map.of("击", 1), Set.of()));
        require(orphanStage.semanticStatus() == SemanticStatus.INVALID, "No hidden stage zero");
        Result threeStages = normalize(new Request(List.of("击"), Map.of("击", 2), Set.of()));
        require(threeStages.semanticStatus() == SemanticStatus.INVALID, "At most two stages");

        // Exact documented positive structures. They still require a new typed executor and permissions.
        for (String example : List.of("流+击+线+续+渐+稳+远+敛", "置+蚀+旋", "置+蚀+旋+续", "置+愈+雨",
                "置+护+域", "置+屏+笼", "投+愈+链", "反+瞬", "置+爆+延", "投+爆+回", "爆+环", "置+爆+坠",
                "投+击+弹+散", "护+续", "蚀+续", "投+击+连+渐", "置+击+涛+滞")) {
            Result result = normal(example);
            require(result.semanticStatus() == SemanticStatus.NORMALIZED, "Documented structure: " + example);
            require(result.firstVersionStatus() != FirstVersionStatus.REJECTED_BY_DESIGN, "Documented first-version allowance: " + example);
            require(!result.executable() && result.executionStatus() == ExecutionStatus.NOT_CONNECTED, "Never claim executor availability");
        }
        require(normal("流+击+线+续+渐+稳+远+敛").effectiveWordCount() == 8, "Eight effective words");
        require(normal("折+影").template() == Template.SHIFT_DECOY, "Atomic escape template");
        require(normal("置+影+触+爆").template() == Template.DECOY_HIT_BLAST, "Decoy hit trigger template");
        require(normal("附+标+触+爆").template() == Template.MARK_HIT_BLAST, "Mark hit trigger template");
        require(normal("置+爆+触").semanticStatus() == SemanticStatus.NORMALIZED, "Region entry trap");

        Result rampMixed = normalize(new Request(List.of("流", "击", "愈", "渐"), Map.of("击", 0, "愈", 0), Set.of()));
        require(rampMixed.semanticStatus() == SemanticStatus.INCOMPLETE, "Mixed ramp needs explicit effect binding");
        Result rampBound = normalize(new Request(List.of("流", "击", "愈", "渐"), Map.of("击", 0, "愈", 0), Set.of("愈")));
        require(rampBound.semanticStatus() == SemanticStatus.NORMALIZED
                && rampBound.rampEffects().equals(Set.of("forbidden_hex:word_heal")), "Mixed ramp binds HP only");
        Result rampUnsupported = normalize(new Request(List.of("投", "击", "护", "渐"), Map.of("击", 0, "护", 0), Set.of("护")));
        require(rampUnsupported.semanticStatus() == SemanticStatus.INVALID, "Ramp cannot bind shield capacity");

        Result permutation = normal("敛+远+稳+渐+续+线+击+流");
        require(permutation.normalizedWords().equals(normal("流+击+线+续+渐+稳+远+敛").normalizedWords()), "Word order does not create phases");
        require(normalize(Collections.nCopies(65, "击")).semanticStatus() == SemanticStatus.INVALID, "Raw input bounded before normalization");
        require(normalizeText("击".repeat(4097)).semanticStatus() == SemanticStatus.INVALID, "Text length bounded");
        List<String> nullToken = new ArrayList<>(); nullToken.add(null);
        require(normalize(nullToken).semanticStatus() == SemanticStatus.INVALID, "Null token gets a diagnostic");
        require(normalizeText(null).semanticStatus() == SemanticStatus.INVALID, "Null text gets a diagnostic");
        require(normalize(List.of("x".repeat(129))).semanticStatus() == SemanticStatus.INVALID, "Token length bounded");

        // v3_3 指向词 (2026-11-27): kept out of the plan words; never buys growth, ink or price.
        require(normal("击").target() == TargetMode.DEFAULT, "No target word keeps the default");
        require(normal("我愈").target() == TargetMode.SELF && normal("我愈").mainDelivery() == MainDelivery.SELF
                && normal("我愈").normalizedWords().equals(normal("愈").normalizedWords()) && normal("我愈").effectiveWordCount() == 1, "我 is not a plan word");
        require(normal("我感").mainDelivery() == MainDelivery.SELF_PULSE, "我 keeps the self-pulse default of 感");
        require(normal("投他击").target() == TargetMode.OTHER && normal("投他击").normalizedWords().equals(normal("投击").normalizedWords()), "他 is not a plan word");
        require(normal("附你击").target() == TargetMode.YOU && normal("附你击").semanticStatus() == SemanticStatus.NORMALIZED, "你 on 附");
        invalid("我投愈", Kind.HARD_CONFLICT); invalid("我你愈", Kind.HARD_CONFLICT); invalid("我置愈域", Kind.HARD_CONFLICT);
        invalid("他愈", Kind.MISSING_CONDITION); invalid("你感", Kind.MISSING_CONDITION);
        rejected("我击"); rejected("你投击散"); rejected("你投击贯"); rejected("你绕击");
        rejected("他屏"); rejected("他置影"); rejected("我折影");
    }

    public static void main(String[] args) {
        run();
        System.out.println("ReworkSpellNormalizerSelfCheck passed (frontend only; execution not checked)");
    }

    private static Result normal(String text) { return normalizeText(text); }
    private static boolean has(Result result, Kind kind) { return result.diagnostics().stream().anyMatch(d -> d.kind() == kind); }
    private static void invalid(String text, Kind kind) {
        Result result = normal(text);
        require(result.semanticStatus() == SemanticStatus.INVALID && result.effectiveWordCount() == 0 && has(result, kind), "Expected invalid: " + text);
    }
    private static void rejected(String text) {
        Result result = normal(text);
        require(result.firstVersionStatus() == FirstVersionStatus.REJECTED_BY_DESIGN && result.effectiveWordCount() == 0, "Expected unsupported: " + text);
    }
    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException("[ReworkSpellNormalizer] " + reason);
    }
}
