package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.PipelineGeometryBatch;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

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

    private final PipelineGeometryBatch tierSurface = new PipelineGeometryBatch();
    private final PipelineGeometryBatch tierEmissive = new PipelineGeometryBatch();
    private final PipelineGeometryBatch tierPaperMotion = new PipelineGeometryBatch();
    private final PipelineGeometryBatch tierFlow = new PipelineGeometryBatch();
    private final PipelineGeometryBatch tierGlow = new PipelineGeometryBatch();

    private final EnergyGeometry.Sink surface = tierSurface.sink(VisualMaterials.EMISSIVE, InkLeaf.ATLAS_TEX, Map.of(), true);
    private final EnergyGeometry.Sink relief = tierSurface.sink(VisualMaterials.EMISSIVE, InkLeaf.RELIEF_TEX, Map.of(), true);
    private final EnergyGeometry.Sink paper = tierPaperMotion.sink(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE, Map.of(), false);
    private final EnergyGeometry.Sink motion = tierPaperMotion.sink(VisualMaterials.EMISSIVE, InkLeaf.MOTION_TEX, Map.of(), true);

    public InkBatches() { }

    public void reset() {
        tierSurface.reset();
        tierEmissive.reset();
        tierPaperMotion.reset();
        tierFlow.reset();
        tierGlow.reset();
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
        return tierEmissive.sink(VisualMaterials.EMISSIVE, texture, Map.of(), true);
    }

    EnergyGeometry.Sink flow(ResourceLocation texture) {
        return tierFlow.sink(VisualMaterials.FLOW_ACCENT, texture, FLOW_OVERRIDES, true);
    }

    EnergyGeometry.Sink glow(ResourceLocation texture) {
        return tierGlow.sink(VisualMaterials.GLOW, texture, GLOW_OVERRIDES, true);
    }

    public void flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        // Painter order: matte/sculpted surfaces -> sharp calligraphic strokes -> motion atlas -> flowing & additive blooms
        tierSurface.flush(pass);
        tierEmissive.flush(pass);
        tierPaperMotion.flush(pass);
        tierFlow.flush(pass);
        tierGlow.flush(pass);
    }
}
