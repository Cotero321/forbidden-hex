package com.example.akaishi.forbidden.altar;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 源能以半点为单位；所有容量、倍率和白名单从 {@code data/forbidden_hex/engine/source_altar_rules.json} 加载。 */
public final class SourceAltarRules {
    public static final int RADIUS = 64;
    public static final int BASE_HEIGHT = 10;
    public static final int EXTENDED_HEIGHT = 14;
    public static final int PEDESTAL_RADIUS = 8;
    public static final int PEDESTAL_HEIGHT = 2;
    public static final int SCAN_BUDGET = 8192;
    public static final long MAX_UNITS = 2_000_000_000_000L;
    private static final int EXPECTED_RULES = 134;

    private enum RuleKind { ENVIRONMENT, HEAD, LIGHT, IMPLEMENT, OFFERING }

    private record RuleRow(RuleKind kind, String id, int pointsOrValue, int limit, List<String> aliases) {}

    private record Tables(int ruleCount, Map<String, Entry> environment, Map<String, Integer> heads,
                          Map<String, Integer> lights, Map<String, Integer> implementsMap,
                          Map<String, Integer> offerings) {}

    private static final ReloadableEngineTable<Tables> TABLE = ReloadableEngineRegistry.register(
            "source_altar_rules", "source_altar_rules.json",
            ReloadableEngineTable.SyncMode.SERVER_ONLY, true,
            (bytes, strict) -> buildTables(StartupTable.parse("source_altar_rules.json", bytes,
                    strict ? EXPECTED_RULES : StartupTable.OPEN_COUNT, SourceAltarRules::decode)),
            Tables::ruleCount, null);

    private SourceAltarRules() { }

    private static Tables buildTables(List<RuleRow> rows) {
        Map<String, Entry> env = new LinkedHashMap<>();
        Map<String, Integer> heads = new LinkedHashMap<>();
        Map<String, Integer> lights = new LinkedHashMap<>();
        Map<String, Integer> impls = new LinkedHashMap<>();
        Map<String, Integer> offerings = new LinkedHashMap<>();
        for (RuleRow row : rows) {
            switch (row.kind()) {
                case ENVIRONMENT -> {
                    Entry entry = new Entry(row.id(), row.pointsOrValue(), row.limit());
                    if (env.putIfAbsent(row.id(), entry) != null) {
                        throw new IllegalStateException("Duplicate source altar environment id " + row.id());
                    }
                    for (String alias : row.aliases()) {
                        if (env.putIfAbsent(alias, entry) != null) {
                            throw new IllegalStateException("Duplicate source altar environment alias " + alias);
                        }
                    }
                }
                case HEAD -> heads.put(row.id(), row.pointsOrValue());
                case LIGHT -> lights.put(row.id(), row.pointsOrValue());
                case IMPLEMENT -> impls.put(row.id(), row.pointsOrValue());
                case OFFERING -> offerings.put(row.id(), row.pointsOrValue());
            }
        }
        return new Tables(rows.size(), Map.copyOf(env), Map.copyOf(heads), Map.copyOf(lights),
                Map.copyOf(impls), Map.copyOf(offerings));
    }

    private static RuleRow decode(StartupTable.Row row) {
        String id = row.location("id").toString();
        RuleKind kind = row.choice("kind", RuleKind.class);
        if (kind == RuleKind.ENVIRONMENT) {
            int points = row.count("points", 100);
            int limit = row.count("limit", 1000);
            List<String> aliases = row.optionalStrings("aliases");
            for (String alias : aliases) {
                ResourceLocation parsed = ResourceLocation.tryParse(alias);
                if (parsed == null || parsed.getPath().isEmpty() || !alias.equals(parsed.toString())) {
                    throw row.invalid("aliases", "invalid resource id " + alias);
                }
            }
            return new RuleRow(kind, id, points, limit, aliases);
        }
        return new RuleRow(kind, id, row.count("value", 100), 0, List.of());
    }

    public record Entry(String key, int points, int limit) { }

    public record Snapshot(long capacityUnits, long recoveryUnits, int headMultiplier, int implementHalves,
                           int lightMultiplier, int offeringMask, int duplicateMask, int pedestalCount, int height) {
        public int capacityMultiplierHalves() { return headMultiplier * implementHalves; }
    }

