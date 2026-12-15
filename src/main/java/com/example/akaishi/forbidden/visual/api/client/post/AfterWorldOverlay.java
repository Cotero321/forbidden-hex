package com.example.akaishi.forbidden.visual.api.client.post;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.util.function.Consumer;

/** A depth-tested 3D layer composited after the world, before the HUD. */
@Mod.EventBusSubscriber(modid = VisualLibrary.NAMESPACE, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AfterWorldOverlay {
    private static ShaderInstance shader;
    private static final BufferBuilder QUAD = new BufferBuilder(256);
    private static boolean drawingScene;

    private AfterWorldOverlay() {
    }

    /** Tint multiplies the layer image in the final composite. */
    public record Context(Matrix4f projection, Matrix4f modelView, float red, float green, float blue) {
    }

    /** True only while drawing into a layer's private target, outside the world shader pass. */
    public static boolean drawingScene() {
        return drawingScene;
    }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) {
        shader = null;
        try {
            ResourceLocation id = new ResourceLocation(VisualLibrary.NAMESPACE, "overlay_composite");
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION_TEX),
                    loaded -> shader = loaded);
        } catch (IOException exception) {
            LogUtils.getLogger().warn("After-world overlay shader unavailable", exception);
        }
    }

    public static final class Layer implements AutoCloseable {
        private final MultiBufferSource.BufferSource buffers =
                MultiBufferSource.immediate(new BufferBuilder(64 * 1024));
        private TextureTarget target;
        private ShaderInstance failedShader;

        /** Safe only at an after-world call site such as RenderGuiEvent.Pre. */
        public boolean available() {
            return shader != null && shader != failedShader && !VisualLibrary.settings().forceVanillaRendering();
        }

        public void render(Context context, Consumer<MultiBufferSource.BufferSource> scene) {
            ShaderInstance program = shader;
            if (!available() || drawingScene) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            int width = mc.getMainRenderTarget().width;
            int height = mc.getMainRenderTarget().height;
            if (width <= 0 || height <= 0) {
                return;
            }
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var viewport = stack.mallocInt(4);
                var scissor = stack.mallocInt(4);
                var clearColor = stack.mallocFloat(4);
                var colorMask = stack.malloc(4);
                GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
                GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissor);
                GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColor);
                GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);
                DrawState state = DrawState.capture();
                PoseStack modelView = RenderSystem.getModelViewStack();
                modelView.pushPose();
                try {
                    RenderSystem.disableScissor();
                    prepare(width, height);
                    drawScene(context, scene, modelView);
                    state.bindFramebuffer();
                    RenderSystem.viewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
                    composite(program, context);
                } catch (RuntimeException exception) {
                    failedShader = program;
                    LogUtils.getLogger().warn("After-world layer failed; using the caller's fallback", exception);
                } finally {
                    modelView.popPose();
                    RenderSystem.applyModelViewMatrix();
                    state.restore();
                    RenderSystem.clearColor(clearColor.get(0), clearColor.get(1), clearColor.get(2), clearColor.get(3));
                    RenderSystem.colorMask(colorMask.get(0) != 0, colorMask.get(1) != 0,
                            colorMask.get(2) != 0, colorMask.get(3) != 0);
                    if (state.scissor()) {
                        RenderSystem.enableScissor(scissor.get(0), scissor.get(1), scissor.get(2), scissor.get(3));
                    }
                    RenderSystem.viewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
                }
            }
        }

        private void prepare(int width, int height) {
            if (target == null) {
                target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
                target.setClearColor(0, 0, 0, 0);
            } else if (target.width != width || target.height != height) {
                target.resize(width, height, Minecraft.ON_OSX);
            }
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
        }

        private void drawScene(Context context, Consumer<MultiBufferSource.BufferSource> scene, PoseStack modelView) {
            modelView.setIdentity();
            modelView.mulPoseMatrix(context.modelView());
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(context.projection(), VertexSorting.DISTANCE_TO_ORIGIN);
            drawingScene = true;
            try {
                scene.accept(buffers);
            } finally {
                drawingScene = false;
                buffers.endBatch();
            }
        }

        private void composite(ShaderInstance program, Context context) {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(() -> program);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            program.safeGetUniform("forbidden_hex_Tint").set(context.red(), context.green(), context.blue());
            QUAD.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            QUAD.vertex(-1, -1, 0).uv(0, 0).endVertex();
            QUAD.vertex(1, -1, 0).uv(1, 0).endVertex();
            QUAD.vertex(1, 1, 0).uv(1, 1).endVertex();
            QUAD.vertex(-1, 1, 0).uv(0, 1).endVertex();
            BufferUploader.drawWithShader(QUAD.end());
        }

        @Override
        public void close() {
            if (target != null) {
                int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
                int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
                target.destroyBuffers();
                target = null;
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            }
        }
    }

    private record DrawState(Matrix4f projection, VertexSorting sorting, ShaderInstance shader, int texture,
                             int readFbo, int drawFbo, boolean depth, int depthFunc, boolean depthWrite, boolean cull,
                             boolean blend, boolean scissor, int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        static DrawState capture() {
            return new DrawState(new Matrix4f(RenderSystem.getProjectionMatrix()), RenderSystem.getVertexSorting(),
                    RenderSystem.getShader(), RenderSystem.getShaderTexture(0),
                    GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),
                    GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),
                    GL11.glIsEnabled(GL11.GL_DEPTH_TEST), GL11.glGetInteger(GL11.GL_DEPTH_FUNC),
                    GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), GL11.glIsEnabled(GL11.GL_CULL_FACE),
                    GL11.glIsEnabled(GL11.GL_BLEND), GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA));
        }

        void bindFramebuffer() {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
        }

        void restore() {
            bindFramebuffer();
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.depthFunc(depthFunc);
            RenderSystem.depthMask(depthWrite);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        }
    }
}
