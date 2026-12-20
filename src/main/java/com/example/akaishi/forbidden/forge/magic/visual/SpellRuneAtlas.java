package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.magic.table.MagicGlyphs;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import java.io.DataInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bitmap rune atlas coordinates loaded from the same font definitions used by the codex. */
public final class SpellRuneAtlas implements ResourceManagerReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation OLD_FONT = MagicGlyphs.FONT;
    private static final ResourceLocation NEW_FONT = com.example.akaishi.forbidden.magic.table.ReworkGlyphs.FONT;
    private static volatile Map<Integer, Glyph> glyphs = Map.of();

    private SpellRuneAtlas() { }

    public static SpellRuneAtlas listener() { return new SpellRuneAtlas(); }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<Integer, Glyph> loaded = new HashMap<>();
        try {
            loadFont(manager, OLD_FONT, loaded);
            loadFont(manager, NEW_FONT, loaded);
            glyphs = Map.copyOf(loaded);
        } catch (Exception exception) {
            glyphs = Map.of();
            LOGGER.error("Failed to load Forbidden Hex rune atlas definitions", exception);
        }
    }

    private static void loadFont(ResourceManager manager, ResourceLocation font, Map<Integer, Glyph> output)
            throws Exception {
        ResourceLocation definition = new ResourceLocation(font.getNamespace(), "font/" + font.getPath() + ".json");
        JsonObject root;
        try (var reader = manager.openAsReader(definition)) {
            root = JsonParser.parseReader(reader).getAsJsonObject();
        }
        for (var providerElement : root.getAsJsonArray("providers")) {
            JsonObject provider = providerElement.getAsJsonObject();
            if (!provider.has("type") || !provider.get("type").getAsString().equals("bitmap")) continue;
            JsonArray rows = provider.getAsJsonArray("chars");
            String textureName = provider.get("file").getAsString();
            ResourceLocation textureFile = new ResourceLocation(textureName);
            String path = textureFile.getPath();
            if (!path.endsWith(".png")) path += ".png";
            ResourceLocation texture = new ResourceLocation(textureFile.getNamespace(), "textures/" + path);
            int imageWidth;
            int imageHeight;
            try (InputStream input = manager.open(texture); DataInputStream png = new DataInputStream(input)) {
                if (png.readInt() != 0x89504E47) throw new IllegalStateException("Invalid PNG " + texture);
                png.skipNBytes(12);
                imageWidth = png.readInt();
                imageHeight = png.readInt();
            }
            int columns = rows.get(0).getAsString().codePointCount(0, rows.get(0).getAsString().length());
            int cellWidth = imageWidth / columns;
            int cellHeight = imageHeight / rows.size();
            if (columns <= 0 || imageWidth % columns != 0 || imageHeight % rows.size() != 0) {
                throw new IllegalStateException("Rune atlas grid does not divide evenly: " + texture);
            }
            for (int y = 0; y < rows.size(); y++) {
                int[] row = rows.get(y).getAsString().codePoints().toArray();
                for (int x = 0; x < row.length; x++) {
                    if (row[x] == 0) continue;
                    float u0 = (float) (x * cellWidth) / imageWidth;
                    float v0 = (float) (y * cellHeight) / imageHeight;
                    float u1 = (float) ((x + 1) * cellWidth) / imageWidth;
                    float v1 = (float) ((y + 1) * cellHeight) / imageHeight;
                    output.put(row[x], new Glyph(texture, u0, v0, u1, v1));
                }
            }
        }
    }

    public static final class Batch {
        private final Map<ResourceLocation, List<Quad>> quads = new LinkedHashMap<>();

        public void add(Matrix4f pose, String wordId, float height, float alpha, int argb) {
        if (!Float.isFinite(height) || height <= 0f || !Float.isFinite(alpha) || alpha <= 0.01f) return;
        String symbol = MagicGlyphs.of(wordId);
        if (symbol.isEmpty()) return;
        Glyph glyph = glyphs.get(symbol.codePointAt(0));
        if (glyph == null) return;
        float red = ((argb >> 16) & 255) / 255f;
        float green = ((argb >> 8) & 255) / 255f;
        float blue = (argb & 255) / 255f;
        float opacity = Math.max(0f, Math.min(1f, alpha));
            quads.computeIfAbsent(glyph.texture, ignored -> new ArrayList<>())
                    .add(new Quad(new Matrix4f(pose), glyph, height * 0.5f, red, green, blue, opacity));
        }

        public void addBothSides(PoseStack poses, String wordId, float height, float alpha, int argb) {
            for (int side = 0; side < 2; side++) {
                poses.pushPose();
                if (side == 1) poses.mulPose(Axis.YP.rotationDegrees(180f));
                poses.translate(0f, 0f, 0.001f);
                add(poses.last().pose(), wordId, height, alpha, argb);
                poses.popPose();
            }
        }

        public void draw(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
            quads.forEach((texture, batch) -> GeometryPass.tryEffect(pass, VisualMaterials.GLOW_ALPHA,
                    texture, Map.of(), false, writer -> {
                        for (Quad quad : batch) {
                            Glyph glyph = quad.glyph;
                            float half = quad.half;
                            EnergyGeometry.vertex(writer, quad.pose, -half, -half, 0f,
                                    glyph.u0, glyph.v1, quad.red, quad.green, quad.blue, quad.alpha);
                            EnergyGeometry.vertex(writer, quad.pose, half, -half, 0f,
                                    glyph.u1, glyph.v1, quad.red, quad.green, quad.blue, quad.alpha);
                            EnergyGeometry.vertex(writer, quad.pose, half, half, 0f,
                                    glyph.u1, glyph.v0, quad.red, quad.green, quad.blue, quad.alpha);
                            EnergyGeometry.vertex(writer, quad.pose, -half, half, 0f,
                                    glyph.u0, glyph.v0, quad.red, quad.green, quad.blue, quad.alpha);
                        }
                    }));
        }

        public void append(Batch other) {
            other.quads.forEach((texture, values) ->
                    quads.computeIfAbsent(texture, ignored -> new ArrayList<>()).addAll(values));
        }

        public int size() { return quads.values().stream().mapToInt(List::size).sum(); }

        public boolean isEmpty() { return quads.isEmpty(); }

        public void clear() { quads.clear(); }
    }

    public static final class SurfaceBatch {
        private final Map<ResourceLocation, List<Quad>> quads = new LinkedHashMap<>();

        public void add(Matrix4f pose, String wordId, float height, float alpha, int argb) {
            if (!Float.isFinite(height) || height <= 0f || !Float.isFinite(alpha) || alpha <= 0.01f) return;
            String symbol = MagicGlyphs.of(wordId);
            if (symbol.isEmpty()) return;
            Glyph glyph = glyphs.get(symbol.codePointAt(0));
            if (glyph == null) return;
            float red = ((argb >> 16) & 255) / 255f;
            float green = ((argb >> 8) & 255) / 255f;
            float blue = (argb & 255) / 255f;
            float opacity = Math.max(0f, Math.min(1f, alpha));
            quads.computeIfAbsent(glyph.texture, ignored -> new ArrayList<>())
                    .add(new Quad(new Matrix4f(pose), glyph, height * 0.5f, red, green, blue, opacity));
        }

        public void addBothSides(PoseStack poses, String wordId, float height, float alpha, int argb) {
            for (int side = 0; side < 2; side++) {
                poses.pushPose();
                if (side == 1) poses.mulPose(Axis.YP.rotationDegrees(180f));
                poses.translate(0f, 0f, 0.001f);
                add(poses.last().pose(), wordId, height, alpha, argb);
                poses.popPose();
            }
        }

        public void draw(net.minecraft.client.renderer.MultiBufferSource buffers) {
            quads.forEach((texture, batch) -> SurfaceLayers.draw(VisualMaterials.EMISSIVE,
                    texture, buffers, false, consumer -> {
                        for (Quad quad : batch) emit(consumer, quad);
                    }));
        }

        private boolean isEmpty() { return quads.isEmpty(); }
    }

    private static void emit(VertexConsumer writer, Quad quad) {
        Glyph glyph = quad.glyph;
        float half = quad.half;
        EnergyGeometry.vertex(writer, quad.pose, -half, -half, 0f,
                glyph.u0, glyph.v1, quad.red, quad.green, quad.blue, quad.alpha);
        EnergyGeometry.vertex(writer, quad.pose, half, -half, 0f,
                glyph.u1, glyph.v1, quad.red, quad.green, quad.blue, quad.alpha);
        EnergyGeometry.vertex(writer, quad.pose, half, half, 0f,
                glyph.u1, glyph.v0, quad.red, quad.green, quad.blue, quad.alpha);
        EnergyGeometry.vertex(writer, quad.pose, -half, half, 0f,
                glyph.u0, glyph.v0, quad.red, quad.green, quad.blue, quad.alpha);
    }

    private record Glyph(ResourceLocation texture, float u0, float v0, float u1, float v1) { }
    private record Quad(Matrix4f pose, Glyph glyph, float half, float red, float green, float blue, float alpha) { }
}
