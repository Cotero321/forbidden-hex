package com.example.akaishi.forbidden.wand;

import com.example.akaishi.forbidden.engine.StartupTable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 法杖部件目录（2026-12-06 重做 v2，从 {@code data/forbidden_hex/engine/wand_parts.json} 加载，唯一数据源）。
 *
 * <p>部位按材料大类对应：金属→杖端，皮革→杖柄，线/丝绸→杖芯；每种模组材料出普通与活化两件。
 * 数值键与 {@code ReworkPartCatalog.Stat} 同名；{@code SPELL_POWER} 为加算法强点数，
 * 与护甲法强相加进入古代魔法的“1 + 法强”项。颜色 {@code -1} 表示取 {@code FamiliarMaterialColors} 的材料色。
 */
public final class WandPartCatalog {
    public static final int EXPECTED_COUNT = 129;

    public enum Kind { TIP, HANDLE, CORE }

    public record Entry(String id, Kind kind, String materialItem, boolean activated, String tier,
                        String sourceId, String inkId, int color, Map<String, String> stats) {
        public Entry {
            stats = Collections.unmodifiableMap(new LinkedHashMap<>(stats));
        }

        public Map<String, String> valueMap() {
            return stats;
        }

        public String values() {
            return stats.entrySet().stream()
                    .map(e -> e.getKey() + "=" + e.getValue())
                    .collect(Collectors.joining(";"));
        }
    }

    private static final Map<String, Entry> ENTRIES = loadEntries();

    private WandPartCatalog() { }

    private static Map<String, Entry> loadEntries() {
        Map<String, Entry> map = new LinkedHashMap<>();
        for (Entry entry : StartupTable.load("wand_parts.json", EXPECTED_COUNT, WandPartCatalog::decode)) {
            if (map.putIfAbsent(entry.id(), entry) != null) {
                throw new IllegalStateException("Duplicate wand part " + entry.id());
            }
        }
        return Collections.unmodifiableMap(map);
    }

    private static Entry decode(StartupTable.Row row) {
        Kind kind = row.choice("kind", Kind.class);
        String materialItem = row.location("material_item").toString();
        boolean activated = row.flag("activated");
        String tier = row.text("tier");
        String sourceId = row.optionalText("source_id", "");
        String inkId = row.optionalText("ink_id", "");
        int color = row.optionalHexColor("color", -1);
        Map<String, String> stats = row.object("stats", StartupTable.Fields::drainNumbers);
        if (stats.isEmpty()) throw row.invalid("stats", "must declare at least one stat");
        return new Entry(row.id(), kind, materialItem, activated, tier, sourceId, inkId, color, stats);
    }

    public static Map<String, Entry> all() { return ENTRIES; }

    public static List<Entry> of(Kind kind) {
        return ENTRIES.values().stream().filter(e -> e.kind() == kind).toList();
    }

    public static Entry get(String id) { return ENTRIES.get(id); }
}
