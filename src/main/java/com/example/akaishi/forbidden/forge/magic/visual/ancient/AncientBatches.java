package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.PipelineGeometryBatch;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.resources.ResourceLocation;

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
    private final PipelineGeometryBatch tierShaderAlpha = new PipelineGeometryBatch();
    private final PipelineGeometryBatch tierEmissiveFixed = new PipelineGeometryBatch();
    private final PipelineGeometryBatch tierEmissiveExtra = new PipelineGeometryBatch();
    private final PipelineGeometryBatch tierEnergyAdditive = new PipelineGeometryBatch();

    public AncientBatches() {
        // Pre-register fixed EMISSIVE_ALPHA order: sculpted facets first, then cut-glass prism foils.
        tierEmissiveFixed.sink(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE);
        tierEmissiveFixed.sink(VisualMaterials.EMISSIVE, AncientPrism.TEXTURE);
    }

    public void reset() {
        tierShaderAlpha.reset();
        tierEmissiveFixed.reset();
        tierEmissiveExtra.reset();
        tierEnergyAdditive.reset();
    }

    public void clear() {
        tierEmissiveFixed.reset();
        tierShaderAlpha.close();
        tierEmissiveExtra.close();
        tierEnergyAdditive.close();
    }

    boolean submit(ResourceLocation material, ResourceLocation texture, Consumer<EnergyGeometry.Sink> emitter) {
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(texture, "texture");
        Objects.requireNonNull(emitter, "emitter");
        if (!GeometryPass.canDrawEffect(material, texture)) {
            return false;
        }
        return resolveTier(material, texture).submit(material, texture, emitter);
    }

    private PipelineGeometryBatch resolveTier(ResourceLocation material, ResourceLocation texture) {
        if (VisualMaterials.EMISSIVE.equals(material)
                && (EnergyGeometry.WHITE.equals(texture) || AncientPrism.TEXTURE.equals(texture))) {
            return tierEmissiveFixed;
        }
        return switch (VisualMaterials.get(material).pipeline()) {
            case SHADER_ALPHA -> tierShaderAlpha;
            case EMISSIVE_ALPHA -> tierEmissiveExtra;
            case ENERGY_ADDITIVE -> tierEnergyAdditive;
        };
    }

    public void flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        // Tier 0: SHADER_ALPHA ground decals, dark ink bodies, and alpha-blended shader surfaces.
        tierShaderAlpha.flush(pass);
        // Tier 1: EMISSIVE_ALPHA sculpted facets first, then cut-glass prism foils, then any other emissive textures.
        tierEmissiveFixed.flush(pass);
        tierEmissiveExtra.flush(pass);
        // Tier 2: ENERGY_ADDITIVE beams, rings, bursts, streaks, and glowing highlights on top.
        tierEnergyAdditive.flush(pass);
    }
}
