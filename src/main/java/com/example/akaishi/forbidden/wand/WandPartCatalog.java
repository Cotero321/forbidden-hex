package com.example.akaishi.forbidden.wand;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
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

    private record Snapshot(Map<String, Entry> entries, Map<String, WandPartDef> tips,
                            Map<String, WandPartDef> handles, Map<String, WandPartDef> cores) {}

    private static volatile List<String> builtinOrder;
    private static volatile Map<String, Kind> builtinKinds;

    private static final ReloadableEngineTable<Snapshot> TABLE = ReloadableEngineRegistry.register(
            "wand_parts", "wand_parts.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildSnapshot(StartupTable.parse("wand_parts.json", bytes,
                    EXPECTED_COUNT, WandPartCatalog::decode), strict),
            snap -> snap.entries().size(), null);

    private WandPartCatalog() { }

    private static Snapshot buildSnapshot(List<Entry> list, boolean strict) {
        Map<String, Entry> map = new LinkedHashMap<>();
        Map<String, WandPartDef> tips = new LinkedHashMap<>();
        Map<String, WandPartDef> handles = new LinkedHashMap<>();
        Map<String, WandPartDef> cores = new LinkedHashMap<>();
        for (Entry entry : list) {
            if (map.putIfAbsent(entry.id(), entry) != null) {
                throw new IllegalArgumentException("Duplicate wand part " + entry.id());
            }
            switch (entry.kind()) {
                case TIP -> tips.put(entry.id(), toDef(entry, WandPartDef.Kind.TIP));
                case HANDLE -> handles.put(entry.id(), toDef(entry, WandPartDef.Kind.HANDLE));
                case CORE -> cores.put(entry.id(), toDef(entry, WandPartDef.Kind.CORE));
            }
        }
        List<String> order = List.copyOf(map.keySet());
        if (strict) {
            builtinOrder = order;
            Map<String, Kind> kinds = new LinkedHashMap<>();
            for (Entry e : list) kinds.put(e.id(), e.kind());
            builtinKinds = Map.copyOf(kinds);
        } else {
            if (builtinOrder != null && !order.equals(builtinOrder)) {
                throw new IllegalArgumentException("wand_parts.json override must keep exact "
                        + EXPECTED_COUNT + " built-in part IDs and order");
            }
            if (builtinKinds != null) {
                for (Entry e : list) {
                    if (builtinKinds.get(e.id()) != e.kind()) {
                        throw new IllegalArgumentException("wand_parts.json override changed kind for " + e.id());
                    }
                }
            }
        }
        Map<String, Entry> unmodEntries = Collections.unmodifiableMap(map);
        Map<String, WandPartDef> unmodTips = Collections.unmodifiableMap(tips);
        Map<String, WandPartDef> unmodHandles = Collections.unmodifiableMap(handles);
        Map<String, WandPartDef> unmodCores = Collections.unmodifiableMap(cores);
        List<String> failures = WandTableValidator.validateCandidate(unmodEntries, unmodTips, unmodHandles, unmodCores);
        if (!failures.isEmpty()) {
            throw new IllegalArgumentException("wand_parts.json validation failed: " + String.join("; ", failures));
        }
        return new Snapshot(unmodEntries, unmodTips, unmodHandles, unmodCores);
    }

    private static WandPartDef toDef(Entry entry, WandPartDef.Kind kind) {
        Map<WandMod, Float> mods = new EnumMap<>(WandMod.class);
        entry.valueMap().forEach((key, value) -> mods.put(WandMod.valueOf(key), Float.parseFloat(value)));
        return new WandPartDef(entry.id(), kind, mods, EnumSet.noneOf(WandFlag.class),
                entry.inkId(), entry.sourceId(), "");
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

    public static Map<String, Entry> all() { return TABLE.get().entries(); }

    public static List<Entry> of(Kind kind) {
        return TABLE.get().entries().values().stream().filter(e -> e.kind() == kind).toList();
    }

    public static Entry get(String id) { return TABLE.get().entries().get(id); }

    public static long revision() { return TABLE.meta().revision(); }

    static Map<String, WandPartDef> tips() { return TABLE.get().tips(); }

    static Map<String, WandPartDef> handles() { return TABLE.get().handles(); }

    static Map<String, WandPartDef> cores() { return TABLE.get().cores(); }
}
