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
public record AncientPass(VisualRenderGraph.PassContext<VisualPipelineFrame> context) {
    public boolean material(ResourceLocation material, Consumer<GeometryPass.Writer> emit) {
        return GeometryPass.tryEffect(context, material, EnergyGeometry.WHITE, Map.of(), false, emit);
    }

    public boolean material(ResourceLocation material, ResourceLocation texture, Consumer<GeometryPass.Writer> emit) {
        return GeometryPass.tryEffect(context, material, texture, Map.of(), false, emit);
    }

    public boolean facets(Consumer<GeometryPass.Writer> emit) {
        return material(VisualMaterials.EMISSIVE, emit);
    }

    public void glass(Consumer<GeometryPass.Writer> emit) {
        GeometryPass.tryEffect(context, VisualMaterials.EMISSIVE, AncientPrism.TEXTURE, Map.of(), false, emit);
    }
}
