package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.forge.client.visual.MinecraftTransientTarget;
import com.example.akaishi.forbidden.visual.api.client.pipeline.TransientTexturePool;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import com.mojang.blaze3d.vertex.BufferUploader;

import java.util.List;

/** Binds at most one declared output per pass and restores the caller state on every exit path. */
public final class RenderGraphPassExecutor {
    private RenderGraphPassExecutor() { }

    /** Additional hardware state touched by raw shader draws, scoped only to graph passes. */
    private static final class GraphBindings {
        private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        private final int equationRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        private final int equationAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        private final int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        private final int buffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        private final int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        private final int[] textures = new int[3];

        GraphBindings() {
            for (int slot = 0; slot < textures.length; slot++) {
                GlStateManager._activeTexture(GL13.GL_TEXTURE0 + slot);
                textures[slot] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            }
            GlStateManager._activeTexture(unit);
        }

        void restore() {
            for (int slot = 0; slot < textures.length; slot++) {
                GlStateManager._activeTexture(GL13.GL_TEXTURE0 + slot);
                GlStateManager._bindTexture(textures[slot]);
            }
            GlStateManager._activeTexture(unit);
            GL20.glBlendEquationSeparate(equationRgb, equationAlpha);
            GlStateManager._glUseProgram(program);
            BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        }
    }

    public static <C> VisualRenderGraph.PassExecutor<C> using(TransientTexturePool<MinecraftTransientTarget> pool) {
        return (pass, action) -> {
            RenderSystem.assertOnRenderThread();
            List<VisualRenderGraph.ResourceUse> outputs = pass.resources().stream()
                    .filter(use -> use.access() == VisualRenderGraph.Access.WRITE
                            || use.access() == VisualRenderGraph.Access.READ_WRITE).toList();
            if (outputs.size() > 1) {
                throw new IllegalStateException("Pass " + pass.passId() + " declares multiple writable outputs");
            }
            LayerRenderState saved = new LayerRenderState();
            GraphBindings bindings = new GraphBindings();
            try {
                if (!outputs.isEmpty()) {
                    String outputId = outputs.get(0).resourceId();
                    VisualRenderGraph.ResourceBinding binding = pass.resource(outputId);
                    if (binding.external()) {
                        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, binding.framebufferId());
                        RenderSystem.viewport(0, 0, binding.width(), binding.height());
                    } else {
                        pool.target(outputId).bindWrite(true);
                    }
                }
                action.execute(pass);
            } finally {
                try { bindings.restore(); }
                finally { saved.restore(); }
            }
        };
    }
}
