package com.example.akaishi.forbidden.magic.table;

import com.example.akaishi.forbidden.engine.StartupTable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * <b>E 表</b>：效果语义的静态表（20 条 · 设计记忆 §19.5 + §23.3）。
 *
 * <p>这是魔法侧所有表的<b>依赖根之一</b>：词表引它的 id，公式读它的基准，
 * {@code E × X} 合法性校验（§21.4）也以它的 id 集为域。
 *
 * <p><b>为什么用 {@link LinkedHashMap} 且插入序固定</b>：调试命令与自检器的输出要可 diff，
 * 顺序一旦随运行变化就没法比对。{@link Collections#unmodifiableMap} 包一层，
 * 任何运行时改动直接抛异常 —— 静态表就该是不可变的。
 *
 * <p><b>数值来源</b>：19 条沿用 §8.2 的基准（{@code BREAK} 三拆共用原 18 号的基准，
 * 不新增基准行 —— §20.4）；{@code WARD} 为 v10 新增，**无历史原语对应**，
 * 其基准按"与 {@code BOOST} 的治疗等量"取 6 HP，**属首轮提案，待 P4 实算标定**。
 */
public final class MagicEffectTable {

    private static final Set<String> KNOWN_EFFECTS = Set.of(
            MagicIds.Effect.DAMAGE, MagicIds.Effect.BREAK_UNLOCK, MagicIds.Effect.BREAK_TERMINATE,
            MagicIds.Effect.BREAK_SHIELD, MagicIds.Effect.MOVE, MagicIds.Effect.TELEPORT,
            MagicIds.Effect.BIND, MagicIds.Effect.WEAKEN, MagicIds.Effect.MIND,
            MagicIds.Effect.BOOST, MagicIds.Effect.WARD, MagicIds.Effect.SENSE,
            MagicIds.Effect.CONCEAL, MagicIds.Effect.SUMMON, MagicIds.Effect.FIELD,
            MagicIds.Effect.GATHER, MagicIds.Effect.LINK, MagicIds.Effect.TEMPORAL,
            MagicIds.Effect.VESSEL, MagicIds.Effect.TOLL);

    private static final Map<String, MagicEffectDef> BY_ID;

    static {
        var entries = StartupTable.load("magic_effects.json", KNOWN_EFFECTS.size(), MagicEffectTable::decode);
        Map<String, MagicEffectDef> m = new LinkedHashMap<>();
        for (var entry : entries) {
            m.put(entry.id(), entry);
        }
        BY_ID = Collections.unmodifiableMap(m);
    }

    private static MagicEffectDef decode(StartupTable.Row row) {
        String id = row.id();
        if (!KNOWN_EFFECTS.contains(id)) {
            throw row.invalid("id", "unknown effect");
        }
        return new MagicEffectDef(
                id,
                row.text("label"),
                row.count("cost", 10_000),
                row.positive("base_p"),
                row.choice("unit", MagicEffectDef.Unit.class),
                row.text("quantum_text"),
                row.nonNegative("duration"),
                row.nonNegative("radius"),
                row.choice("trend", MagicEffectDef.Trend.class),
                row.has("rule") ? row.text("rule") : "",
                row.choice("category", MagicEffectDef.Category.class));
    }

    private MagicEffectTable() {
    }

    /** 全表（插入序固定，供自检 / 调试遍历） */
    public static Map<String, MagicEffectDef> all() {
        return BY_ID;
    }

    /** 按 id 取定义；未知 id 返回 {@code null}（调用方决定回退口径） */
    public static MagicEffectDef get(String id) {
        return BY_ID.get(id);
    }

    /** 表内条目数（自检断言用） */
    public static int size() {
        return BY_ID.size();
    }
}
