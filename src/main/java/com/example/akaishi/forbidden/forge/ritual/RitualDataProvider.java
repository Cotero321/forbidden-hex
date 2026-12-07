package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.google.common.hash.Hashing;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 仪式方块的数据生成：方块状态、模型、贴图、掉落表、方块标签、粉笔图标。
 * 外形见 docs/ritual-altar-structure.md §9；贴图由确定性像素绘制生成（首版程序化草稿，待游戏内实看与美术验收）。
 *
 * <p>UV 约定：四个侧面都用不镜像的 {x, 16-y}（东西面用 z），所以贴图的列对应方块内的世界坐标，行对应高度。
 */
public final class RitualDataProvider implements DataProvider {
    private record Part(boolean lit, double x1, double y1, double z1, double x2, double y2, double z2) { }

    private record Look(int dark, int mid, int light, int litLow, int litHigh, List<Part> parts) { }

    private static final int ENERGY = 0xB49CF0;
    private static final int STONE_DARK = 0x1c1822;
    private static final int STONE_MID = 0x3a3340;
    private static final int STONE_LIGHT = 0x4d4458;
    private static final int STONE_DEEP = 0x2a242e;
    private static final int STONE_CARVED = 0x2d2733;
    private static final Map<RitualStabilizerKind, Look> LOOKS = new EnumMap<>(RitualStabilizerKind.class);

    private static Part body(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new Part(false, x1, y1, z1, x2, y2, z2);
    }

    private static Part glow(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new Part(true, x1, y1, z1, x2, y2, z2);
    }

    private static void look(RitualStabilizerKind kind, int dark, int mid, int light, int litLow, int litHigh, Part... parts) {
        LOOKS.put(kind, new Look(dark, mid, light, litLow, litHigh, List.of(parts)));
    }

