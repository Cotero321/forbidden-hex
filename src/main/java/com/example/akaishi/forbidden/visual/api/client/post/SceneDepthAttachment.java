package com.example.akaishi.forbidden.visual.api.client.post;

import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL21;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.lwjgl.opengl.GL30;

/** Shared format mapping for private, single-sample depth copies. Caller owns the FBO and restores bindings. */
final class SceneDepthAttachment {
    private record DepthFormat(int internalFormat, int format, int type, int attachment) { }

    private static final int[] VIEWPORT = new int[4];
    private static final float[] DEPTH_RANGE = new float[2];

    private SceneDepthAttachment() { }

    /** Render thread only. Do not rebind a foreign, partial, or multisampled pass. */
    static boolean canCopy(RenderTarget main, int draw) {
        int depth = main.getDepthTextureId();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, VIEWPORT);
        GL11.glGetFloatv(GL11.GL_DEPTH_RANGE, DEPTH_RANGE);
        if (draw != main.frameBufferId || draw <= 0 || depth <= 0 || GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
                || VIEWPORT[0] != 0 || VIEWPORT[1] != 0 || VIEWPORT[2] != main.width || VIEWPORT[3] != main.height
                || main.width < 1 || main.height < 1 || (long) main.width * main.height > 8_388_608L
                || GL11.glGetInteger(GL13.GL_SAMPLES) != 0 || DEPTH_RANGE[0] != 0 || DEPTH_RANGE[1] != 1
                || GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE
                || GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                        GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_TEXTURE
                || GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                        GL30.GL_FRAMEBUFFER_ATTACHMENT_TEXTURE_LEVEL) != 0
                || GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                        GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) != depth) return false;
        return true;
    }

    // Some Minecraft targets request unsized GL_DEPTH_COMPONENT. Query the actual storage instead
    // of guessing D24 or D32F, since depth blits require matching formats.
    static int boundFormat() {
        int format = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        if (format != GL11.GL_DEPTH_COMPONENT) return format;
        int bits = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL14.GL_TEXTURE_DEPTH_SIZE);
        int type = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL30.GL_TEXTURE_DEPTH_TYPE);
        if (type == GL11.GL_FLOAT && bits == 32) return GL30.GL_DEPTH_COMPONENT32F;
        if (type == GL30.GL_UNSIGNED_NORMALIZED) {
            if (bits == 16) return GL14.GL_DEPTH_COMPONENT16;
            if (bits == 24) return GL14.GL_DEPTH_COMPONENT24;
            if (bits == 32) return GL14.GL_DEPTH_COMPONENT32;
        }
        return format;
    }

    static void allocate(int sourceFormat, int width, int height, int texture, int targetFramebuffer) {
        DepthFormat format = switch (sourceFormat) {
            case GL30.GL_DEPTH32F_STENCIL8 -> new DepthFormat(GL30.GL_DEPTH32F_STENCIL8, GL30.GL_DEPTH_STENCIL, GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV, GL30.GL_DEPTH_STENCIL_ATTACHMENT);
            case GL30.GL_DEPTH24_STENCIL8 -> new DepthFormat(GL30.GL_DEPTH24_STENCIL8, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, GL30.GL_DEPTH_STENCIL_ATTACHMENT);
            case GL30.GL_DEPTH_COMPONENT32F -> new DepthFormat(GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL30.GL_DEPTH_ATTACHMENT);
            case GL14.GL_DEPTH_COMPONENT32 -> new DepthFormat(GL14.GL_DEPTH_COMPONENT32, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_INT, GL30.GL_DEPTH_ATTACHMENT);
            case GL14.GL_DEPTH_COMPONENT24 -> new DepthFormat(GL14.GL_DEPTH_COMPONENT24, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_INT, GL30.GL_DEPTH_ATTACHMENT);
            case GL14.GL_DEPTH_COMPONENT16 -> new DepthFormat(GL14.GL_DEPTH_COMPONENT16, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_SHORT, GL30.GL_DEPTH_ATTACHMENT);
            default -> throw new IllegalStateException("Unsupported main depth texture format: 0x" + Integer.toHexString(sourceFormat));
        };
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        int unpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        if (unpack != 0) GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        try {
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format.internalFormat(), width, height, 0,
                    format.format(), format.type(), (java.nio.ByteBuffer) null);
        } finally {
            if (unpack != 0) GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, targetFramebuffer);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, format.attachment(), GL11.GL_TEXTURE_2D, texture, 0);
    }
}