    public static String custom(String name) { return "forbidden_hex:forbidden_hex_" + name; }
    public static String itemId(ItemStack stack) { return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
    public static String blockId(Block block) { return BuiltInRegistries.BLOCK.getKey(block).toString(); }
    public static Entry entry(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return null;
        return TABLE.get().environment().get(blockId(state.getBlock()));
    }
    public static Map<String, Entry> environmentEntries() { return TABLE.get().environment(); }
    public static int offeringHalves(ItemStack stack) { return TABLE.get().offerings().getOrDefault(itemId(stack), 0); }
    public static int implementHalves(ItemStack stack) { return TABLE.get().implementsMap().getOrDefault(itemId(stack), 2); }
    public static boolean isDagger(ItemStack stack) { return itemId(stack).equals(custom("ritual_dagger")); }
    public static String normalizeHead(String id) {
        return id.replace("_wall_skull", "_skull").replace("_wall_head", "_head");
    }
    public static int headMultiplier(String id) {
        return TABLE.get().heads().getOrDefault(normalizeHead(id), 1);
    }
    public static int lightMultiplier(String id) { return TABLE.get().lights().getOrDefault(id, 1); }
    public static boolean isDisplayBlock(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return false;
        String id = blockId(item.getBlock());
        return headMultiplier(id) > 1 || lightMultiplier(id) > 1
                || id.equals("minecraft:dragon_egg") || normalizeHead(id).equals("minecraft:dragon_head");
    }
    public static String format(long halfUnits) {
        return halfUnits / 2 + (halfUnits % 2 == 0 ? "" : ".5");
    }

    /** 环境与陈列共用一份累计器，所有配额在归并后按种类独立封顶。 */
    public static final class Accumulator {
        private final Map<String, Integer> counts = new HashMap<>();
        private final Map<String, Integer> displayCounts = new HashMap<>();
        private long environmentPoints;
        private int hearts;
        private int beacons;
        private int anchors;
        private boolean egg;
        private boolean dragon;
        private int head = 1;
        private int implement = 2;
        private int light = 1;
        private boolean dagger;

        public void environment(BlockState state) { environment(state, 1); }
        public void environment(BlockState state, int delta) {
            Entry entry = entry(state);
            if (entry != null) {
                int before = counts.getOrDefault(entry.key(), 0);
                int after = Math.max(0, before + delta);
                if (after == 0) counts.remove(entry.key()); else counts.put(entry.key(), after);
                environmentPoints += (long) (Math.min(after, entry.limit()) - Math.min(before, entry.limit())) * entry.points();
            }
            String id = normalizeHead(blockId(state.getBlock()));
            if (headMultiplier(id) > 1 || lightMultiplier(id) > 1 || id.equals("minecraft:dragon_egg") || id.equals("minecraft:dragon_head")) {
                int after = Math.max(0, displayCounts.getOrDefault(id, 0) + delta);
                if (after == 0) displayCounts.remove(id); else displayCounts.put(id, after);
            }
        }
        public void activeBeacon() { activeBeacon(1); }
        public void activeBeacon(int delta) { beacons = Math.max(0, beacons + delta); }
        public void chargedAnchor() { chargedAnchor(1); }
        public void chargedAnchor(int delta) { anchors = Math.max(0, anchors + delta); }
        public Accumulator copy() {
            Accumulator copy = new Accumulator();
            copy.counts.putAll(counts);
            copy.displayCounts.putAll(displayCounts);
            copy.environmentPoints = environmentPoints;
            copy.beacons = beacons;
            copy.anchors = anchors;
            return copy;
        }
        public void mergeEnvironment(Accumulator other) {
            Map<String, Entry> env = TABLE.get().environment();
            other.counts.forEach((key, count) -> {
                Entry entry = env.get(key);
                if (entry == null) return;
                int before = counts.getOrDefault(key, 0);
                counts.put(key, before + count);
                environmentPoints += (long) (Math.min(before + count, entry.limit()) - Math.min(before, entry.limit())) * entry.points();
            });
            other.displayCounts.forEach((id, count) -> displayCounts.merge(id, count, Integer::sum));
            beacons += other.beacons;
            anchors += other.anchors;
        }
        public void display(ItemStack stack) {
            if (stack.isEmpty()) return;
            String id = itemId(stack);
            if (id.equals(custom("creeper_heart"))) hearts = Math.min(4, hearts + stack.getCount());
            implement = Math.max(implement, implementHalves(stack));
            dagger |= isDagger(stack);
            if (isDisplayBlock(stack)) displayBlock(blockId(((BlockItem) stack.getItem()).getBlock()));
        }
        private void displayBlock(String id) {
            head = Math.max(head, headMultiplier(id));
            light = Math.max(light, lightMultiplier(id));
            egg |= id.equals("minecraft:dragon_egg");
            dragon |= normalizeHead(id).equals("minecraft:dragon_head");
        }
        public Snapshot finish(List<ItemStack> offerings) {
            int bestHead = head;
            int bestLight = light;
            for (String id : displayCounts.keySet()) {
                bestHead = Math.max(bestHead, headMultiplier(id));
                bestLight = Math.max(bestLight, lightMultiplier(id));
            }
            long base = 100 + environmentPoints + (egg || displayCounts.containsKey("minecraft:dragon_egg") ? 800 : 0)
                    + (dragon || displayCounts.containsKey("minecraft:dragon_head") ? 500 : 0);
            long capacity = base * bestHead * implement + hearts * 500L + Math.min(4, beacons) * 800L + Math.min(2, anchors) * 400L;
            long recovery = bestLight * 2L;
            Set<String> seen = new HashSet<>();
            int mask = 0;
            int duplicates = 0;
            for (int i = 0; i < Math.min(4, offerings.size()); i++) {
                ItemStack stack = offerings.get(i);
                int factor = offeringHalves(stack);
                if (factor == 0) continue;
                if (!seen.add(itemId(stack))) { duplicates |= 1 << i; continue; }
                mask |= 1 << i;
                recovery = recovery * factor / 2;
            }
            return new Snapshot(Math.min(MAX_UNITS, capacity), recovery, bestHead, implement, bestLight, mask, duplicates,
                    Math.min(4, offerings.size()), dagger ? EXTENDED_HEIGHT : BASE_HEIGHT);
        }
    }
}
