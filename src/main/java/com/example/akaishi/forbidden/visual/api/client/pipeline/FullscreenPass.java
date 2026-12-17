package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;

import java.util.List;
import java.util.Objects;

/** Small shader-backed full-screen draw primitive for graph passes. State restoration is owned by the graph executor. */
public final class FullscreenPass {
    public enum BlendMode { REPLACE, PREMULTIPLIED_ALPHA, ADDITIVE }

    private FullscreenPass() { }

    /**
     * Binds up to three pass-declared readable resources to texture slots 0..2 and draws a clip-space quad.
     * Shader sampler declarations and uniforms remain explicit in the caller's registered program.
     */
    public static void draw(ShaderInstance shader, VisualRenderGraph.PassContext<?> pass,
                            List<String> sampledResources, BlendMode blendMode) {
        RenderSystem.assertOnRenderThread();
        Objects.requireNonNull(shader, "shader");
        Objects.requireNonNull(pass, "pass");
        Objects.requireNonNull(sampledResources, "sampledResources");
        Objects.requireNonNull(blendMode, "blendMode");
        if (sampledResources.isEmpty() || sampledResources.size() > 3) {
            throw new IllegalArgumentException("Fullscreen passes require one to three declared input textures");
        }
        for (int slot = 0; slot < sampledResources.size(); slot++) {
            String id = sampledResources.get(slot);
            if (!pass.reads(id) || pass.writes(id)) {
                throw new IllegalArgumentException("Fullscreen input must be declared read-only: " + id);
            }
            var binding = pass.resource(id);
            if (binding.textureId() <= 0) throw new IllegalStateException("Missing sampled texture");
            shader.setSampler("Sampler" + slot, binding.textureId());
        }
        if (pass.resources().stream().noneMatch(use -> pass.writes(use.resourceId()))) {
            throw new IllegalArgumentException("Fullscreen pass requires a declared output");
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.disableScissor();
        RenderSystem.colorMask(true, true, true, true);
        // ShaderInstance.apply installs its own blend defaults. Apply the graph policy afterwards.
        try {
            shader.apply();
            RenderSystem.blendEquation(org.lwjgl.opengl.GL14.GL_FUNC_ADD);
            configureBlend(blendMode);
            drawQuad();
        } finally {
            shader.clear();
        }
    }

    private static void configureBlend(BlendMode blendMode) {
        switch (blendMode) {
            case REPLACE -> RenderSystem.disableBlend();
            case PREMULTIPLIED_ALPHA -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            }
            case ADDITIVE -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE,
                        GL11.GL_ONE, GL11.GL_ONE);
            }
        }
    }

    private static void drawQuad() {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.vertex(-1, -1, 0).uv(0, 0).endVertex();
        builder.vertex(1, -1, 0).uv(1, 0).endVertex();
        builder.vertex(1, 1, 0).uv(1, 1).endVertex();
        builder.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.draw(builder.end());
    }
}
