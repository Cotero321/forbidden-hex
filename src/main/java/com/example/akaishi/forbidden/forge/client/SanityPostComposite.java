package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.AkaishiMod;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.logging.LogUtils;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualClock;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.post.ClientPostEffects;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;

/** The sanity color pass on the final world image of an active shader pack. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SanityPostComposite implements PostCompositeLayer {
    static final SanityPostComposite INSTANCE = new SanityPostComposite();

    private TextureTarget output;
    private PostPass pass;
    private boolean rendered;
    private boolean failed;
    private volatile boolean reloadPending;

    private SanityPostComposite() { }

    @SubscribeEvent
    public static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> INSTANCE.reloadPending = true);
    }

    boolean rendered() {
        return rendered;
    }

    void beginFrame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        rendered = false;
        if (reloadPending) {
            reloadPending = false;
            failed = false;
            release();
        }
        if (pass != null && (!PostComposite.deferred() || !canDraw())) {
            release();
        }
    }

    @Override
    public boolean ready(Frame frame) {
        return !rendered && !failed && !reloadPending && canDraw();
    }

    @Override
    public void render(Frame frame) {
        if (!ready(frame)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        var main = minecraft.getMainRenderTarget();
        int width = main.width;
        int height = main.height;
        if (width <= 0 || height <= 0) {
            return;
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            DrawState state = DrawState.capture(stack);
            // The composite callback can only operate on Minecraft's final world color.
            if (state.drawFbo != main.frameBufferId) {
                if (!failed) {
                    LogUtils.getLogger().warn("Sanity post-composite did not receive Minecraft's main target");
                }
                failed = true;
                return;
            }
            try {
                RenderSystem.disableScissor();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                RenderSystem.disableBlend();
                RenderSystem.colorMask(true, true, true, true);
                GlStateManager._activeTexture(GL13.GL_TEXTURE0);
                if (output == null) {
                    output = new TextureTarget(width, height, false, Minecraft.ON_OSX);
                    pass = new PostPass(minecraft.getResourceManager(), ForbiddenPostEffects.SANITY.toString(), main, output);
                    resizeProjection(width, height);
                } else if (output.width != width || output.height != height) {
                    output.resize(width, height, Minecraft.ON_OSX);
                    resizeProjection(width, height);
                }

                var program = pass.getEffect();
                ClientPostEffects.scalar(program, "VisualTime", ClientVisualClock.realSeconds());
                ForbiddenPostEffects.writeSanityUniforms(program);
                pass.process(0f);

                // Only copy color back. PostPass never clears the main target or touches scene depth.
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, output.frameBufferId);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
                GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height,
                        GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
                rendered = true;
            } catch (IOException | RuntimeException exception) {
                failed = true;
                release();
                LogUtils.getLogger().warn("Sanity post-composite disabled until resource reload", exception);
            } finally {
                state.restore();
            }
        }
    }

    private static boolean canDraw() {
        var settings = VisualLibrary.settings();
        return !settings.forceVanillaRendering() && settings.postEffects()
                && ForbiddenPostEffects.sanityStrength() * settings.postStrength() > ForbiddenPostEffects.MIN_STRENGTH
                && Minecraft.getInstance().player != null;
    }

    private void resizeProjection(int width, int height) {
        pass.setOrthoMatrix(new Matrix4f().setOrtho(0f, width, 0f, height, 0.1f, 1000f));
    }

    /** Closes only the private pass and its scratch color target. */
    void release() {
        rendered = false;
        if (output == null) {
            return;
        }
        int readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            if (pass != null) {
                pass.close();
            }
            output.destroyBuffers();
        } finally {
            pass = null;
            output = null;
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
            GlStateManager._bindTexture(texture);
        }
    }

    /** Captures the state changed by the vanilla PostPass and the color copy. */
    private record DrawState(int readFbo, int drawFbo, int program, int activeTexture, int texture0,
                             int vao, int arrayBuffer, boolean depth, boolean depthWrite, int depthFunc,
                             boolean cull, boolean blend, int srcRgb, int dstRgb, int srcAlpha, int dstAlpha,
                             int eqRgb, int eqAlpha, boolean scissor, java.nio.IntBuffer scissorBox,
                             java.nio.IntBuffer viewport, java.nio.ByteBuffer colorMask, java.nio.FloatBuffer clearColor) {
        static DrawState capture(MemoryStack stack) {
            int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            int texture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GlStateManager._activeTexture(activeTexture);
            var viewport = stack.mallocInt(4);
            var scissorBox = stack.mallocInt(4);
            var colorMask = stack.malloc(4);
            var clearColor = stack.mallocFloat(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);
            GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColor);
            return new DrawState(GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),
                    GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM),
                    activeTexture, texture0, GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING),
                    GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING), GL11.glIsEnabled(GL11.GL_DEPTH_TEST),
                    GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), GL11.glGetInteger(GL11.GL_DEPTH_FUNC),
                    GL11.glIsEnabled(GL11.GL_CULL_FACE), GL11.glIsEnabled(GL11.GL_BLEND),
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA),
                    GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB), GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA),
                    GL11.glIsEnabled(GL11.GL_SCISSOR_TEST), scissorBox, viewport, colorMask, clearColor);
        }

        void restore() {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
            GlStateManager._glUseProgram(program);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(texture0);
            GlStateManager._activeTexture(activeTexture);
            BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.depthMask(depthWrite);
            RenderSystem.depthFunc(depthFunc);
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            GL20.glBlendEquationSeparate(eqRgb, eqAlpha);
            if (scissor) {
                RenderSystem.enableScissor(scissorBox.get(0), scissorBox.get(1), scissorBox.get(2), scissorBox.get(3));
            }
            RenderSystem.viewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            RenderSystem.colorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
            RenderSystem.clearColor(clearColor.get(0), clearColor.get(1), clearColor.get(2), clearColor.get(3));
        }
    }
}
