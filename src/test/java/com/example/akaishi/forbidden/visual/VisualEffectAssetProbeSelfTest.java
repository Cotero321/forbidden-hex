package com.example.akaishi.forbidden.visual;

import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** CPU-only contract check for the packaged development probe asset. */
public final class VisualEffectAssetProbeSelfTest {
    private VisualEffectAssetProbeSelfTest() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected the engine_probe.json path");
        ResourceLocation id = ResourceLocation.tryBuild("forbidden_hex", "engine_probe");
        if (id == null) throw new AssertionError("The probe resource id is invalid");
        var document = JsonParser.parseString(Files.readString(Path.of(args[0]), StandardCharsets.UTF_8)).getAsJsonObject();
        VisualEffectAsset asset = VisualEffectAsset.parse(id, document);
        if (!asset.id().equals(id) || asset.layers().size() != 1
                || asset.layers().get(0).kind() != VisualEffectAsset.Kind.RING
                || asset.durationTicks() != 42) {
            throw new AssertionError("The development probe does not match its runtime contract");
        }
        checkBurstLimit(id, document);
        checkEveryLayerKind(id, document);
        int packagedCount = checkPackagedWordEffects(Path.of(args[0]).getParent());
        System.out.println("VisualEffectAssetProbeSelfTest: schema, " + VisualEffectAsset.Kind.values().length
                + " layer kinds, timing, emitter schedule, burst budget, and "
                + packagedCount + " packaged visual_effects assets passed");
    }

    private static int checkPackagedWordEffects(Path effectsDir) throws Exception {
        if (effectsDir == null || !Files.isDirectory(effectsDir)) return 0;
        Path assetRoot = effectsDir.getParent();
        int count = 0;
        int meshLayers = 0;
        int decalLayers = 0;
        int gpuEmitterLayers = 0;
        java.util.Set<String> meshPrimitives = new java.util.HashSet<>();
        long totalPixels = 0;
        long totalScheduleWork = 0;
        java.util.Set<String> seenTextures = new java.util.HashSet<>();
        try (var stream = Files.list(effectsDir)) {
            for (Path file : stream.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList()) {
                String stem = file.getFileName().toString().replaceFirst("\\.json$", "");
                ResourceLocation effectId = ResourceLocation.tryBuild("forbidden_hex", stem);
                if (effectId == null) throw new AssertionError("Invalid effect filename: " + file);
                JsonObject doc = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                VisualEffectAsset parsed = VisualEffectAsset.parse(effectId, doc);
                totalScheduleWork = Math.addExact(totalScheduleWork, parsed.scheduleWork());
                for (VisualEffectAsset.Layer layer : parsed.layers()) {
                    if (layer.kind() == VisualEffectAsset.Kind.MESH) {
                        meshLayers++;
                        meshPrimitives.add(layer.text("primitive"));
                    }
                    if (layer.kind() == VisualEffectAsset.Kind.DECAL) decalLayers++;
                    if (layer.kind() == VisualEffectAsset.Kind.EMITTER && layer.text("sprite").isEmpty()) gpuEmitterLayers++;
                    if (layer.kind() != VisualEffectAsset.Kind.SHEET) continue;
                    String image = layer.text("image");
                    if (image.startsWith("forbidden_hex:")) {
                        Path png = assetRoot.resolve(image.substring("forbidden_hex:".length()));
                        if (!Files.isRegularFile(png)) {
                            throw new AssertionError("Missing sheet texture " + png + " referenced by " + effectId + "/" + layer.id());
                        }
                        byte[] header = Files.readAllBytes(png);
                        if (header.length < 24 || header[0] != (byte) 0x89 || header[1] != 'P' || header[2] != 'N' || header[3] != 'G') {
                            throw new AssertionError("Invalid PNG signature: " + png);
                        }
                        int width = java.nio.ByteBuffer.wrap(header, 16, 4).getInt();
                        int height = java.nio.ByteBuffer.wrap(header, 20, 4).getInt();
                        if (width % layer.integer("columns") != 0 || height % layer.integer("rows") != 0) {
                            throw new AssertionError("Fractional atlas cells in " + effectId + "/" + layer.id()
                                    + " (" + width + "x" + height + " vs " + layer.integer("columns") + "x" + layer.integer("rows") + ")");
                        }
                        String texKey = image + "|" + layer.text("blend").equals("mask");
                        if (seenTextures.add(texKey)) {
                            totalPixels += (long) width * height;
                        }
                    }
                }
                count++;
            }
        }
        if (totalPixels > 16_777_216L) {
            throw new AssertionError("Packaged visual_effects pixel budget exceeded: " + totalPixels);
        }
        if (totalScheduleWork > 200_000L) {
            throw new AssertionError("Packaged visual_effects schedule work exceeded: " + totalScheduleWork);
        }
        if (meshLayers < 16 || decalLayers < 16 || gpuEmitterLayers < 16 || meshPrimitives.size() < 5) {
            throw new AssertionError("Expected packaged MESH/DECAL/GPU-emitter layers >= 16 each and all 5 mesh primitives, got mesh="
                    + meshLayers + ", decal=" + decalLayers + ", gpuEmitters=" + gpuEmitterLayers
                    + ", primitives=" + meshPrimitives);
        }
        return count;
    }

    private static void checkEveryLayerKind(ResourceLocation id, JsonObject source) {
        JsonObject scene = source.deepCopy();
        JsonArray layers = new JsonArray();
        scene.add("layers", layers);
        layers.add(layer("travel", "projectile", source));
        layers.add(layer("beam", "beam", source));
        layers.add(layer("ring", "ring", source));
        layers.add(layer("burst", "burst", source));
        layers.add(layer("sheet", "sheet", source));
        layers.add(layer("flow", "flow", source));
        layers.add(layer("emitter", "emitter", source));
        layers.add(layer("mesh", "mesh", source));
        layers.add(layer("decal", "decal", source));

        JsonObject travel = layers.get(0).getAsJsonObject();
        vec(travel, "from"); vec(travel, "to"); travel.addProperty("radius", .12f);
        travel.addProperty("tail_ticks", 6); travel.addProperty("lift", 0);

        JsonObject beam = layers.get(1).getAsJsonObject();
        vec(beam, "from"); vec(beam, "to"); beam.addProperty("width", .04f);
        beam.addProperty("fixed", false); beam.add("energy", com.google.gson.JsonNull.INSTANCE);

        JsonObject ring = layers.get(2).getAsJsonObject();
        vec(ring, "position"); ring.addProperty("follow", ""); ring.addProperty("radius", 1f);
        ring.addProperty("width", .08f); vec(ring, "rotation"); ring.addProperty("segments", 32);
        ring.addProperty("fixed", true); ring.add("energy", com.google.gson.JsonNull.INSTANCE);

        JsonObject burst = layers.get(3).getAsJsonObject();
        vec(burst, "position"); burst.addProperty("follow", ""); burst.addProperty("count", 8);
        burst.addProperty("reach", 2f); burst.addProperty("width", .04f);

        JsonObject sheet = layers.get(4).getAsJsonObject();
        vec(sheet, "position"); sheet.addProperty("follow", ""); sheet.addProperty("width", .5f);
        sheet.addProperty("columns", 2); sheet.addProperty("rows", 1); sheet.addProperty("frames", 2);
        sheet.addProperty("fps", 20f); sheet.addProperty("repeat", true); sheet.addProperty("blend", "normal");
        sheet.addProperty("opacity", 1f); sheet.addProperty("image", "minecraft:textures/misc/white.png");
        sheet.addProperty("source", "pipeline contract fixture"); sheet.add("timing", JsonParser.parseString("[[0,50],[1,50]]").getAsJsonArray());
        sheet.addProperty("facing", "camera"); vec(sheet, "rotation"); sheet.addProperty("sampling", "pixel");
        sheet.addProperty("pivot_x", .5f); sheet.addProperty("pivot_y", .5f);
        sheet.addProperty("clock", "instance"); sheet.addProperty("stop", false);

        JsonObject flow = layers.get(5).getAsJsonObject();
        vec(flow, "position"); flow.addProperty("follow", ""); flow.addProperty("radius", .6f);
        vec(flow, "rotation"); flow.addProperty("facing", "camera"); flow.addProperty("flow_speed", .2f);
        flow.addProperty("dissolve_at", .5f); flow.addProperty("noise", .4f);

        JsonObject emitter = layers.get(6).getAsJsonObject();
        vec(emitter, "position"); emitter.addProperty("follow", ""); emitter.addProperty("rate", 1f);
        emitter.addProperty("lifetime", 10); vec(emitter, "velocity"); emitter.addProperty("spread", .2f);
        emitter.addProperty("gravity", 0f); emitter.addProperty("swirl", 0f); emitter.addProperty("radius", .05f);
        emitter.addProperty("sprite", "sheet"); emitter.addProperty("stretch", .2f);
        emitter.add("emission", JsonParser.parseString("{\"emission_mode\":\"exact\",\"initial_remainder\":0,\"seed\":7,\"emitters\":1,\"bursts\":[],\"quota_per_tick\":null}").getAsJsonObject()); emitter.addProperty("shape", "point");
        emitter.addProperty("extent", 0f); emitter.addProperty("cone", 0f); emitter.addProperty("drag", .05f);
        emitter.addProperty("end_size", 1f); emitter.addProperty("fade", .4f); emitter.addProperty("tint_end", .5f);

        JsonObject mesh = layers.get(7).getAsJsonObject();
        vec(mesh, "position"); mesh.addProperty("follow", ""); mesh.addProperty("primitive", "hemisphere");
        mesh.addProperty("radius", 1.5f); mesh.addProperty("height", 1.5f); mesh.addProperty("thickness", .35f);
        mesh.addProperty("segments", 24); mesh.addProperty("rings", 8); mesh.addProperty("arc", 180f);
        vec(mesh, "rotation"); mesh.addProperty("flow_speed", .4f); mesh.addProperty("dissolve_at", .6f);
        mesh.addProperty("noise", .5f); mesh.addProperty("fresnel", 1.1f);

        JsonObject decal = layers.get(8).getAsJsonObject();
        vec(decal, "position"); decal.addProperty("follow", ""); decal.addProperty("radius", 2.4f);
        decal.addProperty("depth", 1.2f); vec(decal, "rotation"); decal.addProperty("flow_speed", .5f);
        decal.addProperty("dissolve_at", .55f); decal.addProperty("noise", .45f);

        VisualEffectAsset all = VisualEffectAsset.parse(id, scene);
        if (all.layers().size() != VisualEffectAsset.Kind.values().length
                || all.layers().stream().map(VisualEffectAsset.Layer::kind).distinct().count()
                != VisualEffectAsset.Kind.values().length
                || all.layers().get(4).frameCell(0, 0) != 0 || all.layers().get(4).frameCell(1, 1) != 1
                || all.layers().get(6).emissionTicks() != 31 || all.layers().get(6).birthOffset(1) == 0
                || all.scheduleWork() != 40) {
            throw new AssertionError("The nine effect layer kinds failed their asset/runtime boundary contract: layers=" + all.layers().size() + ", kinds=" + all.layers().stream().map(VisualEffectAsset.Layer::kind).distinct().count() + ", cells=" + all.layers().get(4).frameCell(0, 0) + "/" + all.layers().get(4).frameCell(1, 1) + ", ticks=" + all.layers().get(6).emissionTicks() + ", births=" + all.layers().get(6).birthOffset(1) + ", work=" + all.scheduleWork());
        }
    }

    private static JsonObject layer(String id, String kind, JsonObject source) {
        JsonObject base = source.getAsJsonArray("layers").get(0).getAsJsonObject();
        JsonObject value = new JsonObject();
        value.addProperty("id", id); value.addProperty("name", id); value.addProperty("kind", kind);
        value.addProperty("visible", true); value.addProperty("start_tick", 0); value.addProperty("duration_ticks", 40);
        value.addProperty("color", "#A78BFA"); value.addProperty("accent", "#F0ABFC");
        value.addProperty("glow", .5f); value.add("keys", base.get("keys").deepCopy());
        return value;
    }

    private static void vec(JsonObject object, String field) {
        object.add(field, JsonParser.parseString("[0,0,0]").getAsJsonArray());
    }

    private static void checkBurstLimit(ResourceLocation id, JsonObject source) {
        JsonObject valid = burst(source, 48);
        VisualEffectAsset.parse(id, valid);
        try {
            VisualEffectAsset.parse(id, burst(source, 49));
            throw new AssertionError("An over-budget burst layer must be rejected during asset parsing");
        } catch (IllegalArgumentException expected) {
            // Data that the runtime would truncate is rejected instead of partially displayed.
        }
    }

    private static JsonObject burst(JsonObject source, int count) {
        JsonObject document = source.deepCopy();
        JsonObject layer = document.getAsJsonArray("layers").get(0).getAsJsonObject();
        for (String field : new String[] {"radius", "rotation", "segments", "fixed", "energy"}) layer.remove(field);
        layer.addProperty("kind", "burst");
        layer.addProperty("count", count);
        layer.addProperty("reach", 3.0f);
        layer.addProperty("width", 0.08f);
        return document;
    }
}
