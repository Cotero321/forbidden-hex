package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import net.minecraft.network.chat.Component;

import java.util.*;

/**
 * 铭刻台的新核（SemanticVersion=3）校验（2026-11-28 接入）。选词与雕刻共用这一份，和法杖施法走同一个归一化器，
 * 避免「刻得进去、施放不出来」。
 *
 * <p>台上没有法杖，所以这里只做世界无关的部分：归一化、逐词墨和组合支持。部件参数、价格、目标、射程
 * 仍由施法时的编译器与执行器判定。刻印台在选择与雕刻时另行检查玩家已学的词。
 */
public final class ReworkInscription {
    private ReworkInscription() {}

    // Neutral parts have no optional variants. Use them only to resolve the execution shape before spending ink.
    private static final ReworkWandProfile BASIC = ReworkWandProfile.of("forbidden_hex_wand_tip_copper",
            "forbidden_hex_wand_handle_wood", "forbidden_hex_wand_core_string");

    /** 新词表 id（按目录定义顺序）。 */
    public static List<String> wordIds() {
        List<String> ids = new ArrayList<>();
        for (var w : ReworkWordCatalog.all()) ids.add(w.id());
        return List.copyOf(ids);
    }

    public static boolean known(String id) { return id != null && ReworkWordCatalog.byId(id) != null; }

    public static List<String> withTarget(List<String> words, String target) {
        if (target.isEmpty()) return words;
        List<String> result = new ArrayList<>(words);
        result.add(target);
        return result;
    }

    /** A draft can supply its delivery later. Never insert the trial word into the saved slots or ink map. */
    public static Component draftIssue(List<String> words) {
        Component basic = wordIssue(words);
        if (basic != null) return basic;
        List<String> tokens = tokens(words);
        if (tokens.isEmpty()) return null;
        var issue = draftConflict(tokens);
        if (issue == null || issue.kind() != ReworkSpellNormalizer.Kind.FIRST_VERSION_UNSUPPORTED
                || tokens.stream().anyMatch(id -> ReworkWordCatalog.byId(id).category() == ReworkWordCatalog.Category.DELIVERY)
                || tokens.stream().filter(id -> !ReworkWordCatalog.isTargetWord(id)).count() >= MagicCoreItem.SLOTS)
            return issue == null ? null : refused(issue);
        List<String> trial = new ArrayList<>(tokens);
        for (var word : ReworkWordCatalog.all()) {
            if (word.category() != ReworkWordCatalog.Category.DELIVERY) continue;
            trial.add(word.id());
            if (draftConflict(trial) == null) return null;
            trial.remove(trial.size() - 1);
        }
        return refused(issue);
    }

    private static ReworkSpellNormalizer.Diagnostic draftConflict(List<String> tokens) {
        var result = ReworkSpellNormalizer.normalize(new ReworkSpellNormalizer.Request(tokens));
        for (var d : result.diagnostics()) {
            if (d.kind() == ReworkSpellNormalizer.Kind.MISSING_CONDITION) continue;
            if (d.blocksNormalization() || d.kind() == ReworkSpellNormalizer.Kind.FIRST_VERSION_UNSUPPORTED)
                return d;
        }
        return null;
    }

    /** Kept in draft slot order. Only words kept by the normalizer carry an ink in the product. */
    public record Engraving(Component issue, List<String> slotInks) {
        public Engraving { slotInks = List.copyOf(slotInks); }
    }

    public static Component engraveIssue(List<String> words, List<String> inks) {
        return engraving(words, inks).issue();
    }

    /** Validate the draft and resolve the ink bindings used for both payment and the product. */
    public static Engraving engraving(List<String> words, List<String> inks) {
        Component basic = wordIssue(words);
        if (basic != null) return new Engraving(basic, List.of());
        List<String> tokens = tokens(words);
        if (tokens.isEmpty()) return new Engraving(null, Collections.nCopies(words.size(), ""));
        var result = ReworkSpellNormalizer.normalize(new ReworkSpellNormalizer.Request(tokens));
        if (result.semanticStatus() != ReworkSpellNormalizer.SemanticStatus.NORMALIZED
                || result.firstVersionStatus() == ReworkSpellNormalizer.FirstVersionStatus.REJECTED_BY_DESIGN) {
            var first = result.diagnostics().stream().filter(ReworkSpellNormalizer.Diagnostic::blocksNormalization).findFirst()
                    .or(() -> result.diagnostics().stream().findFirst());
            return new Engraving(first.map(ReworkInscription::refused).orElse(key("fail.words")), List.of());
        }
        for (var d : result.diagnostics())
            if (d.kind() == ReworkSpellNormalizer.Kind.FIRST_VERSION_UNSUPPORTED)
                return new Engraving(refused(d), List.of());
        Map<String, String> bindings = new LinkedHashMap<>();
        for (var word : result.normalizedWords()) bindings.put(word.id(), "");
        List<String> slotInks = new ArrayList<>(words.size());
        for (int i = 0; i < words.size(); i++) {
            String ink = "";
            if (bindings.containsKey(words.get(i))) {
                ink = i < inks.size() ? inks.get(i) : "";
                if (ink == null || MagicInkTable.get(ink) == null)
                    return new Engraving(key("fail.no_ink"), List.of());
                bindings.put(words.get(i), ink);
            }
            slotInks.add(ink);
        }
        // SAN accepts every ink. The table separately checks the real core source and inventory.
        try {
            var request = new ReworkPlanCompiler.Request(new ReworkSpellNormalizer.Request(tokens),
                    BASIC, "san", bindings, Map.of(), 0, 0, ExactValue.ZERO, false, Set.of());
            if (!ReworkCorePlans.supported(ReworkPlanCompiler.compile(request)))
                return new Engraving(ReworkCorePlans.unsupported(), List.of());
        } catch (IllegalArgumentException invalid) {
            return new Engraving(key("fail.rework_refused", invalid.getMessage()), List.of());
        }
        return new Engraving(null, slotInks);
    }

    private static Component wordIssue(List<String> words) {
        Set<String> seen = new HashSet<>();
        for (String w : words) {
            if (w == null || w.isEmpty()) continue;
            if (!known(w)) return key("fail.words");
            if (!seen.add(w)) return key("fail.dup");
        }
        return null;
    }

    private static List<String> tokens(List<String> words) {
        List<String> out = new ArrayList<>();
        for (String w : words) if (w != null && !w.isEmpty()) out.add(w);
        return out;
    }

    private static Component refused(ReworkSpellNormalizer.Diagnostic d) {
        String text = (d.reason() + " " + d.suggestion()).strip();
        return key("fail.rework_refused", text);
    }

    private static Component key(String suffix, Object... args) {
        return Component.translatable("gui.forbidden_hex.inscription." + suffix, args);
    }
}
