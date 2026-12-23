package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Ordered batches within the ancient world pass.
 *
 * <p>When backed by {@link AncientBatches}, submissions sharing a {@code (material, texture)} pair
 * are coalesced across all active ancient spell instances and flushed once in painter order at the
 * end of the pass. Single-argument construction falls back to immediate per-call submission.</p>
 */
public record AncientPass(VisualRenderGraph.PassContext<VisualPipelineFrame> context, AncientBatches batches) {
    public AncientPass(VisualRenderGraph.PassContext<VisualPipelineFrame> context) {
        this(context, null);
    }

    public boolean material(ResourceLocation material, Consumer<EnergyGeometry.Sink> emit) {
        return material(material, EnergyGeometry.WHITE, emit);
    }

    public boolean material(ResourceLocation material, ResourceLocation texture, Consumer<EnergyGeometry.Sink> emit) {
        if (batches != null) {
            return batches.submit(material, texture, emit);
        }
        return GeometryPass.tryEffect(context, material, texture, Map.of(), false, emit::accept);
    }

    public boolean facets(Consumer<EnergyGeometry.Sink> emit) {
        return material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE, emit);
    }

    public void glass(Consumer<EnergyGeometry.Sink> emit) {
        material(VisualMaterials.EMISSIVE, AncientPrism.TEXTURE, emit);
    }
}
