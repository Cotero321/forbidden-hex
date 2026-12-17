package com.example.akaishi.forbidden.visual;

import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset;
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
        System.out.println("VisualEffectAssetProbeSelfTest: schema, ring layer, and burst budget passed");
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
