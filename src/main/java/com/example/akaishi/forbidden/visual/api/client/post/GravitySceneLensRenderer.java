package com.example.akaishi.forbidden.visual.api.client.post;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.internal.client.RenderTrace;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.util.stream.Stream;

/** One AFTER_LEVEL composite for the view's visible gravity wells, rifts and optional optical fields. */
@Mod.EventBusSubscriber(modid = VisualLibrary.NAMESPACE, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GravitySceneLensRenderer {
    public static final ResourceLocation SHADER_ID = new ResourceLocation(VisualLibrary.NAMESPACE, "gravity_lens");
    private static final ResourceLocation EMISSION_ID = new ResourceLocation(VisualLibrary.NAMESPACE, "optics_emission");
    private static final OpticsTargets TARGETS = new OpticsTargets();
    // Gravity art bends only the core, independently of its gameplay radius.
    private static final float CORE_RADIUS_FRACTION = .38f;
    private static ShaderInstance shader, emission;
    private static volatile boolean releasePending;
    private static boolean failed;
    private static long sceneCopies, emissionPasses, composites, multiFieldPasses;
    private static int lastFields, lastProgram;
    private static long compositePixels, emissionPixels, copiedPixels;
    private static String lastResult = "idle";

    public record Field(Vec3 position, float radius, float strength, float age) { }

    private GravitySceneLensRenderer() { }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) {
        shader = emission = null;
        sceneCopies = emissionPasses = composites = multiFieldPasses = 0;
        clearStats("reload");
        releasePending = true;
        try {
            var program = load(event, SHADER_ID, "Scatter", "Bloom");
            event.registerShader(program, loaded -> {
                shader = loaded;
                failed = false;
                LogUtils.getLogger().info("Loaded gravity scene lens shader");
            });
        } catch (IOException | RuntimeException exception) {
            LogUtils.getLogger().warn("Scene optics unavailable. Retaining world geometry", exception);
            return;
        }
        try {
            var program = load(event, EMISSION_ID);
            event.registerShader(program, loaded -> emission = loaded);
        } catch (IOException | RuntimeException exception) {
            LogUtils.getLogger().warn("Emission shader unavailable. Retaining other scene optics", exception);
        }
    }

    private static ShaderInstance load(RegisterShadersEvent event, ResourceLocation id, String... extra) throws IOException {
        var instance = new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION_TEX) {
            @Override
            public void apply() {
                super.apply();
                RenderTrace.bind(id);
            }
        };
        try {
            for (String name : new String[]{"InvProjection", "LightPosition", "LightColor", "Screen", "Optics"}) {
                uniform(instance, name);
            }
            for (String name : extra) uniform(instance, name);
            return instance;
        } catch (RuntimeException error) {
            instance.close();
            throw error;
        }
    }

    /** Cumulative render-thread submissions since program load. A draw count is not a GPU timing. */
    public static String diagnostics() {
        return "optics result=" + lastResult + " fields=" + lastFields + " shader=" + lastProgram
                + " copies=" + sceneCopies + " emission=" + emissionPasses + " composites=" + composites
                + " copyPx=" + copiedPixels + " emissionPx=" + emissionPixels + " compositePx=" + compositePixels
                + " multi=" + multiFieldPasses + " allocated=" + (TARGETS.sceneColor != 0);
    }

    private static void clearStats(String result) {
        lastFields = lastProgram = 0;
        copiedPixels = compositePixels = emissionPixels = 0;
        lastResult = result;
    }

    public static void onResourceReload() { releasePending = true; }

    public static void requestRelease() {
        if (RenderSystem.isOnRenderThread()) {
            SceneOptics.take();
            clearStats(failed ? "failed" : "idle");
            TARGETS.release();
            releasePending = false;
        } else releasePending = true;
    }

    public static void captureFrameCamera(RenderLevelStageEvent frame) {
        if (frame.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && allowed()) SceneOptics.capture(frame);
    }

    /** Kept for callers of the former single-field API. */
    @Deprecated
    public static void drawNearest(RenderLevelStageEvent frame, Stream<Field> fields) {
        drawFields(frame, fields);
    }

    public static void drawFields(RenderLevelStageEvent frame, Stream<Field> fields) {
        if (frame.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (PostComposite.deferred() && ClientShaderCompatibility.shadowPass()) return;
        SceneOptics.Batch batch = SceneOptics.take();
        clearStats(failed ? "failed" : "idle");
        if (releasePending) {
            TARGETS.release();
            releasePending = false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (batch == null || !batch.matches(frame.getCamera(), mc.level) || !allowed()) {
            TARGETS.release();
            return;
        }
        if (VisualLibrary.settings().gravitySceneLens() && fields != null) {
            fields.sequential().forEachOrdered(field -> {
                if (field != null && field.strength() > .001f) {
                    batch.add(new SceneOptics.Field(field.position(), field.radius() * CORE_RADIUS_FRACTION, field.age(),
                            0, 0, 0, 0, field.strength(), 0, 0), 1, true);
                }
            });
        }
        if (batch.count == 0) {
            TARGETS.release();
            return;
        }
        RenderTrace.beginOptics();
        try {
            composite(mc, batch);
        } finally {
            RenderTrace.endOptics();
        }
    }

    private static void composite(Minecraft mc, SceneOptics.Batch batch) {
        batch.pack();
        lastFields = batch.count;
        lastResult = "unsupported-target";
        try {
            var main = mc.getMainRenderTarget();
            if (!SceneDepthAttachment.canCopy(main, GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING))) return;
            try (MemoryStack stack = MemoryStack.stackPush(); OpticsState state = new OpticsState(stack)) {
                if (!TARGETS.copy(main, batch)) return;
                copiedPixels = TARGETS.copiedPixels;
                sceneCopies++;
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableBlend();
                RenderSystem.disableCull();
                RenderSystem.colorMask(true, true, true, true);
                if (batch.right <= batch.left || batch.top <= batch.bottom) return;
                boolean glow = TARGETS.prepareEmission(emission != null && batch.hasGlow());
                if (glow) {
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, TARGETS.emissionFbo);
                    int w = (batch.width + 1) / 2, h = (batch.height + 1) / 2;
                    RenderSystem.viewport(0, 0, w, h);
                    // Six emission texels of blur plus bilinear support. Round outwards even
                    // for odd viewports. Every texel the composite can read is overwritten.
                    int x = Math.max(0, batch.left / 2 - 8), y = Math.max(0, batch.bottom / 2 - 8);
                    int right = Math.min(w, (batch.right + 1) / 2 + 8);
                    int top = Math.min(h, (batch.top + 1) / 2 + 8);
                    if (right > x && top > y) {
                        RenderSystem.enableScissor(x, y, right - x, top - y);
                        emissionPixels = (long) (right - x) * (top - y);
                        RenderSystem.setShaderTexture(0, TARGETS.sceneDepth);
                        bind(emission, batch);
                        drawQuad();
                        emissionPasses++;
                    } else {
                        glow = false;
                    }
                }
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, state.draw);
                RenderSystem.viewport(0, 0, batch.width, batch.height);
                RenderSystem.enableScissor(batch.left, batch.bottom, batch.right - batch.left, batch.top - batch.bottom);
                RenderSystem.setShaderTexture(0, TARGETS.sceneColor);
                RenderSystem.setShaderTexture(1, TARGETS.sceneDepth);
                // Bind a valid read-only texture even on drivers which validate unused sampler branches.
                RenderSystem.setShaderTexture(2, glow ? TARGETS.emission : TARGETS.sceneColor);
                bind(shader, batch);
                uniform(shader, "Scatter").set(batch.scatter);
                uniform(shader, "Bloom").set(glow ? 1f : 0f);
                drawQuad();
                compositePixels = (long) (batch.right - batch.left) * (batch.top - batch.bottom);
                composites++;
                if (batch.count > 1) multiFieldPasses++;
                lastProgram = shader.getId();
                lastResult = PostComposite.deferred() ? "after-pack" : "after-level";
            }
        } catch (RuntimeException | LinkageError error) {
            failed = true;
            lastResult = "failed";
            TARGETS.release();
            LogUtils.getLogger().warn("Scene optics failed until reload. Retaining world geometry", error);
        }
    }

    static boolean allowed() {
        var settings = VisualLibrary.settings();
        return !failed && shader != null && settings.energyShaders() && !settings.forceVanillaRendering()
                && (ClientShaderCompatibility.allowsCustomPrograms() || PostComposite.deferred());
    }

    private static void bind(ShaderInstance program, SceneOptics.Batch batch) {
        RenderSystem.setShader(() -> program);
        uniform(program, "InvProjection").set(batch.inverse);
        uniform(program, "LightPosition").set(batch.positions);
        uniform(program, "LightColor").set(batch.colors);
        uniform(program, "Screen").set(batch.screens);
        uniform(program, "Optics").set(batch.optics);
    }

    private static Uniform uniform(ShaderInstance program, String suffix) {
        Uniform uniform = program.getUniform("forbidden_hex_" + suffix);
        if (uniform == null) throw new IllegalStateException("Missing scene optics uniform " + suffix);
        return uniform;
    }

    private static void drawQuad() {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.vertex(-1, -1, 0).uv(0, 0).endVertex();
        builder.vertex(1, -1, 0).uv(1, 0).endVertex();
        builder.vertex(1, 1, 0).uv(1, 1).endVertex();
        builder.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(builder.end());
    }
}
