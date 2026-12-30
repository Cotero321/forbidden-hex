package com.example.akaishi.forbidden.nether.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * FHPL v3 通用大型结构内嵌元数据（Common 双端安全，零客户端依赖）。
 *
 * <p>将大型地标/地牢的业务配置彻底从 Java 硬编码中抽离到 `.fhpl` 元数据区块：
 * <ul>
 *   <li>{@link Anchor}：命名的蓝图局部功能锚点 {@code (u, localY, v)}（如 BOSS 开战点、御座、入口、刷怪点）；</li>
 *   <li>{@link Box3i}：命名的 3D 闭区间区域盒与封门盒 {@code [minU..maxU] × [minV..maxV] × [minY..maxY]}；</li>
 *   <li>{@link LootZone}：有序的分区战利品规则（首次命中优先，未命中回退 {@code defaultLootTable}）；</li>
 *   <li>{@link TerrainPolicy}：台基延筑底限、顶部清崖高度与外围自然护坡（Terrain Skirt）参数。</li>
 * </ul>
 */
public final class BlueprintMetadata {
    public static final int MAX_METADATA_BYTES = 512 * 1024;
    public static final int MAX_SKIRT_WIDTH = 24;

    public record Anchor(int u, int localY, int v) {
    }

    /** 蓝图局部闭区间三维盒：{@code u ∈ [minU, maxU], v ∈ [minV, maxV], localY ∈ [minY, maxY]}。 */
    public record Box3i(int minU, int maxU, int minV, int maxV, int minY, int maxY) {
        public Box3i {
            if (minU > maxU || minV > maxV || minY > maxY) {
                throw new IllegalArgumentException("Empty Box3i: [" + minU + ".." + maxU + ", "
                        + minV + ".." + maxV + ", " + minY + ".." + maxY + "]");
            }
        }

        public boolean contains(int u, int localY, int v) {
            return u >= minU && u <= maxU && v >= minV && v <= maxV && localY >= minY && localY <= maxY;
        }

        public int volume() {
            return (maxU - minU + 1) * (maxV - minV + 1) * (maxY - minY + 1);
        }

        /** 按 {u0, u1, v0, v1, y0, y1} 顺序导出数组副本，兼容封门盒迭代。 */
        public int[] toArray() {
            return new int[]{minU, maxU, minV, maxV, minY, maxY};
        }
    }

    public record LootZone(String id, Box3i box, ResourceLocation lootTable) {
        public LootZone {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(box, "box");
            Objects.requireNonNull(lootTable, "lootTable");
        }
    }

    /** 大型结构台基延筑、清崖与外围自然护坡（Terrain Skirt）策略。 */
    public record TerrainPolicy(
            int foundationFloorLimit,
            int cliffClearMaxY,
            int skirtWidth,
            int skirtSlopeDrop,
            float skirtNoiseAmplitude,
            boolean skirtClearOverhang
    ) {
        public static final TerrainPolicy DEFAULT = new TerrainPolicy(16, 255, 0, 0, 0f, false);

        public TerrainPolicy {
            if (skirtWidth < 0 || skirtWidth > MAX_SKIRT_WIDTH) {
                throw new IllegalArgumentException("skirtWidth out of range [0, " + MAX_SKIRT_WIDTH + "]: " + skirtWidth);
            }
            if (skirtSlopeDrop < 0 || skirtSlopeDrop > 96) {
                throw new IllegalArgumentException("skirtSlopeDrop out of range [0, 96]: " + skirtSlopeDrop);
            }
            if (!Float.isFinite(skirtNoiseAmplitude) || skirtNoiseAmplitude < 0f || skirtNoiseAmplitude > 24f) {
                throw new IllegalArgumentException("Invalid skirtNoiseAmplitude: " + skirtNoiseAmplitude);
            }
        }

        public boolean hasSkirt() {
            return skirtWidth > 0 && skirtSlopeDrop > 0;
        }
    }

    private final ResourceLocation id;
    private final int originY;
    private final Map<String, Anchor> anchors;
    private final Map<String, Box3i> regions;
    private final List<Box3i> sealBoxes;
    @Nullable
    private final ResourceLocation defaultLootTable;
    private final List<LootZone> lootZones;
    private final TerrainPolicy terrainPolicy;

    public BlueprintMetadata(
            ResourceLocation id,
            int originY,
            Map<String, Anchor> anchors,
            Map<String, Box3i> regions,
            List<Box3i> sealBoxes,
            @Nullable ResourceLocation defaultLootTable,
            List<LootZone> lootZones,
            TerrainPolicy terrainPolicy
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.originY = originY;
        this.anchors = Collections.unmodifiableMap(new LinkedHashMap<>(anchors));
        this.regions = Collections.unmodifiableMap(new LinkedHashMap<>(regions));
        this.sealBoxes = List.copyOf(sealBoxes);
        this.defaultLootTable = defaultLootTable;
        this.lootZones = List.copyOf(lootZones);
        this.terrainPolicy = Objects.requireNonNull(terrainPolicy, "terrainPolicy");
    }

