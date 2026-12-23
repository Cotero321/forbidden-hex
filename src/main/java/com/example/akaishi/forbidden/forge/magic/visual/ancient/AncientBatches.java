package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Cross-instance multi-material, multi-texture vertex batcher for Ancient Magic visuals.
 *
 * <p>Collapses per-instance {@link GeometryPass#tryEffect} calls across all active ancient spells
 * into one draw call per unique {@code (material, texture)} pair while preserving eye-space normals,
 * exact shader-fallback boolean semantics, and three-tier painter order:
 * {@code SHADER_ALPHA} -> {@code EMISSIVE_ALPHA} (facets then prism glass) -> {@code ENERGY_ADDITIVE}.</p>
 */
public final class AncientBatches {
    private static final int MAX_CHANNEL_VERTICES = (GeometryPass.MAX_VERTICES / 4) * 4;
    private static final Matrix4f IDENTITY = new Matrix4f();

    private record BatchKey(ResourceLocation material, ResourceLocation texture) { }

    private static final class Channel implements EnergyGeometry.Sink {
        private final ResourceLocation material;
        private final ResourceLocation texture;
        private float[] coords = new float[256 * 8];
        private int[] colors = new int[256];
        private int vertices;
        private final Vector3f point = new Vector3f();
        private final Vector3f normal = new Vector3f();

        Channel(ResourceLocation material, ResourceLocation texture) {
            this.material = material;
            this.texture = texture;
        }

        void reset() {
            vertices = 0;
        }

        boolean isEmpty() {
            return vertices < 4;
        }

        @Override
        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v,
                           float r, float g, float b, float a) {
            if (vertices >= MAX_CHANNEL_VERTICES) return;
            pose.transformPosition(x, y, z, point);
            if (!point.isFinite() || !Float.isFinite(u) || !Float.isFinite(v)) return;
            pose.transformDirection(0f, 0f, 1f, normal);
            float normalLenSq = normal.lengthSquared();
            if (Float.isFinite(normalLenSq) && normalLenSq > 1.0e-12f) {
                normal.mul((float) (1.0 / Math.sqrt(normalLenSq)));
            } else {
                normal.set(0f, 0f, 1f);
            }
            if (vertices == colors.length) {
                int next = Math.min(MAX_CHANNEL_VERTICES, colors.length * 2);
                colors = Arrays.copyOf(colors, next);
                coords = Arrays.copyOf(coords, next * 8);
            }
            int off = vertices * 8;
            coords[off] = point.x;
            coords[off + 1] = point.y;
            coords[off + 2] = point.z;
            coords[off + 3] = u;
            coords[off + 4] = v;
            coords[off + 5] = normal.x;
            coords[off + 6] = normal.y;
            coords[off + 7] = normal.z;
            colors[vertices] = (clampByte(a) << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
            vertices++;
        }

        void flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
            int quadVertices = (vertices / 4) * 4;
            if (quadVertices <= 0) return;
            GeometryPass.tryEffect(pass, material, texture, Map.of(), false, writer -> {
                for (int i = 0; i < quadVertices; i++) {
                    int off = i * 8;
                    writer.vertex(IDENTITY, coords[off], coords[off + 1], coords[off + 2],
                            coords[off + 3], coords[off + 4], colors[i],
                            coords[off + 5], coords[off + 6], coords[off + 7]);
                }
            });
        }

        private static int clampByte(float channel) {
            if (!Float.isFinite(channel) || channel <= 0f) return 0;
            if (channel >= 1f) return 255;
            return (int) (channel * 255f + 0.5f);
        }
    }

    private final Channel facets = new Channel(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE);
    private final Channel glass = new Channel(VisualMaterials.EMISSIVE, AncientPrism.TEXTURE);
    private final Map<BatchKey, Channel> dynamic = new LinkedHashMap<>();

    public AncientBatches() { }

    public void reset() {
        facets.reset();
        glass.reset();
        for (Channel channel : dynamic.values()) {
            channel.reset();
        }
    }

    public void clear() {
        facets.reset();
        glass.reset();
        dynamic.clear();
    }

    boolean submit(ResourceLocation material, ResourceLocation texture, Consumer<EnergyGeometry.Sink> emitter) {
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(texture, "texture");
        Objects.requireNonNull(emitter, "emitter");
        if (!GeometryPass.canDrawEffect(material, texture)) {
            return false;
        }
        Channel channel = resolve(material, texture);
        int before = channel.vertices;
        emitter.accept(channel);
        int written = channel.vertices - before;
        if (written <= 0) {
            return false;
        }
        int rem = written & 3;
        if (rem != 0) {
            channel.vertices -= rem;
        }
        return channel.vertices > before;
    }

    private Channel resolve(ResourceLocation material, ResourceLocation texture) {
        if (VisualMaterials.EMISSIVE.equals(material)) {
            if (EnergyGeometry.WHITE.equals(texture)) return facets;
            if (AncientPrism.TEXTURE.equals(texture)) return glass;
        }
        return dynamic.computeIfAbsent(new BatchKey(material, texture),
                key -> new Channel(key.material(), key.texture()));
    }

    public void flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        // Tier 0: SHADER_ALPHA ground decals, dark ink bodies, and alpha-blended shader surfaces.
        for (Channel channel : dynamic.values()) {
            if (channel.isEmpty()) continue;
            if (VisualMaterials.get(channel.material).pipeline() == VisualMaterial.Pipeline.SHADER_ALPHA) {
                channel.flush(pass);
            }
        }
        // Tier 1: EMISSIVE_ALPHA sculpted facets first, then cut-glass prism foils, then any other emissive textures.
        facets.flush(pass);
        glass.flush(pass);
        for (Channel channel : dynamic.values()) {
            if (channel.isEmpty()) continue;
            if (VisualMaterials.get(channel.material).pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA) {
                channel.flush(pass);
            }
        }
        // Tier 2: ENERGY_ADDITIVE beams, rings, bursts, streaks, and glowing highlights on top.
        for (Channel channel : dynamic.values()) {
            if (channel.isEmpty()) continue;
            if (VisualMaterials.get(channel.material).pipeline() == VisualMaterial.Pipeline.ENERGY_ADDITIVE) {
                channel.flush(pass);
            }
        }
    }
}
