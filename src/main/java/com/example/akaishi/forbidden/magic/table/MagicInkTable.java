package com.example.akaishi.forbidden.magic.table;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * <b>墨表</b>：11 种内置墨的静态表（设计记忆 §3.1）。
 *
 * <p><b>⚠ 混墨（{@code 混}）的随机尚未实现</b>：§3.1 定它的消耗倍率在 {@code 0.6~1.5}、
 * 冷却在 {@code 2~6s} 之间随机。当前表里填的是<b>区间中值占位</b>（消耗 1.00 / 冷却 4.0s），
 * 随机化落点在结算层（未排期）。区间常量见 {@link #HUN_COST_MIN} 等。
 *
 * <p><b>识别色是本表新增的一列</b>：设计记忆 §3.1 只有属性与四数值列，没有颜色。
 * 但墨色是<b>跨系统共用色</b>（法阵每层染色、投射物着色、HUD、手册条目），
 * 不在此处锁死，各子系统就会各选一套而"撞脸"（违 RULES §7「不同体系必须可区分」）。
 * 故本轮<b>首轮锁定</b>，**色值待美术阶段复核，改这一处即全系统生效**。
 *
 * <p><b>为什么行序不是设计记忆的书写序</b>：按"解锁梯队"排（§10：Lv1 炽/壤/飓 →
 * Lv2 蔓/蚀 → Lv3 序/混 → Lv4 渊 → Lv5 耀/黯 → Lv6 星），调试输出与手册目录即可同序。
 */
public final class MagicInkTable {

    /** 混墨的消耗倍率随机区间（§3.1；**随机化尚未实现**，当前取中值） */
    public static final float HUN_COST_MIN = 0.60f;
    public static final float HUN_COST_MAX = 1.50f;
    /** 混墨的冷却随机区间（秒 · §3.1；**随机化尚未实现**，当前取中值） */
    public static final float HUN_COOLDOWN_MIN = 2.0f;
    public static final float HUN_COOLDOWN_MAX = 6.0f;

    private static final List<String> EXPECTED_ORDER = List.of(
            MagicIds.Ink.CHI, MagicIds.Ink.RANG, MagicIds.Ink.JU,
            MagicIds.Ink.MAN, MagicIds.Ink.SHI,
            MagicIds.Ink.XU, MagicIds.Ink.HUN,
            MagicIds.Ink.YUAN,
            MagicIds.Ink.YAO, MagicIds.Ink.AN,
            MagicIds.Ink.XING);

    /** 表序（= 插入序 = 解锁梯队序）：粒子形态等按下标取资源的场合必须用它对齐 */
    private static final List<String> ORDER = EXPECTED_ORDER;

    private static final ReloadableEngineTable<Map<String, MagicInkDef>> TABLE = ReloadableEngineRegistry.register(
            "magic_inks", "magic_inks.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildSnapshot(StartupTable.parse("magic_inks.json", bytes,
                    EXPECTED_ORDER.size(), MagicInkTable::decode)),
            Map::size, null);

    private static Map<String, MagicInkDef> buildSnapshot(List<MagicInkDef> entries) {
        Map<String, MagicInkDef> m = new LinkedHashMap<>();
        Set<Integer> colors = new HashSet<>();
        for (var entry : entries) {
            if (!colors.add(entry.rgb())) {
                throw new IllegalArgumentException("Duplicate ink color in magic_inks.json for " + entry.id());
            }
            m.put(entry.id(), entry);
        }
        List<String> order = List.copyOf(m.keySet());
        if (!order.equals(EXPECTED_ORDER)) {
            throw new IllegalArgumentException("magic_inks.json order mismatch: expected " + EXPECTED_ORDER + ", got " + order);
        }
        return Collections.unmodifiableMap(m);
    }

    private static MagicInkDef decode(StartupTable.Row row) {
        String id = row.id();
        if (!EXPECTED_ORDER.contains(id)) {
            throw row.invalid("id", "unknown ink");
        }
        boolean randomized = row.flag("randomized");
        if (randomized != MagicIds.Ink.HUN.equals(id)) {
            throw row.invalid("randomized", "only hun ink may be randomized");
        }
        return new MagicInkDef(
                id,
                row.text("label"),
                row.text("attribute"),
                row.positive("cost_mul"),
                row.positive("cooldown"),
                row.positive("cast_time"),
                row.count("range", 256),
                row.hexColor("color"),
                randomized,
                row.text("feel"));
    }

    private MagicInkTable() {
    }

    /** 全表（**按解锁梯队排序**，供自检 / 调试 / 手册目录遍历） */
    public static Map<String, MagicInkDef> all() {
        return TABLE.get();
    }

    /** 按 id 取定义；未知 id 返回 {@code null} */
    public static MagicInkDef get(String id) {
        return TABLE.get().get(id);
    }

    /** 表内条目数（自检断言用） */
    public static int size() {
        return TABLE.get().size();
    }

    /** 表序 id 列表（= 插入序）；粒子 json 的贴图序必须与本序一致 */
    public static List<String> order() {
        return ORDER;
    }

    /** 表序下标；未知 id 返回 {@code -1}（调用端回退到源形态） */
    public static int indexOf(String id) {
        return id == null ? -1 : ORDER.indexOf(id);
    }

    public static int requiredLevel(int index) {
        return index < 3 ? 1 : index < 5 ? 2 : index < 7 ? 3 : index < 8 ? 4 : index < 10 ? 5 : 6;
    }
}