    public ResourceLocation id() {
        return id;
    }

    public int originY() {
        return originY;
    }

    public Map<String, Anchor> anchors() {
        return anchors;
    }

    public Anchor requireAnchor(String name) {
        Anchor anchor = anchors.get(name);
        if (anchor == null) {
            throw new IllegalStateException("Blueprint " + id + " missing required anchor: " + name);
        }
        return anchor;
    }

    public Map<String, Box3i> regions() {
        return regions;
    }

    public Box3i requireRegion(String name) {
        Box3i box = regions.get(name);
        if (box == null) {
            throw new IllegalStateException("Blueprint " + id + " missing required region: " + name);
        }
        return box;
    }

    public List<Box3i> sealBoxes() {
        return sealBoxes;
    }

    @Nullable
    public ResourceLocation defaultLootTable() {
        return defaultLootTable;
    }

    public List<LootZone> lootZones() {
        return lootZones;
    }

    public TerrainPolicy terrainPolicy() {
        return terrainPolicy;
    }

    /** 按元数据分区规则解析蓝图局部 (u, localY, v) 处箱子的战利品表；未命中时返回默认表。 */
    @Nullable
    public ResourceLocation resolveLootTable(int u, int localY, int v) {
        for (LootZone zone : lootZones) {
            if (zone.box().contains(u, localY, v)) {
                return zone.lootTable();
            }
        }
        return defaultLootTable;
    }

    /** 校验所有锚点、区域盒、封门盒与战利品分区均落在蓝图体素尺寸 [0, sizeX) × [0, height) × [0, sizeZ) 内。 */
    public void validateWithin(int sizeX, int height, int sizeZ) {
        for (Map.Entry<String, Anchor> entry : anchors.entrySet()) {
            Anchor a = entry.getValue();
            if (a.u() < 0 || a.u() >= sizeX || a.localY() < 0 || a.localY() >= height || a.v() < 0 || a.v() >= sizeZ) {
                throw new IllegalStateException("Anchor " + entry.getKey() + " out of bounds: " + a);
            }
        }
        for (Map.Entry<String, Box3i> entry : regions.entrySet()) {
            validateBox("region:" + entry.getKey(), entry.getValue(), sizeX, height, sizeZ);
        }
        for (int i = 0; i < sealBoxes.size(); i++) {
            validateBox("seal_box[" + i + "]", sealBoxes.get(i), sizeX, height, sizeZ);
        }
        for (LootZone zone : lootZones) {
            validateBox("loot_zone:" + zone.id(), zone.box(), sizeX, height, sizeZ);
        }
    }

    private static void validateBox(String label, Box3i box, int sizeX, int height, int sizeZ) {
        if (box.minU() < 0 || box.maxU() >= sizeX
                || box.minV() < 0 || box.maxV() >= sizeZ
                || box.minY() < 0 || box.maxY() >= height) {
            throw new IllegalStateException("Blueprint box " + label + " out of bounds: " + box);
        }
    }

    /** 从 FHPL v3 内嵌 UTF-8 JSON 字节解析元数据。 */
    public static BlueprintMetadata fromUtf8Bytes(byte[] utf8, int sizeX, int height, int sizeZ) {
        if (utf8 == null || utf8.length == 0 || utf8.length > MAX_METADATA_BYTES) {
            throw new IllegalStateException("Invalid FHPL v3 metadata payload size: " + (utf8 == null ? -1 : utf8.length));
        }
        JsonObject root = JsonParser.parseString(new String(utf8, StandardCharsets.UTF_8)).getAsJsonObject();
        ResourceLocation id = requireLocation(root, "id");
        int originY = root.get("origin_y").getAsInt();

        Map<String, Anchor> anchors = new LinkedHashMap<>();
        if (root.has("anchors")) {
            JsonObject obj = root.getAsJsonObject("anchors");
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                JsonArray arr = e.getValue().getAsJsonArray();
                if (arr.size() != 3) throw new IllegalStateException("Anchor " + e.getKey() + " must be [u,y,v]");
                anchors.put(e.getKey(), new Anchor(arr.get(0).getAsInt(), arr.get(1).getAsInt(), arr.get(2).getAsInt()));
            }
        }

