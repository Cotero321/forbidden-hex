package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.client.pipeline.FullscreenPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.List;

/** Development-only, bounded graph for checking a low-resolution threshold-and-blur composite. */
public final class VisualBloomProbe {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation EXTRACT_ID = id("pipeline_bloom_extract");
    private static final ResourceLocation BLUR_ID = id("pipeline_bloom_blur");
    private static final ResourceLocation COMPOSITE_ID = id("pipeline_bloom_composite");
    private static final ResourceLocation COPY_ID = id("pipeline_bloom_copy");
    private static final VisualRenderGraph<VisualPipelineFrame> GRAPH = buildGraph();
    private static ShaderInstance extractShader, blurShader, compositeShader, copyShader;
    private static int remainingTicks;
    private static boolean registered;

    private VisualBloomProbe() { }

    static VisualRenderGraph<VisualPipelineFrame> graphForSelfTest() { return GRAPH; }

    public static void registerShaders(RegisterShadersEvent event) {
        extractShader = blurShader = compositeShader = copyShader = null;
        load(event, EXTRACT_ID, "Threshold", "Knee", "MaxLuminance");
        load(event, BLUR_ID, "Texel", "Direction");
        load(event, COMPOSITE_ID, "Intensity");
        load(event, COPY_ID);
    }

