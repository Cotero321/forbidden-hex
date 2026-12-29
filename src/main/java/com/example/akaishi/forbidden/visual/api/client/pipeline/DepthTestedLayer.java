package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import net.minecraft.resources.ResourceLocation;

import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.*;

/** Compile one ordinary world draw plus optional matching-depth snapshot variants. */
public final class DepthTestedLayer {
    private DepthTestedLayer() { }

    public static void register(ResourceLocation id, BooleanSupplier ready,
                                ResourceLocation material, ResourceLocation shader, float distance,
                                Predicate<VisualPipelineFrame> wantsSoftDepth,
                                Consumer<VisualPipelineFrame> draw) {
        registerInternal(id, ready, material, shader, distance, wantsSoftDepth,
                (pass, frame) -> draw.accept(frame));
    }

    public static void registerGeometry(ResourceLocation id, BooleanSupplier ready,
                                        ResourceLocation material, ResourceLocation shader, float distance,
                                        Predicate<VisualPipelineFrame> wantsSoftDepth,
                                        BiConsumer<PassContext<VisualPipelineFrame>, VisualPipelineFrame> draw) {
        registerInternal(id, ready, material, shader, distance, wantsSoftDepth, draw);
    }

    private static void registerInternal(ResourceLocation id, BooleanSupplier ready,
                                         ResourceLocation material, ResourceLocation shader, float distance,
                                         Predicate<VisualPipelineFrame> wantsSoftDepth,
                                         BiConsumer<PassContext<VisualPipelineFrame>, VisualPipelineFrame> draw) {
        var ordinary = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(HOST_OUTPUT, ResourceKind.EXTERNAL)
                .pass("depth_tested", pass -> draw.accept(pass, pass.frame()), ResourceUse.write(HOST_OUTPUT))
                .compile();
        var sharedSoft = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(HOST_OUTPUT, ResourceKind.EXTERNAL)
                .pass("depth_fade", pass -> SoftIntersection.flush(material, shader, pass.frame().projection(),
                                distance, () -> draw.accept(pass, pass.frame())),
                        ResourceUse.write(HOST_OUTPUT))
                .compile();
        VisualPipeline.registerWorld(id, ready, frame -> {
            if (wantsSoftDepth.test(frame) && SoftIntersection.graphSupported(material, shader, frame.projection())) {
                return sharedSoft;
            }
            return ordinary;
        });
    }
}
