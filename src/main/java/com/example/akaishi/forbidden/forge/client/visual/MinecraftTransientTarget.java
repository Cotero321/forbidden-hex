package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.visual.api.client.pipeline.TransientTexturePool;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/** A single pipeline-owned attachment. No host clear, implicit colour attachment or viewport change. */
public final class MinecraftTransientTarget implements TransientTexturePool.Target {
    private final int width, height;
    private final VisualRenderGraph.PixelFormat format;
    private int framebuffer, texture;

    public MinecraftTransientTarget(VisualRenderGraph.TextureDescriptor descriptor,
                                     VisualRenderGraph.TextureExtent extent) {
        RenderSystem.assertOnRenderThread();
        if (descriptor.samples() != 1) throw new IllegalArgumentException("Only single-sample graph textures are supported");
        width = extent.width();
        height = extent.height();
        format = descriptor.format();
        if (Math.max(width, height) > GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE)) {
            throw new IllegalArgumentException("Graph texture exceeds the device limit");
        }
        int internal = switch (format) {
            case R8 -> GL30.GL_R8;
            case RGBA8 -> GL11.GL_RGBA8;
            case RGBA16F -> GL30.GL_RGBA16F;
            case DEPTH16 -> GL14.GL_DEPTH_COMPONENT16;
            case DEPTH24 -> GL14.GL_DEPTH_COMPONENT24;
            case DEPTH32 -> GL14.GL_DEPTH_COMPONENT32;
            case DEPTH32F -> GL30.GL_DEPTH_COMPONENT32F;
            case DEPTH24_STENCIL8 -> GL30.GL_DEPTH24_STENCIL8;
            case DEPTH32F_STENCIL8 -> GL30.GL_DEPTH32F_STENCIL8;
        };
        boolean depthStencil = format == VisualRenderGraph.PixelFormat.DEPTH24_STENCIL8
                || format == VisualRenderGraph.PixelFormat.DEPTH32F_STENCIL8;
        int channels = depthStencil ? GL30.GL_DEPTH_STENCIL
                : format.depth() ? GL11.GL_DEPTH_COMPONENT
                : format == VisualRenderGraph.PixelFormat.R8 ? GL11.GL_RED : GL11.GL_RGBA;
        int type = switch (format) {
            case DEPTH16, DEPTH24, DEPTH32 -> GL11.GL_UNSIGNED_INT;
            case DEPTH24_STENCIL8 -> GL30.GL_UNSIGNED_INT_24_8;
            case DEPTH32F_STENCIL8 -> GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV;
            case RGBA16F, DEPTH32F -> GL11.GL_FLOAT;
            default -> GL11.GL_UNSIGNED_BYTE;
        };
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int unpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            texture = GL11.glGenTextures();
            framebuffer = GL30.glGenFramebuffers();
            if (texture == 0 || framebuffer == 0) throw new IllegalStateException("Could not allocate graph target");
            GlStateManager._bindTexture(texture);
            int filter = descriptor.filter() == VisualRenderGraph.Filter.LINEAR ? GL11.GL_LINEAR : GL11.GL_NEAREST;
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            if (unpack != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internal, width, height, 0, channels, type, 0L);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            int attachment = depthStencil ? GL30.GL_DEPTH_STENCIL_ATTACHMENT
                    : format.depth() ? GL30.GL_DEPTH_ATTACHMENT : GL30.GL_COLOR_ATTACHMENT0;
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D, texture, 0);
            GL11.glDrawBuffer(format.depth() ? GL11.GL_NONE : attachment);
            GL11.glReadBuffer(format.depth() ? GL11.GL_NONE : attachment);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Incomplete " + format + " graph target: 0x" + Integer.toHexString(status));
            }
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            if (unpack != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
            GlStateManager._bindTexture(previous);
            GlStateManager._activeTexture(active);
        }
    }

    @Override public int framebufferId() { return framebuffer; }
    @Override public int textureId() { return texture; }
    @Override public int width() { return width; }
    @Override public int height() { return height; }
    @Override public VisualRenderGraph.PixelFormat format() { return format; }

    @Override
    public void bindWrite(boolean setViewport) {
        RenderSystem.assertOnRenderThread();
        if (framebuffer == 0) throw new IllegalStateException("Render target is closed");
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
        if (setViewport) RenderSystem.viewport(0, 0, width, height);
    }

    @Override
    public void close() {
        RenderSystem.assertOnRenderThread();
        if (framebuffer != 0) GL30.glDeleteFramebuffers(framebuffer);
        if (texture != 0) GlStateManager._deleteTexture(texture);
        framebuffer = texture = 0;
    }
}
