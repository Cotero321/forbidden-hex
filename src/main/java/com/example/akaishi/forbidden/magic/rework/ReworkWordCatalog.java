package com.example.akaishi.forbidden.magic.rework;

import java.util.*;
import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Anchor;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Audience;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Layer;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Trigger;

/** v3.2语义权威目录（从 {@code data/forbidden_hex/engine/rework_words.json} 加载）；与旧51词显式分版，尚未暗接旧执行器。 */
public final class ReworkWordCatalog {
    public static final int SEMANTIC_VERSION = 3;
    public enum Category { EFFECT, DELIVERY, SHAPE, TIMING, MODIFIER, TARGET }

    public static boolean isTargetWord(String id) {
        Word word = byId(id);
        return word != null && word.category() == Category.TARGET;
    }
    public enum Axis { ATTACK, DEFENSE, UTILITY, NONE }
    public record Word(String id, String label, Category category, Axis axis, String base,
            String unit, int cost, int cooldownTicks, int windupTicks, int durationTicks,
            String defaultDelivery, int unlockTier, String explanation) {
        public boolean effect() { return category == Category.EFFECT; }
        /** 该词的全部附属属性，与本条定义写在同一处。 */
        public Traits traits() { return TABLE.get().traits().get(id); }
        public boolean has(Role role) { return traits().roles().contains(role); }
        public WordKey key() { return WordKey.of(label); }
    }
    /** 66 个词（v3_2 的 63 词 + v3_3 指向 3 词）的类型化名字；常量名与 id 后缀一致，label 与词表中文名一致，check() 校验一一对应。 */
    public enum WordKey {
        STRIKE("击"),
        BLAST("爆"),
        ERODE("蚀"),
        BIND("缚"),
        PRESS("压"),
        PULL("牵"),
        PUSH("斥"),
        HEAL("愈"),
        WARD("护"),
        SCREEN("屏"),
        GUARD_LINK("佑"),
        CLEANSE("净"),
        EMPOWER("强"),
        SIPHON("汲"),
        RECOIL("反"),
        WEAKEN("削"),
        SEVER("断"),
        SEAL("封"),
        SHIFT("折"),
        DECOY("影"),
        MARK("标"),
        SENSE("感"),
        CONCEAL("隐"),
        PROJECT("投"),
        CHANNEL("流"),
        ATTACH("附"),
        PLACE("置"),
        SWEEP("挥"),
        ORBIT("绕"),
        LINE("线"),
        SCATTER("散"),
        CURTAIN("幕"),
        RING("环"),
        VOLUME("域"),
        DOME("笼"),
        CHAIN("链"),
        VORTEX("旋"),
        WAVE("涛"),
        FALL("坠"),
        RISE("升"),
        RAIN("雨"),
        DELAY("延"),
        SUSTAIN("续"),
        TRIGGER("触"),
        ECHO("回"),
        BURST("连"),
        RAMP("渐"),
        QUICK("瞬"),
        PIERCE("贯"),
        BREACH("破"),
        RETURN("返"),
        BOUNCE("弹"),
        STEADY("稳"),
        CHARGE("蓄"),
        FORK("叉"),
        EXPAND("扩"),
        FOCUS("凝"),
        REACH("远"),
        HASTE("疾"),
        LINGER("滞"),
        WEIGHT("重"),
        GUIDE("引"),
        RESTRAIN("敛"),
        // v3_3 指向词（2026-11-27）。
        SELF("我"),
        YOU("你"),
        OTHER("他");
        private static final Map<String, WordKey> BY_LABEL = new HashMap<>();
        static { for (WordKey k : values()) BY_LABEL.put(k.label, k); }
        private final String label;
        WordKey(String label) { this.label = label; }
        public String label() { return label; }
        public Word word() { return byLabel(label); }
        /** 非词名（如投送族“自身”）返回 null。 */
        public static WordKey of(String label) { return label == null ? null : BY_LABEL.get(label); }
    }
    /** 主投送：6 个投送词、3 个投送族、无投送与模板专用复合送法；toString 返回中文名，用于诊断与对照输出。 */
    public enum MainDelivery {
        NONE(""), PROJECT(WordKey.PROJECT), CHANNEL(WordKey.CHANNEL), ATTACH(WordKey.ATTACH), PLACE(WordKey.PLACE),
        SWEEP(WordKey.SWEEP), ORBIT(WordKey.ORBIT), SELF("自身"), FRONT("前方定向"), SELF_PULSE("自身脉冲"),
        /** 折+影 原子模板的复合送法；只出现在规范化结果里，计划编译阶段拒绝。 */
        SHIFT_DECOY("自身折/原地置影");
        private static final Map<String, MainDelivery> BY_LABEL = new HashMap<>();
        static { for (MainDelivery d : values()) BY_LABEL.put(d.label, d); }
        private final String label;
        private final WordKey word;
        MainDelivery(String label) { this.label = label; this.word = null; }
        MainDelivery(WordKey word) { this.label = word.label(); this.word = word; }
        public String label() { return label; }
        /** 对应的投送词；投送族、无投送和模板送法返回 null。 */
        public WordKey word() { return word; }
        public boolean isEmpty() { return this == NONE; }
        public static MainDelivery of(String label) { return label == null ? null : BY_LABEL.get(label); }
        public static MainDelivery of(WordKey key) {
            if (key != null) for (MainDelivery d : values()) if (d.word == key) return d;
            return null;
        }
        public static MainDelivery require(String label) {
            MainDelivery d = of(label);
            if (d == null) throw new IllegalStateException("Unknown delivery " + label);
            return d;
        }
        @Override public String toString() { return label; }
    }
    /** 规范化器使用的空间与调度分组。 */
    public enum Role { GEOMETRY, SPECIAL_SPATIAL, MAIN_SCHEDULER, RAMP_HP, AREA }
    /** 视觉提示、可用投送（含自身/前方定向投送族）、效果最低冷却和分组；非效果词的投送与冷却为空/0。 */
    public record Traits(Anchor anchor, Trigger trigger, Audience audience, Layer layer,
                         Set<String> deliveries, int minimumCooldownTicks, Set<Role> roles) {
        public Traits { deliveries = Set.copyOf(deliveries); roles = Set.copyOf(roles); }
    }
    private record Entry(Word word, Traits traits) {}
    private record Catalog(Map<String, Word> words, Map<String, Word> labels, Map<String, Traits> traits) {}