    static {
        look(RitualStabilizerKind.OBSIDIAN_PLINTH, 0x1c1822, 0x2d2733, 0x433a4b, 0x8a2f1e, 0xe06a2a,
                body(4, 2, 4, 12, 5, 12), body(5, 5, 5, 11, 6, 11), glow(7, 5.5, 5, 9, 6.2, 11));
        look(RitualStabilizerKind.SOUL_CANDLE_CLUSTER, 0x1a1a22, 0x2a2a35, 0x3d3d4c, 0x2a6fb0, 0xd8f0ff,
                body(4, 2, 4, 6, 7, 6), body(9, 2, 5, 11, 6, 7), body(6, 2, 9, 8, 8, 11),
                glow(4.5, 7, 4.5, 5.5, 9, 5.5), glow(9.5, 6, 5.5, 10.5, 8, 6.5), glow(6.5, 8, 9.5, 7.5, 9, 10.5));
        look(RitualStabilizerKind.SLAG_CRUCIBLE, 0x2a2528, 0x403a3d, 0x5b5256, 0xa83a10, 0xffa23a,
                body(3, 2, 3, 13, 3, 13), body(3, 3, 3, 13, 8, 4), body(3, 3, 12, 13, 8, 13),
                body(3, 3, 4, 4, 8, 12), body(12, 3, 4, 13, 8, 12), glow(4, 3, 4, 12, 6.5, 12));
        look(RitualStabilizerKind.HANGING_LANTERN, 0x2a2528, 0x403a3d, 0x5b5256, 0x9a6a1e, 0xffd27a,
                body(9, 2, 7, 10, 15, 9), body(7, 14, 7, 10, 15, 9), body(7, 11, 7, 8, 14, 8),
                body(6, 10, 6, 9, 11, 9), body(6, 5, 6, 9, 6, 9),
                body(6, 6, 6, 7, 10, 7), body(8, 6, 6, 9, 10, 7), body(6, 6, 8, 7, 10, 9), body(8, 6, 8, 9, 10, 9),
                glow(6.5, 6.5, 6.5, 8.5, 9.5, 8.5));
        look(RitualStabilizerKind.FANG_CAGE, 0x6b6150, 0x9d927a, 0xcfc5ab, 0x7a2a22, 0xd45a3a,
                body(4, 2, 4, 5, 10, 5), body(11, 2, 4, 12, 10, 5), body(4, 2, 11, 5, 10, 12), body(11, 2, 11, 12, 10, 12),
                body(7, 2, 4, 9, 8, 5), body(7, 2, 11, 9, 8, 12), body(4, 2, 7, 5, 8, 9), body(11, 2, 7, 12, 8, 9),
                glow(6, 3, 6, 10, 7, 10));

        look(RitualStabilizerKind.PURPUR_PLINTH, 0x3b2a4a, 0x5b4470, 0x7a5f92, 0x2e8f8a, 0xa8f0e8,
                body(4, 2, 4, 12, 5, 12), body(5, 5, 5, 11, 6, 11), glow(7, 5.5, 5, 9, 6.2, 11));
        look(RitualStabilizerKind.STARSAND_HOURGLASS, 0x2a2036, 0x40305a, 0x5a4680, 0xb89a4a, 0xf3e0a0,
                body(5, 2, 5, 11, 3, 11), body(5, 12, 5, 11, 13, 11),
                body(5, 3, 5, 6, 12, 6), body(10, 3, 5, 11, 12, 6), body(5, 3, 10, 6, 12, 11), body(10, 3, 10, 11, 12, 11),
                glow(6, 3, 6, 10, 7, 10), glow(7.5, 7, 7.5, 8.5, 9, 8.5), glow(6, 9, 6, 10, 12, 10));
        look(RitualStabilizerKind.VOID_EYE, 0x241a30, 0x372848, 0x4d3a64, 0x6a58b8, 0xe6dcff,
                body(5, 2, 5, 11, 5, 11), body(6, 5, 6, 10, 7, 10), glow(5, 7, 5, 11, 12, 11), body(7, 8, 4.6, 9, 11, 5));
        look(RitualStabilizerKind.INVERTED_END_CANDLE, 0x8a8296, 0xb9b2c4, 0xe0dae8, 0xc9a8ff, 0xfaf0ff,
                body(9, 2, 7, 10, 14, 9), body(7, 13, 7, 10, 14, 9), body(7, 8, 7, 9, 13, 9),
                glow(7.5, 6, 7.5, 8.5, 8, 8.5));
        look(RitualStabilizerKind.AMETHYST_BLOOM, 0x3a2a5a, 0x4f3a78, 0x6a4f98, 0x7a4fc8, 0xe0b8ff,
                body(5, 2, 5, 11, 3, 11), glow(7, 3, 7, 9, 11, 9), glow(5, 3, 6, 7, 8, 8), glow(9, 3, 8, 11, 8, 10),
                glow(6, 3, 9, 8, 7, 11));

        look(RitualStabilizerKind.MOSS_PLINTH, 0x2c3326, 0x434d38, 0x5d6a4a, 0x3c6a2a, 0x8fcf5a,
                body(4, 2, 4, 12, 5, 12), body(5, 5, 5, 11, 6, 11), glow(6, 5.5, 5, 9, 6.2, 8), glow(8, 5.5, 8, 10, 6.2, 10));
        look(RitualStabilizerKind.BEESWAX_CANDLE, 0xb08a2a, 0xd6b24a, 0xf0d27a, 0xffa93a, 0xfff0a8,
                body(5, 2, 5, 11, 3, 11), body(6, 3, 6, 10, 8, 10), glow(7, 8, 7, 9, 9, 9));
        look(RitualStabilizerKind.SEED_JAR, 0x7a4a30, 0x9d6340, 0xbf8058, 0x3f7a2c, 0xa6e060,
                body(4, 2, 4, 12, 8, 12), glow(5, 8, 5, 11, 10, 11));
        look(RitualStabilizerKind.BONE_BELL, 0x4a3322, 0x6b4a30, 0x8a6340, 0xb8ad94, 0xf0e8d0,
                body(3, 2, 7, 5, 14, 9), body(11, 2, 7, 13, 14, 9), body(3, 13, 7, 13, 14, 9),
                glow(6, 8, 7.5, 7, 13, 8.5), glow(7.5, 6, 7.5, 8.5, 13, 8.5), glow(9, 9, 7.5, 10, 13, 8.5));
        look(RitualStabilizerKind.WATER_BASIN, 0x4a5048, 0x6b7268, 0x8a9288, 0x2a5a8a, 0x7ab8e0,
                body(2, 2, 2, 14, 6, 3), body(2, 2, 13, 14, 6, 14), body(2, 2, 3, 3, 6, 13), body(13, 2, 3, 14, 6, 13),
                body(3, 2, 3, 13, 3, 13), glow(3, 3, 3, 13, 5, 13));
    }

