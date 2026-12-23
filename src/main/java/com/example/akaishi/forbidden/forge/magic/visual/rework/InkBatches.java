package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Multi-material, multi-texture vertex batcher for word-magic visuals.
 *
 * <p>Implements {@link EnergyGeometry.Sink} as the default untextured calligraphic paper channel so
 * existing motif painters can keep their signatures while {@link InkLeaf}, {@link InkBrush}, and
 * {@link ReworkDirectVisuals} route each surface, relief, motion atlas, flowing ribbon, and additive
 * halo into its real material and texture pass.
 */
public final class InkBatches implements EnergyGeometry.Sink {
    private static final int MAX_CHANNEL_VERTICES = GeometryPass.MAX_VERTICES;
    private static final Map<String, Float> GLOW_OVERRIDES = Map.of(
            "EdgeSoftness", 0f,
            "GlowStrength", 1.38f
    );
    private static final Map<String, Float> FLOW_OVERRIDES = Map.of(
            "FlowSpeed", 1.35f,
            "PulseStrength", 0.28f,
            "PulseSpeed", 2.1f,
            "EdgeSoftness", 0.14f,
            "GlowStrength", 1.28f,
            "forbidden_hex_FlowHighlight", 0.72f,
            "forbidden_hex_FlowHighlightScale", 4.5f,
            "forbidden_hex_FlowHighlightWidth", 0.09f
    );

    private static final class Channel implements EnergyGeometry.Sink {
        private final ResourceLocation material;
        private final ResourceLocation texture;
        private final Map<String, Float> overrides;
        private final boolean smooth;
        private float[] coords = new float[256 * 5];
        private int[] colors = new int[256];
        private int vertices;
        private final Vector3f point = new Vector3f();

        Channel(ResourceLocation material, ResourceLocation texture, Map<String, Float> overrides, boolean smooth) {
            this.material = material;
            this.texture = texture;
            this.overrides = overrides;
            this.smooth = smooth;
        }

        void reset() {
            vertices = 0;
        }

        @Override
        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v,
                           float r, float g, float b, float a) {
            if (vertices >= MAX_CHANNEL_VERTICES) return;
            pose.transformPosition(x, y, z, point);
            if (!point.isFinite() || !Float.isFinite(u) || !Float.isFinite(v)) return;
            if (vertices == colors.length) {
                int next = Math.min(MAX_CHANNEL_VERTICES, colors.length * 2);
                colors = Arrays.copyOf(colors, next);
                coords = Arrays.copyOf(coords, next * 5);
            }
            int off = vertices * 5;
            coords[off] = point.x;
            coords[off + 1] = point.y;
            coords[off + 2] = point.z;
            coords[off + 3] = u;
            coords[off + 4] = v;
            colors[vertices] = (clampByte(a) << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
            vertices++;
        }

        void flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
            int quadVertices = (vertices / 4) * 4;
            if (quadVertices <= 0) return;
            GeometryPass.tryEffect(pass, material, texture, overrides, smooth, writer -> {
                for (int i = 0; i < quadVertices; i++) {
                    int off = i * 5;
                    writer.vertex(coords[off], coords[off + 1], coords[off + 2],
                            coords[off + 3], coords[off + 4], colors[i]);
                }
            });
        }

        private static int clampByte(float channel) {
            if (!Float.isFinite(channel) || channel <= 0f) return 0;
            if (channel >= 1f) return 255;
            return (int) (channel * 255f + 0.5f);
        }
    }

    private final Channel surface = new Channel(VisualMaterials.EMISSIVE, InkLeaf.ATLAS_TEX, Map.of(), true);
    private final Channel relief = new Channel(VisualMaterials.EMISSIVE, InkLeaf.RELIEF_TEX, Map.of(), true);
    private final Channel paper = new Channel(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE, Map.of(), false);
    private final Channel motion = new Channel(VisualMaterials.EMISSIVE, InkLeaf.MOTION_TEX, Map.of(), true);
    private final Map<ResourceLocation, Channel> emissiveTextures = new LinkedHashMap<>();
    private final Map<ResourceLocation, Channel> flowTextures = new LinkedHashMap<>();
    private final Map<ResourceLocation, Channel> glowTextures = new LinkedHashMap<>();

    public InkBatches() { }

    public void reset() {
        surface.reset();
        relief.reset();
        paper.reset();
        motion.reset();
        for (Channel channel : emissiveTextures.values()) channel.reset();
        for (Channel channel : flowTextures.values()) channel.reset();
        for (Channel channel : glowTextures.values()) channel.reset();
    }

    @Override
    public void vertex(Matrix4f pose, float x, float y, float z, float u, float v,
                       float r, float g, float b, float a) {
        paper.vertex(pose, x, y, z, u, v, r, g, b, a);
    }

    EnergyGeometry.Sink surface() { return surface; }

    EnergyGeometry.Sink relief() { return relief; }

    EnergyGeometry.Sink motion() { return motion; }

    EnergyGeometry.Sink paper() { return paper; }

    EnergyGeometry.Sink emissive(ResourceLocation texture) {
        if (EnergyGeometry.WHITE.equals(texture)) return paper;
        return emissiveTextures.computeIfAbsent(texture,
                tex -> new Channel(VisualMaterials.EMISSIVE, tex, Map.of(), true));
    }

    EnergyGeometry.Sink flow(ResourceLocation texture) {
        return flowTextures.computeIfAbsent(texture,
                tex -> new Channel(VisualMaterials.FLOW_ACCENT, tex, FLOW_OVERRIDES, true));
    }

    EnergyGeometry.Sink glow(ResourceLocation texture) {
        return glowTextures.computeIfAbsent(texture,
                tex -> new Channel(VisualMaterials.GLOW, tex, GLOW_OVERRIDES, true));
    }

    public void flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        // Painter order: matte/sculpted surfaces -> sharp calligraphic strokes -> motion atlas -> flowing & additive blooms
        surface.flush(pass);
        relief.flush(pass);
        for (Channel channel : emissiveTextures.values()) channel.flush(pass);
        paper.flush(pass);
        motion.flush(pass);
        for (Channel channel : flowTextures.values()) channel.flush(pass);
        for (Channel channel : glowTextures.values()) channel.flush(pass);
    }
}
