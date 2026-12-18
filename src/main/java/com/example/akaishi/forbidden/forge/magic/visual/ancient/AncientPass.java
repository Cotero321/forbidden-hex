package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.function.Consumer;

/** Synchronous, ordered batches within the ancient world pass. Writers never escape a batch. */
record AncientPass(VisualRenderGraph.PassContext<VisualPipelineFrame> context) {
    boolean material(ResourceLocation material, Consumer<GeometryPass.Writer> emit) {
        return GeometryPass.tryEffect(context, material, EnergyGeometry.WHITE, Map.of(), false, emit);
    }

    boolean facets(Consumer<GeometryPass.Writer> emit) {
        return material(VisualMaterials.EMISSIVE, emit);
    }

    void glass(Consumer<GeometryPass.Writer> emit) {
        GeometryPass.tryEffect(context, VisualMaterials.EMISSIVE, AncientPrism.TEXTURE, Map.of(), false, emit);
    }
}