    private static void load(RegisterShadersEvent event, ResourceLocation id, String... uniforms) {
        try {
            ShaderInstance shader = new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION_TEX);
            for (String name : uniforms) {
                if (shader.getUniform("forbidden_hex_" + name) == null) {
                    shader.close();
                    throw new IllegalStateException("Missing bloom uniform " + name);
                }
            }
            event.registerShader(shader, loaded -> {
                assign(id, loaded);
                LogUtils.getLogger().info("Loaded Forbidden Hex pipeline probe shader {}", id);
            });
        } catch (IOException | RuntimeException | LinkageError failure) {
            LOGGER.warn("Pipeline bloom probe shader {} unavailable", id, failure);
        }
    }

    private static void assign(ResourceLocation id, ShaderInstance shader) {
        if (EXTRACT_ID.equals(id)) extractShader = shader;
        else if (BLUR_ID.equals(id)) blurShader = shader;
        else if (COMPOSITE_ID.equals(id)) compositeShader = shader;
        else if (COPY_ID.equals(id)) copyShader = shader;
    }

    public static void register() {
        RenderSystem.assertOnRenderThreadOrInit();
        if (registered) return;
        registered = true;
    }

    public static boolean activate(int ticks) {
        RenderSystem.assertOnRenderThreadOrInit();
        if (ticks < 1 || ticks > 200) throw new IllegalArgumentException("Bloom probe duration must be 1..200 ticks");
        if (!registered || !shadersReady()) return false;
        remainingTicks = Math.max(remainingTicks, ticks);
        return true;
    }

    public static void stop() {
        RenderSystem.assertOnRenderThreadOrInit();
        if (remainingTicks == 0) return;
        remainingTicks = 0;
        VisualPipeline.releaseTargets(VisualEffectRuntime.ID);
    }

    static void tick() {
        if (remainingTicks == 0) return;
        if (!shadersReady() || remainingTicks == 1) stop();
        else remainingTicks--;
    }

    static VisualRenderGraph<VisualPipelineFrame> select(VisualRenderGraph<VisualPipelineFrame> ordinary) {
        return select(ordinary, false);
    }

    static VisualRenderGraph<VisualPipelineFrame> select(VisualRenderGraph<VisualPipelineFrame> ordinary, boolean autoBloom) {
        return (remainingTicks > 0 || autoBloom) && shadersReady() ? GRAPH : ordinary;
    }

    private static boolean shadersReady() {
        var settings = VisualLibrary.settings();
        return extractShader != null && blurShader != null
                && compositeShader != null && copyShader != null
                && settings.postEffects() && settings.postStrength() > 0d
                && settings.energyShaders() && !settings.forceVanillaRendering()
                && (ClientShaderCompatibility.allowsCustomPrograms() || PostComposite.deferred());
    }

    private static ResourceLocation id(String path) {
        ResourceLocation value = ResourceLocation.tryBuild("forbidden_hex", path);
        if (value == null) throw new IllegalArgumentException("Invalid pipeline shader id " + path);
        return value;
    }

    private static VisualRenderGraph<VisualPipelineFrame> buildGraph() {
        var full = VisualRenderGraph.TextureDescriptor.fullResolution(
                VisualRenderGraph.PixelFormat.RGBA8, VisualRenderGraph.Filter.NEAREST);
        var half = VisualRenderGraph.TextureDescriptor.halfResolution(
                VisualRenderGraph.PixelFormat.RGBA16F, VisualRenderGraph.Filter.LINEAR);
        // Measure only the positive contribution of this batch. The host scene is never cleared
        // or copied back, and unrelated bright surfaces cannot seed the blur.
        String scene = VisualRenderGraph.HOST_SURFACE;
        return VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(scene, VisualRenderGraph.ResourceKind.EXTERNAL)
                .texture("before_effects", VisualRenderGraph.ResourceKind.TRANSIENT, full)
                .texture("bloom_extract", VisualRenderGraph.ResourceKind.TRANSIENT, half)
                .texture("bloom_horizontal", VisualRenderGraph.ResourceKind.TRANSIENT, half)
                .texture("bloom_vertical", VisualRenderGraph.ResourceKind.TRANSIENT, half)
                .pass("capture", pass -> FullscreenPass.draw(copyShader, pass, List.of(scene),
                                FullscreenPass.BlendMode.REPLACE),
                        VisualRenderGraph.ResourceUse.read(scene), VisualRenderGraph.ResourceUse.write("before_effects"))
                .pass("effect_instances", VisualEffectRuntime::renderPass,
                        VisualRenderGraph.ResourceUse.write(scene))
                .pass("extract", pass -> {
                    uniform(extractShader, "Threshold").set(.08f);
                    uniform(extractShader, "Knee").set(.04f);
                    uniform(extractShader, "MaxLuminance").set(16f);
                    FullscreenPass.draw(extractShader, pass, List.of(scene, "before_effects"),
                            FullscreenPass.BlendMode.REPLACE);
                }, VisualRenderGraph.ResourceUse.read(scene), VisualRenderGraph.ResourceUse.read("before_effects"),
                        VisualRenderGraph.ResourceUse.write("bloom_extract"))
                .pass("blur_horizontal", pass -> blur(pass, "bloom_extract", 1f, 0f),
                        VisualRenderGraph.ResourceUse.read("bloom_extract"),
                        VisualRenderGraph.ResourceUse.write("bloom_horizontal"))
                .pass("blur_vertical", pass -> blur(pass, "bloom_horizontal", 0f, 1f),
                        VisualRenderGraph.ResourceUse.read("bloom_horizontal"),
                        VisualRenderGraph.ResourceUse.write("bloom_vertical"))
                .pass("present", pass -> {
                    uniform(compositeShader, "Intensity").set(.72f * (float) Math.min(1d, VisualLibrary.settings().postStrength()));
                    FullscreenPass.draw(compositeShader, pass, List.of("bloom_vertical"), FullscreenPass.BlendMode.ADDITIVE);
                }, VisualRenderGraph.ResourceUse.read("bloom_vertical"), VisualRenderGraph.ResourceUse.write(scene))
                .compile();
    }

    private static void blur(VisualRenderGraph.PassContext<VisualPipelineFrame> pass, String input, float x, float y) {
        var source = pass.resource(input);
        uniform(blurShader, "Texel").set(1f / source.width(), 1f / source.height());
        uniform(blurShader, "Direction").set(x, y);
        FullscreenPass.draw(blurShader, pass, List.of(input), FullscreenPass.BlendMode.REPLACE);
    }

    private static com.mojang.blaze3d.shaders.Uniform uniform(ShaderInstance shader, String name) {
        if (shader == null) throw new IllegalStateException("Pipeline bloom shader is not loaded: " + name);
        var value = shader.getUniform("forbidden_hex_" + name);
        if (value == null) throw new IllegalStateException("Missing pipeline bloom uniform " + name);
        return value;
    }
}
