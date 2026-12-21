package com.example.akaishi.forbidden.visual.internal.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

/** One snapshot per occupied world pass, shared by its layers. Immediate surfaces use their own. */
final class LayerRenderState {
    private final PoseStack.Pose modelViewTop = RenderSystem.getModelViewStack().last();
    private final Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
    private final VertexSorting sorting = RenderSystem.getVertexSorting();
    private final ShaderInstance shader = RenderSystem.getShader();
    private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
    private final float[] fogColor = RenderSystem.getShaderFogColor().clone();
    private final FogShape fogShape = RenderSystem.getShaderFogShape();
    private final int overlay = RenderSystem.getShaderTexture(1);
    private final int drawTarget = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
    private final int readTarget = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
    private final int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
    private final int[] viewport = new int[4];
    private final int[] scissorBox = new int[4];
    private final boolean red, green, blue, alpha;
    private final float fogStart = RenderSystem.getShaderFogStart();
    private final float fogEnd = RenderSystem.getShaderFogEnd();
    private final float[] color = RenderSystem.getShaderColor().clone();
    private final int texture = RenderSystem.getShaderTexture(0);
    private final int light = RenderSystem.getShaderTexture(2);
    private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
    private final boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
    private final boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
    private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
    private final boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
    private final int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
    private final int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
    private final int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);

    LayerRenderState() {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox);
        try (var stack = MemoryStack.stackPush()) {
            var mask = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            red = mask.get(0) != 0;
            green = mask.get(1) != 0;
            blue = mask.get(2) != 0;
            alpha = mask.get(3) != 0;
        }
    }

    void restore() {
        // A failed RenderType may leave an extra view-offset push above our own.
        var stack = RenderSystem.getModelViewStack();
        if (stack.last() != modelViewTop) {
            while (!stack.clear() && stack.last() != modelViewTop) stack.popPose();
            RenderSystem.applyModelViewMatrix();
        }
        // Restore the caller's targets, including a separate read framebuffer.
        if (GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != drawTarget) {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawTarget);
        }
        if (GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) != readTarget) {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readTarget);
        }
        RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
        else RenderSystem.disableScissor();
        RenderSystem.colorMask(red, green, blue, alpha);
        RenderSystem.setShaderTexture(1, overlay);
        RenderSystem.setShaderFogShape(fogShape);
        RenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
        RenderSystem.setProjectionMatrix(projection, sorting);
        RenderSystem.setShader(() -> shader);
        if (GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != program) GlStateManager._glUseProgram(program);
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
        RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShaderTexture(2, light);
        // Fullscreen passes bind graph inputs to texture units 0..2. Preserve the caller's
        // active unit as well, since a shader-pack or later Forge stage may have selected another.
        GlStateManager._activeTexture(activeTexture);
        RenderSystem.depthMask(depthMask);
        RenderSystem.depthFunc(depthFunc);
        if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
    }
}
