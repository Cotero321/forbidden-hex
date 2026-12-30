package com.example.akaishi.forbidden.magic.table;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import com.example.akaishi.forbidden.magic.table.MagicDeliveryDef.Executor;
import com.example.akaishi.forbidden.magic.table.MagicDeliveryDef.Pricing;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.akaishi.forbidden.magic.table.MagicIds.Delivery.*;

/**
 * <b>X 表</b>：交付方式的静态表（7 种 · 设计记忆 §19.3 + §21.2）。
 *
 * <p>与 {@link MagicEffectTable} 同为魔法侧的<b>依赖根</b>：词表以 {@code (E, X)} 对定位，
 * 公式读它的四个修正系数，{@code E × X} 合法性校验（§21.4）也以它的 id 集为域。
 *
 * <p><b>系数量级不均是刻意的</b>：X3 引导的消耗系数只有 0.30，因为它<b>按秒</b>计价
 * （{@link MagicDeliveryDef.Pricing#PER_SECOND}），3 秒引导的实付即与一次直射相当；
 * X7 连发同理按发计价。若把它们按"每次"读就会严重误判 —— 所以 {@code pricing} 必须与
 * {@code costMul} 一起读，不能拆开用。
 *
 * <p><b>X 不修改威力 / 持续 / 半径</b>：§21.2 的四列只有消耗 / 冷却 / 释放 / 距离。
 * §21.2 还特意注明 X6 的修正取中性，正是为了"避免与 E 基准里已含的复现收益双重计价"。
 */
public final class MagicDeliveryTable {

    private static final Set<String> EXPECTED_IDS = Set.of(
            INSTANT, PROJECTILE, CHANNEL, PLACE, ATTACH, ECHO, VOLLEY);

    /** 连发每发之间的固定间隔（秒 · §19.3 / §21.5 规则 3：墨不参与） */
    public static final float VOLLEY_INTERVAL_SECONDS = 0.1f;

    private static final ReloadableEngineTable<Map<String, MagicDeliveryDef>> TABLE = ReloadableEngineRegistry.register(
            "magic_deliveries", "magic_deliveries.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildSnapshot(StartupTable.parse("magic_deliveries.json", bytes,
                    EXPECTED_IDS.size(), MagicDeliveryTable::decode)),
            Map::size, null);

    private static Map<String, MagicDeliveryDef> buildSnapshot(List<MagicDeliveryDef> entries) {
        Map<String, MagicDeliveryDef> byId = new LinkedHashMap<>();
        for (var entry : entries) byId.put(entry.id(), entry);
        if (!byId.keySet().equals(EXPECTED_IDS)) {
            throw new IllegalArgumentException("magic_deliveries.json override must keep exact 7 built-in delivery IDs");
        }
        return Collections.unmodifiableMap(byId);
    }

    private static MagicDeliveryDef decode(StartupTable.Row row) {
        String id = row.id();
        Executor executor = row.choice("executor", Executor.class);
        Pricing pricing = row.choice("pricing", Pricing.class);
        boolean continuous = row.flag("continuous");
        // The cast state machine and the three spatial/deferred executors only support these pairings.
        boolean supported = switch (id) {
            case INSTANT, CHANNEL, ATTACH, VOLLEY -> executor == Executor.IMMEDIATE;
            case PROJECTILE -> executor == Executor.PROJECTILE;
            case PLACE -> executor == Executor.PLACEMENT;
            case ECHO -> executor == Executor.ECHO;
            default -> throw row.invalid("id", "unknown delivery");
        };
        if (!supported) throw row.invalid("executor", "unsupported combination " + executor);
        if (pricing != (CHANNEL.equals(id) ? Pricing.PER_SECOND : VOLLEY.equals(id) ? Pricing.PER_SHOT : Pricing.PER_CAST))
            throw row.invalid("pricing", "incompatible with cast schedule");
        if (continuous != (pricing != Pricing.PER_CAST)) throw row.invalid("continuous", "incompatible with pricing");
        return new MagicDeliveryDef(id, row.text("label"), row.text("player_action"), row.text("timing"),
                row.text("feedback"), row.text("feel"), row.positive("cost"), pricing, row.positive("cooldown"),
                row.positive("cast_time"), row.positive("range"), continuous, executor,
                row.has("rule") ? row.text("rule") : "");
    }

    private MagicDeliveryTable() {
    }

    /** 全表（插入序固定，供自检 / 调试遍历） */
    public static Map<String, MagicDeliveryDef> all() {
        return TABLE.get();
    }

    /** 按 id 取定义；未知 id 返回 {@code null} */
    public static MagicDeliveryDef get(String id) {
        return TABLE.get().get(id);
    }

    /** 表内条目数（自检断言用） */
    public static int size() {
        return TABLE.get().size();
    }
}
