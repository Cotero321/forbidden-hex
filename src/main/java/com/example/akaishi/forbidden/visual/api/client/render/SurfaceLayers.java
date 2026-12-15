package com.example.akaishi.forbidden.visual.api.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.internal.client.SurfaceLayerDispatcher;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Material overlays for baked and animated meshes. Coordinates must already include the caller's pose. */
public final class SurfaceLayers {
    private SurfaceLayers() { }

    /** One transformed mesh may be reused across independent masks. The first submission seals it. */
    public static final class Geometry {
        private record Vertex(float x, float y, float z, float r, float g, float b, float a,
                              float u, float v, int overlay, int light, float nx, float ny, float nz) { }

        private final List<Vertex> vertices = new ArrayList<>();
        private boolean sealed;

        public void vertex(float x, float y, float z, float r, float g, float b, float a,
                           float u, float v, int overlay, int light, float nx, float ny, float nz) {
            if (sealed) throw new IllegalStateException("Surface geometry already submitted");
            vertices.add(new Vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz));
        }

        public int size() { return vertices.size(); }

        public void emit(VertexConsumer out) {
            for (Vertex p : vertices) {
                out.vertex(p.x, p.y, p.z, p.r, p.g, p.b, p.a, p.u, p.v, p.overlay, p.light, p.nx, p.ny, p.nz);
            }
        }

        public void draw(String host, ResourceLocation material, ResourceLocation texture,
                         MultiBufferSource base, boolean gui, boolean viewOffset) {
            sealed = true;
            if (size() > 0) {
                SurfaceLayerDispatcher.submit(host, material, texture, base, gui, viewOffset, this);
            }
        }
    }

    /**
     * Captures NEW_ENTITY quads. World draws with active shader packs replay after composition using the exact
     * captured projection/model-view. GUI draws are immediate. Base buffers flush before an immediate overlay.
     * Caller must submit complete quads, not retain the consumer, and leave base depth/foil rendering intact.
     */
    public static void draw(ResourceLocation material, ResourceLocation texture, MultiBufferSource base,
                            boolean gui, Consumer<VertexConsumer> geometry) {
        draw(material, texture, base, gui, false, geometry);
    }

    /**
     * A complete, already posed emissive layer. A missing shader or forced vanilla mode must still
     * draw the mask. This differs from optional surface detail that may safely leave just the base.
     */
    public static void emissive(String host, ResourceLocation material, ResourceLocation texture,
                                MultiBufferSource base, Consumer<VertexConsumer> geometry) {
        SurfaceLayerDispatcher.emissive(host, material, texture, base, geometry);
    }

    /** Ordered NEW_ENTITY quads. Finish one material before requesting another consumer. */
    public interface Layers {
        VertexConsumer getBuffer(ResourceLocation material, ResourceLocation texture);

        /** A detail with no useful unshaded shape. May return null when drawing immediately. */
        @org.jetbrains.annotations.Nullable
        VertexConsumer optional(ResourceLocation material, ResourceLocation texture);

        default VertexConsumer energy() {
            return getBuffer(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE);
        }
    }

    /**
     * Run the geometry callback now, while the pose is valid. Resolve each material in the actual
     * draw stage. Consecutive equal layers share a buffer. Never retain the source or its consumers.
     */
    public static void layers(String host, MultiBufferSource base, Consumer<Layers> geometry) {
        SurfaceLayerDispatcher.layers(host, base, geometry);
    }

    /**
     * Entity-local effects mixing materials and font vertices. Resolve render types inside the
     * callback. Only the current view's transform is copied, so the callback must be read-only
     * and must use the supplied stack and buffers, never retain the caller's render state.
     */
    public static void posed(ResourceLocation host, PoseStack pose, MultiBufferSource base,
                             BiConsumer<PoseStack, MultiBufferSource> draw) {
        SurfaceLayerDispatcher.posed(host, pose, base, draw);
    }

    /** Set viewOffset for geometry whose base uses vanilla armor view-offset layering. */
    public static void draw(ResourceLocation material, ResourceLocation texture, MultiBufferSource base,
                            boolean gui, boolean viewOffset, Consumer<VertexConsumer> geometry) {
        SurfaceLayerDispatcher.draw(material, texture, base, gui, viewOffset, geometry);
    }
}