    private static volatile List<String> builtinOrder;
    private static volatile Map<String, Category> builtinCategories;

    private static final ReloadableEngineTable<Catalog> TABLE = ReloadableEngineRegistry.register(
            "rework_words", "rework_words.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildCatalog(StartupTable.parse("rework_words.json", bytes,
                    66, ReworkWordCatalog::decode), strict),
            c -> c.words().size(), null);

    private ReworkWordCatalog() {}

    private static Catalog buildCatalog(List<Entry> entries, boolean strict) {
        Map<String, Word> words = new LinkedHashMap<>();
        Map<String, Word> labels = new LinkedHashMap<>();
        Map<String, Traits> traits = new LinkedHashMap<>();
        for (Entry entry : entries) {
            Word word = entry.word();
            if (words.putIfAbsent(word.id(), word) != null || labels.putIfAbsent(word.label(), word) != null) {
                throw new IllegalArgumentException("duplicate rework word " + word.id());
            }
            traits.put(word.id(), Objects.requireNonNull(entry.traits()));
        }
        Catalog catalog = new Catalog(
                Collections.unmodifiableMap(words),
                Collections.unmodifiableMap(labels),
                Collections.unmodifiableMap(traits));
        validateCatalog(catalog);
        List<String> order = List.copyOf(words.keySet());
        if (strict) {
            builtinOrder = order;
            Map<String, Category> cats = new LinkedHashMap<>();
            for (Word w : words.values()) cats.put(w.id(), w.category());
            builtinCategories = Map.copyOf(cats);
        } else {
            if (builtinOrder != null && !order.equals(builtinOrder)) {
                throw new IllegalArgumentException("rework_words.json override must keep exact 66 built-in word IDs and order");
            }
            if (builtinCategories != null) {
                for (Word w : words.values()) {
                    if (builtinCategories.get(w.id()) != w.category()) {
                        throw new IllegalArgumentException("rework_words.json override changed category for " + w.id());
                    }
                }
            }
        }
        return catalog;
    }
    private static Entry decode(StartupTable.Row row) {
        String id = row.location("id").toString();
        String label = row.text("label");
        Category category = row.choice("category", Category.class);
        Axis axis = row.choice("axis", Axis.class);
        String base = row.optionalText("base", "");
        String unit = row.optionalText("unit", "");
        int cost = row.nonNegativeInt("cost", 1000);
        int cooldownTicks = row.optionalNonNegativeInt("cooldown_ticks", 20000, 0);
        int windupTicks = row.optionalNonNegativeInt("windup_ticks", 2000, 0);
        int durationTicks = row.optionalNonNegativeInt("duration_ticks", 20000, 0);
        String defaultDelivery = row.optionalText("default_delivery", "");
        int unlockTier = row.count("unlock_tier", 4);
        String explanation = row.text("explanation");
        Anchor anchor = row.choice("anchor", Anchor.class);
        Trigger trigger = row.choice("trigger", Trigger.class);
        Audience audience = row.optionalChoice("audience", Audience.class, Audience.NEARBY);
        Layer layer = row.object("layer", fields -> new Layer(
                fields.text("primitive"),
                fields.nonNegativeDouble("size"),
                fields.nonNegativeDouble("width"),
                fields.nonNegativeInt("ticks", 20000),
                fields.nonNegativeInt("count", 1000)));
        Set<String> deliveries = new LinkedHashSet<>(row.optionalStrings("deliveries"));
        int minimumCooldown = row.optionalNonNegativeInt("minimum_cooldown_ticks", 20000, 0);
        Set<Role> roles = EnumSet.noneOf(Role.class);
        for (String roleName : row.optionalStrings("roles")) {
            try {
                roles.add(Role.valueOf(roleName));
            } catch (IllegalArgumentException invalid) {
                throw row.invalid("roles", "unknown Role " + roleName);
            }
        }
        return new Entry(
                new Word(id, label, category, axis, base, unit, cost, cooldownTicks, windupTicks,
                        durationTicks, defaultDelivery, unlockTier, explanation),
                new Traits(anchor, trigger, audience, layer, deliveries, minimumCooldown, roles));
    }
    /** 带某分组的全部中文词名。 */
    public static Set<String> labels(Role role) {
        Catalog catalog = TABLE.get();
        Set<String> labels = new LinkedHashSet<>();
        for (Word word : catalog.words().values()) {
            Traits traits = catalog.traits().get(word.id());
            if (traits != null && traits.roles().contains(role)) labels.add(word.label());
        }
        return Collections.unmodifiableSet(labels);
    }
    public static Word byId(String id) { return TABLE.get().words().get(id); }
    public static Word byLabel(String label) { return TABLE.get().labels().get(label); }
    public static Collection<Word> all() { return TABLE.get().words().values(); }
    public static void check() {
        validateCatalog(TABLE.get());
    }

    private static void validateCatalog(Catalog catalog) {
        Map<String, Word> words = catalog.words();
        Map<String, Word> labels = catalog.labels();
        Map<String, Traits> traitsMap = catalog.traits();
        if (words.size() != 66) throw new IllegalStateException("expected 66 rework words");
        int[] expected = {23, 6, 12, 7, 15, 3};
        for (Category category : Category.values()) {
            long count = words.values().stream().filter(w -> w.category() == category).count();
            if (count != expected[category.ordinal()]) throw new IllegalStateException("category count " + category);
        }
        if (WordKey.values().length != 66) throw new IllegalStateException("WordKey count");
        for (WordKey key : WordKey.values()) {
            Word word = labels.get(key.label());
            if (word == null || !word.id().equals("forbidden_hex:word_" + key.name().toLowerCase(Locale.ROOT)))
                throw new IllegalStateException("WordKey mismatch " + key);
        }
        for (Word word : words.values()) {
            if (word.key() == null) throw new IllegalStateException("word without WordKey " + word.id());
            Traits traits = traitsMap.get(word.id());
            if (traits == null) throw new IllegalStateException("missing traits " + word.id());
            if (word.effect() && (traits.deliveries().isEmpty() || traits.minimumCooldownTicks() <= 0))
                throw new IllegalStateException("effect traits incomplete " + word.id());
            if (!word.effect() && (!traits.deliveries().isEmpty() || traits.minimumCooldownTicks() != 0))
                throw new IllegalStateException("non-effect carries effect-only traits " + word.id());
            if (word.category() == Category.TARGET && (word.cost() != 0 || !word.defaultDelivery().isEmpty()))
                throw new IllegalStateException("target word carries a price or delivery " + word.id());
        }
        for (MainDelivery d : MainDelivery.values()) {
            if (d.word() != null) {
                Word bound = labels.get(d.word().label());
                if (bound == null || bound.category() != Category.DELIVERY)
                    throw new IllegalStateException("MainDelivery bound to non-delivery word " + d.name());
            }
        }
        for (Word word : words.values()) {
            if (word.category() == Category.DELIVERY && MainDelivery.of(word.key()) == null)
                throw new IllegalStateException("delivery word without MainDelivery " + word.id());
            if (!word.effect()) continue;
            MainDelivery d = MainDelivery.of(word.defaultDelivery());
            if (d == null || d == MainDelivery.NONE || d == MainDelivery.SHIFT_DECOY)
                throw new IllegalStateException("default delivery " + word.id());
            Traits traits = traitsMap.get(word.id());
            for (String support : traits.deliveries()) {
                MainDelivery x = MainDelivery.of(support);
                if (x == null || x == MainDelivery.NONE || x == MainDelivery.SHIFT_DECOY)
                    throw new IllegalStateException("supported delivery " + word.id() + " " + support);
            }
        }
    }
}