    private final Path root;
    private final List<CompletableFuture<?>> writes = new ArrayList<>();
    private CachedOutput output;

    public RitualDataProvider(PackOutput output) {
        root = output.getOutputFolder();
    }

    @Override
    public String getName() {
        return "Forbidden Hex ritual resources";
    }

    @Override
    public CompletableFuture<?> run(CachedOutput output) {
        this.output = output;
        writes.clear();
        try {
            core();
            pedestal();
            chalkLines();
            chalkItems();
            stabilizers();
            tag();
        } catch (IOException error) {
            return CompletableFuture.failedFuture(error);
        }
        return CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new));
    }

    // ---------------------------------------------------------------- 通用写出

    private static String tex(String name) {
        return "forbidden_hex:block/" + name;
    }

    private void save(String path, JsonElement value) {
        writes.add(DataProvider.saveStable(output, value, root.resolve(path)));
    }

    private void png(String path, BufferedImage image) throws IOException {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", stream);
        byte[] data = stream.toByteArray();
        output.writeIfNeeded(root.resolve("assets/forbidden_hex/textures/" + path + ".png"), data, Hashing.sha1().hashBytes(data));
    }

    private void blockModel(String name, JsonObject model) {
        save("assets/forbidden_hex/models/block/" + name + ".json", model);
    }

    private void blockState(String name, JsonObject variants) {
        JsonObject state = new JsonObject();
        state.add("variants", variants);
        save("assets/forbidden_hex/blockstates/" + name + ".json", state);
    }

    private static JsonObject variant(String model) {
        JsonObject value = new JsonObject();
        value.addProperty("model", "forbidden_hex:block/" + model);
        return value;
    }

    /** 方块物品沿用方块模型（parent 为 minecraft:block/block，自带 gui/手持变换）。 */
    private void blockItem(String name, String model) {
        JsonObject item = new JsonObject();
        item.addProperty("parent", "forbidden_hex:block/" + model);
        save("assets/forbidden_hex/models/item/" + name + ".json", item);
    }

    private void loot(String name) {
        JsonObject entry = new JsonObject();
        entry.addProperty("type", "minecraft:item");
        entry.addProperty("name", "forbidden_hex:" + name);
        JsonArray entries = new JsonArray();
        entries.add(entry);
        JsonObject condition = new JsonObject();
        condition.addProperty("condition", "minecraft:survives_explosion");
        JsonArray conditions = new JsonArray();
        conditions.add(condition);
        JsonObject pool = new JsonObject();
        pool.addProperty("rolls", 1);
        pool.add("entries", entries);
        pool.add("conditions", conditions);
        JsonArray pools = new JsonArray();
        pools.add(pool);
        JsonObject table = new JsonObject();
        table.addProperty("type", "minecraft:block");
        table.add("pools", pools);
        save("data/forbidden_hex/loot_tables/blocks/" + name + ".json", table);
    }

    private static JsonArray vec(double... values) {
        JsonArray array = new JsonArray();
        for (double value : values) array.add(value);
        return array;
    }

    private static JsonObject face(String texture, double u1, double v1, double u2, double v2) {
        JsonObject face = new JsonObject();
        face.addProperty("texture", texture);
        face.add("uv", vec(u1, v1, u2, v2));
        return face;
    }

    /** 带显式 UV 的长方体：侧面不镜像（x 或 z 对应列，16-y 对应行），顶面/底面按 x、z。 */
    private static JsonObject box(double x1, double y1, double z1, double x2, double y2, double z2, String side, String top) {
        JsonObject element = new JsonObject();
        element.add("from", vec(x1, y1, z1));
        element.add("to", vec(x2, y2, z2));
        JsonObject faces = new JsonObject();
        faces.add("north", face(side, x1, 16 - y2, x2, 16 - y1));
        faces.add("south", face(side, x1, 16 - y2, x2, 16 - y1));
        faces.add("west", face(side, z1, 16 - y2, z2, 16 - y1));
        faces.add("east", face(side, z1, 16 - y2, z2, 16 - y1));
        faces.add("up", face(top, x1, z1, x2, z2));
        faces.add("down", face(top, x1, z1, x2, z2));
        element.add("faces", faces);
        return element;
    }

    private static JsonObject model(JsonArray elements, String particle) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", particle);
        model.add("textures", textures);
        model.add("elements", elements);
        return model;
    }

    // ---------------------------------------------------------------- 颜色与绘制工具

    private static int blend(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static void fill(Graphics2D g, int color, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        g.setColor(new Color(color));
        g.fillRect(x, y, w, h);
    }

    private static void dot(Graphics2D g, int color, int x, int y) {
        fill(g, color, x, y, 1, 1);
    }

    private static BufferedImage canvas() {
        return new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(16, value));
    }

    /** 刻线颜色：未成型时只剩大类色的 40%，成型后为完整大类色。 */
    private static int lineColor(RitualCategory category, boolean formed) {
        return formed ? category.rgb() : blend(category.rgb(), STONE_DEEP, 0.6);
    }

    // ---------------------------------------------------------------- 仪式核心

    private void core() throws IOException {
        String name = "forbidden_hex_ritual_core";
        JsonArray plain = new JsonArray();
        plain.add(box(1, 0, 1, 15, 4, 15, "#side", "#top"));
        plain.add(box(3, 4, 3, 13, 10, 13, "#side", "#top"));
        plain.add(box(2, 10, 2, 14, 12, 14, "#side", "#top"));
        JsonObject unformed = model(plain, tex(name + "_side"));
        unformed.getAsJsonObject("textures").addProperty("side", tex(name + "_side"));
        unformed.getAsJsonObject("textures").addProperty("top", tex(name + "_top"));
        blockModel(name, unformed);
        png("block/" + name + "_side", coreSide(null));
        png("block/" + name + "_top", coreTop(null));

        JsonObject variants = new JsonObject();
        for (RitualCategory category : RitualCategory.values()) {
            String formedName = name + "_formed_" + category.id();
            JsonArray horned = new JsonArray();
            horned.add(box(1, 0, 1, 15, 4, 15, "#side", "#top"));
            horned.add(box(3, 4, 3, 13, 10, 13, "#side", "#top"));
            horned.add(box(2, 10, 2, 14, 12, 14, "#side", "#top"));
            horned.add(box(2, 12, 2, 4, 16, 4, "#side", "#top"));
            horned.add(box(12, 12, 2, 14, 16, 4, "#side", "#top"));
            horned.add(box(2, 12, 12, 4, 16, 14, "#side", "#top"));
            horned.add(box(12, 12, 12, 14, 16, 14, "#side", "#top"));
            JsonObject formed = model(horned, tex(formedName + "_side"));
            formed.getAsJsonObject("textures").addProperty("side", tex(formedName + "_side"));
            formed.getAsJsonObject("textures").addProperty("top", tex(formedName + "_top"));
            blockModel(formedName, formed);
            png("block/" + formedName + "_side", coreSide(category));
            png("block/" + formedName + "_top", coreTop(category));
            variants.add("category=" + category.id() + ",formed=false", variant(name));
            variants.add("category=" + category.id() + ",formed=true", variant(formedName));
        }
        blockState(name, variants);
        blockItem(name, name);
        loot(name);
    }

    /** category 为 null 表示未成型。 */
    private static BufferedImage coreSide(RitualCategory category) {
        boolean formed = category != null;
        int accent = formed ? category.rgb() : 0x4a3f55;
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        fill(g, STONE_DARK, 0, 0, 16, 16);
        if (formed) {
            fill(g, STONE_LIGHT, 2, 0, 2, 4);
            fill(g, STONE_LIGHT, 12, 0, 2, 4);
            fill(g, accent, 2, 0, 2, 1);
            fill(g, accent, 12, 0, 2, 1);
            fill(g, STONE_DEEP, 3, 1, 1, 3);
            fill(g, STONE_DEEP, 13, 1, 1, 3);
        }
        fill(g, STONE_MID, 2, 4, 12, 2);
        fill(g, STONE_LIGHT, 2, 4, 12, 1);
        fill(g, accent, 2, 5, 12, 1);
        fill(g, STONE_CARVED, 3, 6, 10, 6);
        for (int column : new int[]{5, 8, 10}) fill(g, accent, column, 7, 1, 4);
        fill(g, STONE_MID, 1, 12, 14, 4);
        fill(g, STONE_LIGHT, 1, 12, 14, 1);
        fill(g, STONE_DEEP, 1, 15, 14, 1);
        g.dispose();
        return image;
    }

    private static BufferedImage coreTop(RitualCategory category) {
        boolean formed = category != null;
        int accent = formed ? category.rgb() : 0x4a3f55;
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        fill(g, STONE_DARK, 0, 0, 16, 16);
        fill(g, STONE_MID, 2, 2, 12, 12);
        g.setColor(new Color(STONE_LIGHT));
        g.drawRect(2, 2, 11, 11);
        g.setColor(new Color(accent));
        g.drawOval(3, 3, 9, 9);
        g.drawOval(5, 5, 5, 5);
        fill(g, accent, 7, 7, 2, 2);
        int[][] inlays = {{7, 3}, {8, 3}, {7, 12}, {8, 12}, {3, 7}, {3, 8}, {12, 7}, {12, 8}, {4, 4}, {11, 4}, {4, 11}, {11, 11}};
        int inlay = formed ? blend(accent, 0xffffff, 0.5) : STONE_CARVED;
        for (int[] at : inlays) dot(g, inlay, at[0], at[1]);
        g.dispose();
        return image;
    }

    // ---------------------------------------------------------------- 仪式基座

    private void pedestal() throws IOException {
        String name = "forbidden_hex_ritual_pedestal";
        JsonObject variants = new JsonObject();
        for (boolean formed : new boolean[]{false, true}) {
            String modelName = formed ? name + "_formed" : name;
            String suffix = formed ? "_formed" : "";
            JsonArray elements = new JsonArray();
            elements.add(box(3, 0, 3, 13, 3, 13, "#side", "#top"));
            elements.add(box(5, 3, 5, 11, 9, 11, "#side", "#top"));
            elements.add(box(2, 9, 2, 14, 11, 14, "#side", "#top"));
            JsonObject model = model(elements, tex(name + "_side" + suffix));
            model.getAsJsonObject("textures").addProperty("side", tex(name + "_side" + suffix));
            model.getAsJsonObject("textures").addProperty("top", tex(name + "_top" + suffix));
            blockModel(modelName, model);
            png("block/" + name + "_side" + suffix, pedestalSide(formed));
            png("block/" + name + "_top" + suffix, pedestalTop(formed));
            variants.add("formed=" + formed, variant(modelName));
        }
        blockState(name, variants);
        blockItem(name, name);
        loot(name);
    }

    private static BufferedImage pedestalSide(boolean formed) {
        int accent = formed ? ENERGY : STONE_DEEP;
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        fill(g, STONE_DARK, 0, 0, 16, 16);
        fill(g, STONE_MID, 2, 5, 12, 2);
        fill(g, STONE_LIGHT, 2, 5, 12, 1);
        fill(g, accent, 2, 6, 12, 1);
        fill(g, STONE_CARVED, 5, 7, 6, 6);
        fill(g, STONE_LIGHT, 5, 7, 1, 6);
        fill(g, STONE_DEEP, 10, 7, 1, 6);
        fill(g, STONE_MID, 3, 13, 10, 3);
        fill(g, STONE_LIGHT, 3, 13, 10, 1);
        fill(g, STONE_DEEP, 3, 15, 10, 1);
        g.dispose();
        return image;
    }

    private static BufferedImage pedestalTop(boolean formed) {
        int accent = formed ? ENERGY : STONE_LIGHT;
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        fill(g, STONE_DARK, 0, 0, 16, 16);
        fill(g, STONE_MID, 2, 2, 12, 12);
        g.setColor(new Color(accent));
        g.drawRect(2, 2, 11, 11);
        fill(g, STONE_CARVED, 4, 4, 8, 8);
        if (formed) fill(g, blend(ENERGY, 0xffffff, 0.3), 7, 7, 2, 2);
        g.dispose();
        return image;
    }

    // ---------------------------------------------------------------- 粉笔线与粉笔

    private void chalkLines() throws IOException {
        String name = "forbidden_hex_ritual_chalk_line";
        JsonObject variants = new JsonObject();
        for (RitualCategory category : RitualCategory.values()) {
            String powder = tex(name + "_" + category.id());
            String legacy = name + "_" + category.id();
            JsonObject plane = new JsonObject();
            plane.add("from", vec(0, .1, 0));
            plane.add("to", vec(16, .1, 16));
            plane.addProperty("shade", false);
            JsonObject faces = new JsonObject();
            faces.add("up", face("#particle", 0, 0, 16, 16));
            plane.add("faces", faces);
            JsonArray elements = new JsonArray();
            elements.add(plane);
            JsonObject legacyModel = model(elements, powder);
            legacyModel.addProperty("render_type", "minecraft:cutout");
            blockModel(legacy, legacyModel);
            // 已落笔的字形与朝向由方块实体保存。空模型仍向原版提供对应色的破坏粒子纹理。
            blockModel(legacy + "_written", model(new JsonArray(), powder));
            variants.add("category=" + category.id() + ",written=false", variant(legacy));
            variants.add("category=" + category.id() + ",written=true", variant(legacy + "_written"));
            png("block/" + legacy, chalkStroke(category.rgb()));
        }
        blockState(name, variants);
        png("block/ritual_chalk_arc", chalkArc());
    }

    private static BufferedImage chalkStroke(int color) {
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        fill(g, color, 4, 8, 5, 2);
        fill(g, color, 8, 7, 3, 2);
        dot(g, blend(color, 0xffffff, .32), 6, 8);
        dot(g, blend(color, 0x28212d, .27), 12, 6);
        g.dispose();
        return image;
    }

    /** 脚下短弧，内侧为笔锋、右端断粉。运行时按槽位转向并染色。 */
    private static BufferedImage chalkArc() {
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        fill(g, 0xa09b98, 2, 24, 2, 1);
        fill(g, 0xd4cfc9, 5, 25, 4, 1);
        fill(g, 0xe4dfda, 8, 26, 5, 1);
        fill(g, 0xf5f0ea, 12, 27, 9, 1);
        fill(g, 0xc7c1ba, 13, 28, 4, 1);
        fill(g, 0xe4dfda, 20, 26, 5, 1);
        fill(g, 0xd4cfc9, 25, 25, 2, 1);
        dot(g, 0xa09b98, 29, 24);
        g.dispose();
        return image;
    }

    private void chalkItems() throws IOException {
        for (RitualCategory category : RitualCategory.values()) {
            String name = RitualContent.chalkItemName(category);
            JsonObject item = new JsonObject();
            item.addProperty("parent", "minecraft:item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", "forbidden_hex:item/" + name);
            item.add("textures", textures);
            save("assets/forbidden_hex/models/item/" + name + ".json", item);
            png("item/" + name, chalkIcon(category));
        }
    }

    /** 16×16 物品图标：一截斜放的粉笔，深色描边，身份色粉笔身，一点粉尘。 */
    private static BufferedImage chalkIcon(RitualCategory category) {
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        int bodyColor = category.rgb();
        int light = blend(bodyColor, 0xffffff, 0.4);
        int dark = blend(bodyColor, 0x000000, 0.4);
        for (int i = 0; i < 10; i++) fill(g, 0x2a2430, 2 + i, 11 - i, 4, 4);
        for (int i = 0; i < 10; i++) {
            fill(g, bodyColor, 3 + i, 12 - i, 2, 2);
            dot(g, light, 3 + i, 12 - i);
            dot(g, dark, 4 + i, 13 - i);
        }
        dot(g, light, 2, 14);
        dot(g, light, 1, 13);
        dot(g, light, 3, 14);
        g.dispose();
        return image;
    }

    // ---------------------------------------------------------------- 稳固物

    private void stabilizers() throws IOException {
        for (RitualStabilizerKind kind : RitualStabilizerKind.values()) {
            Look look = LOOKS.get(kind);
            String name = kind.blockName();
            JsonObject variants = new JsonObject();
            for (boolean formed : new boolean[]{false, true}) {
                String suffix = formed ? "_formed" : "";
                String modelName = name + suffix;
                JsonArray elements = new JsonArray();
                elements.add(box(2, 0, 2, 14, 2, 14, "#side", "#top"));
                for (Part part : look.parts()) {
                    String side = part.lit() ? "#lit" : "#side";
                    String top = part.lit() ? "#lit" : "#top";
                    elements.add(box(part.x1(), part.y1(), part.z1(), part.x2(), part.y2(), part.z2(), side, top));
                }
                JsonObject model = model(elements, tex(name + "_side" + suffix));
                JsonObject textures = model.getAsJsonObject("textures");
                textures.addProperty("side", tex(name + "_side" + suffix));
                textures.addProperty("top", tex(name + "_top" + suffix));
                textures.addProperty("lit", tex(name + "_lit"));
                blockModel(modelName, model);
                png("block/" + name + "_side" + suffix, stabilizerSide(kind, look, formed));
                png("block/" + name + "_top" + suffix, stabilizerTop(kind, look, formed));
                variants.add("formed=" + formed, variant(modelName));
            }
            png("block/" + name + "_lit", litTile(look));
            blockState(name, variants);
            blockItem(name, name);
            loot(name);
        }
    }

    private static BufferedImage stabilizerSide(RitualStabilizerKind kind, Look look, boolean formed) {
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        fill(g, look.dark(), 0, 0, 16, 16);
        for (Part part : look.parts()) {
            if (part.lit()) continue;
            int top = clamp((int) Math.floor(16 - part.y2()));
            int bottom = clamp((int) Math.ceil(16 - part.y1()));
            if (bottom <= top) continue;
            columns(g, look, (int) Math.floor(part.x1()), (int) Math.ceil(part.x2()), top, bottom);
            columns(g, look, (int) Math.floor(part.z1()), (int) Math.ceil(part.z2()), top, bottom);
        }
        // 刻纹底板：第 14 行是大类色细线，所有稳固物共用，一眼认出归属。
        fill(g, STONE_MID, 0, 14, 16, 2);
        fill(g, lineColor(kind.category(), formed), 0, 14, 16, 1);
        fill(g, STONE_DEEP, 0, 15, 16, 1);
        g.dispose();
        return image;
    }

    private static void columns(Graphics2D g, Look look, int from, int to, int top, int bottom) {
        if (to <= from) return;
        fill(g, look.mid(), from, top, to - from, bottom - top);
        fill(g, look.light(), from, top, to - from, 1);
        fill(g, look.light(), from, top, 1, bottom - top);
        fill(g, look.dark(), to - 1, top, 1, bottom - top);
        fill(g, look.dark(), from, bottom - 1, to - from, 1);
    }

    private static BufferedImage stabilizerTop(RitualStabilizerKind kind, Look look, boolean formed) {
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        fill(g, STONE_DARK, 0, 0, 16, 16);
        fill(g, STONE_MID, 2, 2, 12, 12);
        g.setColor(new Color(lineColor(kind.category(), formed)));
        g.drawRect(2, 2, 11, 11);
        for (Part part : look.parts()) {
            if (part.lit()) continue;
            int x1 = (int) Math.floor(part.x1());
            int z1 = (int) Math.floor(part.z1());
            fill(g, look.light(), x1, z1, (int) Math.ceil(part.x2()) - x1, (int) Math.ceil(part.z2()) - z1);
        }
        g.dispose();
        return image;
    }

    /** 发光件贴图：按高度由暗到亮的渐变，两侧各一列压暗，保证有暗底承托。 */
    private static BufferedImage litTile(Look look) {
        BufferedImage image = canvas();
        Graphics2D g = image.createGraphics();
        for (int row = 0; row < 16; row++) {
            double t = Math.min(1.0, (15 - row) / 9.0);
            int color = blend(look.litLow(), look.litHigh(), t);
            fill(g, color, 0, row, 16, 1);
            fill(g, blend(color, 0x000000, 0.3), 0, row, 1, 1);
            fill(g, blend(color, 0x000000, 0.3), 15, row, 1, 1);
        }
        g.dispose();
        return image;
    }

    // ---------------------------------------------------------------- 方块标签

    private void tag() {
        JsonArray values = new JsonArray();
        values.add("forbidden_hex:forbidden_hex_ritual_core");
        values.add("forbidden_hex:forbidden_hex_ritual_pedestal");
        for (RitualStabilizerKind kind : RitualStabilizerKind.values()) values.add("forbidden_hex:" + kind.blockName());
        JsonObject tag = new JsonObject();
        tag.addProperty("replace", false);
        tag.add("values", values);
        save("data/forbidden_hex/tags/blocks/ritual_blocks.json", tag);
    }
}