        Map<String, Box3i> regions = new LinkedHashMap<>();
        if (root.has("regions")) {
            JsonObject obj = root.getAsJsonObject("regions");
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                regions.put(e.getKey(), parseBox(e.getValue().getAsJsonArray(), e.getKey()));
            }
        }

        List<Box3i> sealBoxes = new ArrayList<>();
        if (root.has("seal_boxes")) {
            JsonArray arr = root.getAsJsonArray("seal_boxes");
            for (int i = 0; i < arr.size(); i++) {
                sealBoxes.add(parseBox(arr.get(i).getAsJsonArray(), "seal_boxes[" + i + "]"));
            }
        }

        ResourceLocation defaultLoot = root.has("default_loot_table") && !root.get("default_loot_table").isJsonNull()
                ? requireLocation(root, "default_loot_table")
                : null;

        List<LootZone> lootZones = new ArrayList<>();
        if (root.has("loot_zones")) {
            JsonArray arr = root.getAsJsonArray("loot_zones");
            for (int i = 0; i < arr.size(); i++) {
                JsonObject z = arr.get(i).getAsJsonObject();
                String zId = z.get("id").getAsString();
                Box3i box = parseBox(z.getAsJsonArray("box"), "loot_zones[" + zId + "]");
                ResourceLocation table = requireLocation(z, "loot_table");
                lootZones.add(new LootZone(zId, box, table));
            }
        }

        TerrainPolicy policy = TerrainPolicy.DEFAULT;
        if (root.has("terrain_policy")) {
            JsonObject tp = root.getAsJsonObject("terrain_policy");
            policy = new TerrainPolicy(
                    tp.get("foundation_floor_limit").getAsInt(),
                    tp.get("cliff_clear_max_y").getAsInt(),
                    tp.get("skirt_width").getAsInt(),
                    tp.get("skirt_slope_drop").getAsInt(),
                    tp.get("skirt_noise_amplitude").getAsFloat(),
                    tp.get("skirt_clear_overhang").getAsBoolean()
            );
        }

        BlueprintMetadata meta = new BlueprintMetadata(id, originY, anchors, regions, sealBoxes, defaultLoot, lootZones, policy);
        meta.validateWithin(sizeX, height, sizeZ);
        return meta;
    }

    /** 序列化为紧凑 UTF-8 JSON，供离线编码器与往返测试使用。 */
    public byte[] toUtf8Bytes() {
        JsonObject root = new JsonObject();
        root.addProperty("id", id.toString());
        root.addProperty("origin_y", originY);

        JsonObject aObj = new JsonObject();
        for (Map.Entry<String, Anchor> e : anchors.entrySet()) {
            JsonArray arr = new JsonArray();
            arr.add(e.getValue().u());
            arr.add(e.getValue().localY());
            arr.add(e.getValue().v());
            aObj.add(e.getKey(), arr);
        }
        root.add("anchors", aObj);

        JsonObject rObj = new JsonObject();
        for (Map.Entry<String, Box3i> e : regions.entrySet()) {
            rObj.add(e.getKey(), encodeBox(e.getValue()));
        }
        root.add("regions", rObj);

        JsonArray sArr = new JsonArray();
        for (Box3i box : sealBoxes) {
            sArr.add(encodeBox(box));
        }
        root.add("seal_boxes", sArr);

        if (defaultLootTable != null) {
            root.addProperty("default_loot_table", defaultLootTable.toString());
        }

        JsonArray lzArr = new JsonArray();
        for (LootZone zone : lootZones) {
            JsonObject z = new JsonObject();
            z.addProperty("id", zone.id());
            z.add("box", encodeBox(zone.box()));
            z.addProperty("loot_table", zone.lootTable().toString());
            lzArr.add(z);
        }
        root.add("loot_zones", lzArr);

        JsonObject tp = new JsonObject();
        tp.addProperty("foundation_floor_limit", terrainPolicy.foundationFloorLimit());
        tp.addProperty("cliff_clear_max_y", terrainPolicy.cliffClearMaxY());
        tp.addProperty("skirt_width", terrainPolicy.skirtWidth());
        tp.addProperty("skirt_slope_drop", terrainPolicy.skirtSlopeDrop());
        tp.addProperty("skirt_noise_amplitude", terrainPolicy.skirtNoiseAmplitude());
        tp.addProperty("skirt_clear_overhang", terrainPolicy.skirtClearOverhang());
        root.add("terrain_policy", tp);

        return root.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static Box3i parseBox(JsonArray arr, String label) {
        if (arr.size() != 6) {
            throw new IllegalStateException("Box " + label + " must have 6 integers [u0,u1,v0,v1,y0,y1]");
        }
        return new Box3i(
                arr.get(0).getAsInt(), arr.get(1).getAsInt(),
                arr.get(2).getAsInt(), arr.get(3).getAsInt(),
                arr.get(4).getAsInt(), arr.get(5).getAsInt());
    }

    private static JsonArray encodeBox(Box3i box) {
        JsonArray arr = new JsonArray();
        arr.add(box.minU());
        arr.add(box.maxU());
        arr.add(box.minV());
        arr.add(box.maxV());
        arr.add(box.minY());
        arr.add(box.maxY());
        return arr;
    }

    private static ResourceLocation requireLocation(JsonObject obj, String field) {
        String raw = obj.get(field).getAsString();
        ResourceLocation parsed = ResourceLocation.tryParse(raw);
        if (parsed == null) {
            throw new IllegalStateException("Invalid ResourceLocation for " + field + ": " + raw);
        }
        return parsed;
    }
}
