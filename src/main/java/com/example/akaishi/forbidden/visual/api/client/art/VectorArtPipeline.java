package com.example.akaishi.forbidden.visual.api.client.art;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.VisualSettings;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * Dedicated GPU pipeline for multi-layer UVA1 vector illustrations ({@code forbidden_hex:vector_art}).
 *
 * <p>Designed for post-world / post-shader-composite GUI & held-book rendering ({@code RenderGuiEvent.Pre}), matching
 * {@link com.example.akaishi.forbidden.visual.api.client.text.VectorText}: illustrations never enter a shader pack's
 * gbuffers and preserve crisp analytical curves, ink wash blur, and subtle parchment grain under any shader pack.
 * Every draw call saves and restores projection, model-view, shader, texture unit 0, blend, depth, and cull states.
 */
@Mod.EventBusSubscriber(modid = VisualLibrary.NAMESPACE, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class VectorArtPipeline {
    public static final ResourceLocation SHADER_ID = VisualLibrary.id("vector_art");
    private static final String VIEW_HEIGHT = "forbidden_hex_ViewHeight";
    private static final String BANDS = "forbidden_hex_Bands";
    private static final String FIXED = "forbidden_hex_Fixed";
    private static final String BLUR_STEP_UNIFORM = "forbidden_hex_BlurStep";

    private static final float BLUR_STEP = 0.125f;
    private static final int MAX_BLUR_LEVEL = 0x3F;
    private static final int MAX_GRAIN_LEVEL = 0x7;

    private static final BufferBuilder BUFFER = new BufferBuilder(1 << 16);
    private static ShaderInstance shader;
    private static boolean drawing;

    public interface Sink {
        /**
         * Queues a sub-region {@code [u0, v0]..[u1, v1]} (in artwork viewBox units) mapped into page quad
         * {@code [x0, y0]..[x1, y1]} under {@code pose}, tinted by {@code tintArgb} ({@code 0xFFFFFFFF} = unchanged)
         * and softened by {@code extraBlur} art units.
         */
        void region(Matrix4f pose, float x0, float y0, float x1, float y1,
                    float u0, float v0, float u1, float v1, int tintArgb, float extraBlur);
    }

    private VectorArtPipeline() {
    }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) {
        shader = null;
        try {
            ShaderInstance instance = new ShaderInstance(event.getResourceProvider(), SHADER_ID,
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
            if (instance.getUniform(VIEW_HEIGHT) == null || instance.getUniform(BANDS) == null
                    || instance.getUniform(FIXED) == null || instance.getUniform(BLUR_STEP_UNIFORM) == null) {
                instance.close();
                throw new IllegalArgumentException("Missing vector_art uniform");
            }
            event.registerShader(instance, loaded -> {
                shader = loaded;
                LogUtils.getLogger().info("Loaded vector art shader");
            });
        } catch (IOException | RuntimeException exception) {
            shader = null;
            LogUtils.getLogger().warn("Vector art shader unavailable; vector illustrations skipped", exception);
        }
    }

    /** True when the dedicated vector art shader is loaded and permitted after world/shader composite. */
    public static boolean availableAfterWorld() {
        VisualSettings settings = VisualLibrary.settings();
        return shader != null && settings.energyShaders() && !settings.forceVanillaRendering()
                && ClientShaderCompatibility.state() != ShaderCompatibility.State.UNKNOWN;
    }

    /** Draws one or more regions of {@code asset} immediately under {@code projection} and {@code modelView}. */
    public static boolean draw(VectorArtAsset asset, Matrix4f projection, Matrix4f modelView, Consumer<Sink> content) {
        RenderSystem.assertOnRenderThread();
        ShaderInstance program = shader;
        if (drawing || asset == null || program == null || !availableAfterWorld()) {
            return false;
        }
        int texture = asset.textureId();
        if (texture < 0) {
            return false;
        }
        drawing = true;
        try {
            BUFFER.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
            int[] count = {0};
            Sink sink = (pose, x0, y0, x1, y1, u0, v0, u1, v1, tintArgb, extraBlur) -> {
                if (x1 <= x0 || y1 <= y0 || u1 <= u0 || v1 <= v0) {
                    return;
                }
                int emitted = emitAsset(asset, pose, x0, y0, x1, y1, u0, v0, u1, v1, tintArgb, Math.max(0f, extraBlur));
                count[0] += emitted;
            };
            try {
                content.accept(sink);
            } catch (RuntimeException exception) {
                BUFFER.end().release();
                throw exception;
            }
            BufferBuilder.RenderedBuffer rendered = BUFFER.end();
            if (count[0] == 0) {
                rendered.release();
                return true;
            }
            submit(program, asset, texture, projection, modelView, rendered);
            return true;
        } finally {
            drawing = false;
        }
    }

    private static int emitAsset(VectorArtAsset asset, Matrix4f pose,
                                 float x0, float y0, float x1, float y1,
                                 float u0, float v0, float u1, float v1,
                                 int tintArgb, float extraBlur) {
        int emitted = 0;
        float invDu = 1f / (u1 - u0);
        float invDv = 1f / (v1 - v0);
        float dx = x1 - x0;
        float dy = y1 - y0;
        for (VectorArtAsset.Layer layer : asset.layers()) {
            if (!layer.visible()) {
                continue;
            }
            int color = multiplyArgb(layer.argb(), tintArgb);
            if (((color >>> 24) & 0xFF) == 0) {
                continue;
            }
            float totalBlur = layer.blur() + extraBlur;
            int blurLevel = Math.max(0, Math.min(MAX_BLUR_LEVEL, Math.round(totalBlur / BLUR_STEP)));
            int grainLevel = Math.max(0, Math.min(MAX_GRAIN_LEVEL, Math.round(layer.grain() * MAX_GRAIN_LEVEL)));
            float pad = blurLevel * BLUR_STEP * 1.4f + 1.0f;

            float cu0 = Math.max(u0, layer.minX() - pad);
            float cv0 = Math.max(v0, layer.minY() - pad);
            float cu1 = Math.min(u1, layer.maxX() + pad);
            float cv1 = Math.min(v1, layer.maxY() + pad);
            if (cu1 <= cu0 || cv1 <= cv0) {
                continue;
            }

            float qx0 = x0 + (cu0 - u0) * invDu * dx;
            float qx1 = x0 + (cu1 - u0) * invDu * dx;
            float qy0 = y0 + (cv0 - v0) * invDv * dy;
            float qy1 = y0 + (cv1 - v0) * invDv * dy;

            int lo = layer.base() & 0x7FFF;
            int hi = ((layer.base() >>> 15) & 0x3F) | (blurLevel << 6) | (grainLevel << 12);

            BUFFER.vertex(pose, qx0, qy0, 0).color(color).uv(cu0, cv0).uv2(lo, hi).endVertex();
            BUFFER.vertex(pose, qx0, qy1, 0).color(color).uv(cu0, cv1).uv2(lo, hi).endVertex();
            BUFFER.vertex(pose, qx1, qy1, 0).color(color).uv(cu1, cv1).uv2(lo, hi).endVertex();
            BUFFER.vertex(pose, qx1, qy0, 0).color(color).uv(cu1, cv0).uv2(lo, hi).endVertex();
            emitted++;
        }
        return emitted;
    }

    private static int multiplyArgb(int a, int b) {
        if (b == 0xFFFFFFFF) {
            return a;
        }
        int aa = ((a >>> 24) & 0xFF) * ((b >>> 24) & 0xFF) / 255;
        int rr = ((a >>> 16) & 0xFF) * ((b >>> 16) & 0xFF) / 255;
        int gg = ((a >>> 8) & 0xFF) * ((b >>> 8) & 0xFF) / 255;
        int bb = (a & 0xFF) * (b & 0xFF) / 255;
        return (aa << 24) | (rr << 16) | (gg << 8) | bb;
    }

    private static void submit(ShaderInstance program, VectorArtAsset asset, int texture,
                               Matrix4f projection, Matrix4f modelView,
                               BufferBuilder.RenderedBuffer rendered) {
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        Matrix4f savedProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        ShaderInstance savedShader = RenderSystem.getShader();
        int savedTexture = RenderSystem.getShaderTexture(0);
        PoseStack modelViewStack = RenderSystem.getModelViewStack();
        modelViewStack.pushPose();
        try {
            modelViewStack.setIdentity();
            modelViewStack.mulPoseMatrix(modelView);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, VertexSorting.ORTHOGRAPHIC_Z);
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(() -> program);
            RenderSystem.setShaderTexture(0, texture);
            program.safeGetUniform(VIEW_HEIGHT).set(asset.viewHeight());
            program.safeGetUniform(BANDS).set((float) asset.bands());
            program.safeGetUniform(FIXED).set(asset.fixedOffset(), asset.fixedScale());
            program.safeGetUniform(BLUR_STEP_UNIFORM).set(BLUR_STEP);
            BufferUploader.drawWithShader(rendered);
        } finally {
            modelViewStack.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(savedProjection, savedSorting);
            if (blend) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (depth) {
                RenderSystem.enableDepthTest();
            } else {
                RenderSystem.disableDepthTest();
            }
            if (cull) {
                RenderSystem.enableCull();
            } else {
                RenderSystem.disableCull();
            }
            RenderSystem.setShader(() -> savedShader);
            RenderSystem.setShaderTexture(0, savedTexture);
        }
    }
}
