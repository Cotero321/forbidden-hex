package com.example.akaishi.forbidden.sound;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 词魔法音效（2026-11-25 用户试听通过的 46 条，素材为 CC0/CC-BY 实录，见 THIRD_PARTY_AUDIO.md）。
 * <p>事件名 {@code spell.word.<cue>}，资源在 {@code assets/forbidden_hex/sounds/spell/word/}；
 * 效果词与投送词的 cue 名等于 {@link ReworkWordCatalog.WordKey} 常量名的小写，其余为共用阶段声。
 * 试听用的 combo 是起手→附→击三条的连续示例，不单独注册。
 */
public final class WordSoundCatalog {
    public static final String PREFIX = "spell.word.";
    /** 23 个效果词 + 6 个投送词。 */
    public static final List<String> WORD_CUES = List.of(
            "strike", "blast", "erode", "bind", "press", "pull", "push", "heal", "ward", "screen", "guard_link",
            "cleanse", "empower", "siphon", "recoil", "weaken", "sever", "seal", "shift", "decoy", "mark", "sense",
            "conceal", "project", "channel", "attach", "place", "sweep", "orbit");
    /** 17 条共用阶段声。 */
    public static final List<String> PHASE_CUES = List.of(
            "windup", "hold_charge", "release", "obstructed", "resisted", "cancel", "channel_loop", "channel_pulse",
            "channel_stop", "ward_absorb", "ward_break", "ward_fade", "trigger_arm", "bounce_wall", "return_turn",
            "recoil_retaliate", "siphon_restore");
    private static final List<String> CUES = createCues();
    private static final Set<String> KNOWN = Set.copyOf(CUES);

    private WordSoundCatalog() { }

    private static List<String> createCues() {
        var all = new ArrayList<String>(WORD_CUES);
        all.addAll(PHASE_CUES);
        if (all.size() != 46 || Set.copyOf(all).size() != 46) throw new IllegalStateException("word sound cues must be 46 unique names");
        return Collections.unmodifiableList(all);
    }

    public static List<String> cues() { return CUES; }
    public static boolean has(String cue) { return cue != null && KNOWN.contains(cue); }
    public static String event(String cue) { return PREFIX + cue; }

    public static List<String> events() {
        var events = new ArrayList<String>(CUES.size());
        for (String cue : CUES) events.add(event(cue));
        return Collections.unmodifiableList(events);
    }

    /** 词表 id（如 {@code forbidden_hex:word_guard_link}）对应的词音效；没有专属音效的词返回 null。 */
    public static String forWordId(String wordId) {
        var word = wordId == null ? null : ReworkWordCatalog.byId(wordId);
        return word == null ? null : forKey(word.key());
    }

    /** 中文词名（如投送词“投”）对应的词音效；投送族和无投送返回 null。 */
    public static String forLabel(String label) {
        return forKey(ReworkWordCatalog.WordKey.of(label));
    }

    private static String forKey(ReworkWordCatalog.WordKey key) {
        if (key == null) return null;
        String cue = key.name().toLowerCase(Locale.ROOT);
        return WORD_CUES.contains(cue) ? cue : null;
    }

    /** 自检：每个效果词与投送词都有音效，且 cue 名与词表常量一致。 */
    public static List<String> inspect() {
        var failures = new ArrayList<String>();
        int matched = 0;
        for (var word : ReworkWordCatalog.all()) {
            var category = word.category();
            if (category != ReworkWordCatalog.Category.EFFECT && category != ReworkWordCatalog.Category.DELIVERY) continue;
            String cue = forWordId(word.id());
            if (cue == null) failures.add("Missing word sound: " + word.id());
            else matched++;
        }
        if (matched != WORD_CUES.size()) failures.add("Word sound count " + matched + " != " + WORD_CUES.size());
        return failures;
    }
}
