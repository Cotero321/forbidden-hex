package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.EnumMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import static com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.*;

/** Compile one ordinary world draw plus optional matching-depth snapshot variants. */
public final class DepthTestedLayer {
    private static final String SNAPSHOT = "scene_depth_snapshot";

    private DepthTestedLayer() { }

    public static void register(ResourceLocation id, BooleanSupplier ready,
                                ResourceLocation material, ResourceLocation shader, float distance,
                                Predicate<VisualPipelineFrame> wantsSoftDepth,
                                Consumer<VisualPipelineFrame> draw, Consumer<VisualPipelineFrame> legacy) {
        registerInternal(id, ready, material, shader, distance, wantsSoftDepth,
                (pass, frame) -> draw.accept(frame), legacy);
    }

    public static void registerGeometry(ResourceLocation id, BooleanSupplier ready,
                                        ResourceLocation material, ResourceLocation shader, float distance,
                                        Predicate<VisualPipelineFrame> wantsSoftDepth,
                                        BiConsumer<PassContext<VisualPipelineFrame>, VisualPipelineFrame> draw,
                                        Consumer<VisualPipelineFrame> legacy) {
        registerInternal(id, ready, material, shader, distance, wantsSoftDepth, draw, legacy);
    }

    private static void registerInternal(ResourceLocation id, BooleanSupplier ready,
                                         ResourceLocation material, ResourceLocation shader, float distance,
                                         Predicate<VisualPipelineFrame> wantsSoftDepth,
                                         BiConsumer<PassContext<VisualPipelineFrame>, VisualPipelineFrame> draw,
                                         Consumer<VisualPipelineFrame> legacy) {
        var ordinary = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(HOST_OUTPUT, ResourceKind.EXTERNAL)
                .pass("depth_tested", pass -> draw.accept(pass, pass.frame()), ResourceUse.write(HOST_OUTPUT))
                .compile();
        var compatible = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(HOST_OUTPUT, ResourceKind.EXTERNAL)
                .pass("legacy_depth", pass -> legacy.accept(pass.frame()), ResourceUse.write(HOST_OUTPUT))
                .compile();
        var graphs = new EnumMap<PixelFormat, VisualRenderGraph<VisualPipelineFrame>>(PixelFormat.class);
        for (PixelFormat format : PixelFormat.values()) {
            if (!format.depth()) continue;
            graphs.put(format, VisualRenderGraph.<VisualPipelineFrame>builder()
                    .resource(HOST_DEPTH, ResourceKind.EXTERNAL)
                    .resource(HOST_OUTPUT, ResourceKind.EXTERNAL)
                    .texture(SNAPSHOT, ResourceKind.TRANSIENT, TextureDescriptor.fullResolution(format, Filter.NEAREST))
                    .pass("copy_depth", DepthTestedLayer::snapshot, ResourceUse.read(HOST_DEPTH), ResourceUse.write(SNAPSHOT))
                    .pass("depth_fade", pass -> SoftIntersection.withGraphDepth(pass, SNAPSHOT, shader,
                                    distance, () -> draw.accept(pass, pass.frame())),
                            ResourceUse.read(SNAPSHOT), ResourceUse.write(HOST_OUTPUT))
                    .compile());
        }
        VisualPipeline.registerWorld(id, ready, frame -> {
            if (wantsSoftDepth.test(frame) && SoftIntersection.graphSupported(material, shader, frame.projection())) {
                var format = SoftIntersection.graphDepthFormat();
                if (format != null) return graphs.get(format);
                // Packed depth/stencil is handled by the compatible legacy copy path.
                return compatible;
            }
            return ordinary;
        }, legacy);
    }

    private static void snapshot(PassContext<VisualPipelineFrame> pass) {
        var source = pass.resource(HOST_DEPTH);
        var target = pass.resource(SNAPSHOT);
        if (source.format() != target.format() || source.width() != target.width() || source.height() != target.height()
                || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != target.framebufferId()) {
            throw new IllegalStateException("Depth snapshot must match the host attachment");
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.framebufferId());
        GL30.glBlitFramebuffer(0, 0, source.width(), source.height(), 0, 0, target.width(), target.height(),
                GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        PostComposite.sample("graph-depth-copy", 0);
    }
}
