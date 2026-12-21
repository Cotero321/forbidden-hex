package com.example.akaishi.forbidden.visual.api.client.post;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.logging.LogUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/** Private, single sample attachments. Caller restores read/draw targets and bindings via OpticsState. */
final class OpticsTargets {
    int sceneColor, sceneDepth, emission, emissionFbo;
    private int sceneFbo, width, height, colorSource, depthSource, depthFormat;
    private boolean emissionFailed;

    long copiedPixels;

    boolean copy(RenderTarget main, SceneOptics.Batch batch) {
        int depth = main.getDepthTextureId();
        int color = main.getColorTextureId();
        if (color <= 0 || GL11.glGetInteger(GL11.GL_DRAW_BUFFER) != GL30.GL_COLOR_ATTACHMENT0
                || GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_TEXTURE
                || GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) != color) return false;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        if (GL11.glGetInteger(GL11.GL_READ_BUFFER) != GL30.GL_COLOR_ATTACHMENT0) return false;
        if (sceneFbo == 0 || width != main.width || height != main.height
                || colorSource != color || depthSource != depth || depthFormat == 0) {
            GlStateManager._bindTexture(color);
            if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != main.width
                    || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != main.height) return false;
            GlStateManager._bindTexture(depth);
            if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != main.width
                    || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != main.height) return false;
            int format = SceneDepthAttachment.boundFormat();
            release();
            width = main.width;
            height = main.height;
            colorSource = color;
            depthSource = depth;
            depthFormat = format;
            sceneFbo = GL30.glGenFramebuffers();
            sceneColor = GlStateManager._genTexture();
            attach(sceneFbo, sceneColor, width, height, GL11.GL_RGBA8);
            sceneDepth = GlStateManager._genTexture();
            if (sceneDepth <= 0) throw new IllegalStateException("Missing depth texture");
            GlStateManager._bindTexture(sceneDepth);
            SceneDepthAttachment.allocate(format, width, height, sceneDepth, sceneFbo);
            validate();
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneFbo);
        // Equal size, matched depth and nearest filtering permit one combined color + depth blit.
        // Bound all reads of the private snapshot: 156 px bend, 12 px smear or 2.6 px
        // dispersion, four depth taps and derivative helpers. Emission's padded region
        // fits inside this border too. Source pivots and midpoints lie inside the bounds.
        int pad = 176;
        int x = Math.max(0, batch.left - pad), y = Math.max(0, batch.bottom - pad);
        int right = Math.min(width, batch.right + pad), top = Math.min(height, batch.top + pad);
        copiedPixels = (long) (right - x) * (top - y);
        GlStateManager._glBlitFrameBuffer(x, y, right, top, x, y, right, top,
                GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        return true;
    }

    boolean prepareEmission(boolean requested) {
        if (!requested || emissionFailed) {
            releaseEmission();
            return false;
        }
        if (emission == 0) {
            try {
                emissionFbo = GL30.glGenFramebuffers();
                emission = GlStateManager._genTexture();
                attach(emissionFbo, emission, (width + 1) / 2, (height + 1) / 2, GL30.GL_RGBA16F);
                validate();
            } catch (RuntimeException | LinkageError error) {
                releaseEmission();
                emissionFailed = true;
                LogUtils.getLogger().warn("Private emission target unavailable. Skipping bloom", error);
                return false;
            }
        }
        return true;
    }

    private static void attach(int framebuffer, int texture, int width, int height, int format) {
        if (framebuffer <= 0 || texture <= 0) throw new IllegalStateException("Missing optics target");
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        int unpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        if (unpack != 0) GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        try {
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0, GL11.GL_RGBA,
                    format == GL30.GL_RGBA16F ? GL30.GL_HALF_FLOAT : GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        } finally {
            if (unpack != 0) GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
        }
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
    }

    private static void validate() {
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Incomplete private optics framebuffer");
        }
    }

    private void releaseEmission() {
        if (emissionFbo != 0) GL30.glDeleteFramebuffers(emissionFbo);
        if (emission != 0) GlStateManager._deleteTexture(emission);
        emissionFbo = emission = 0;
    }

    void release() {
        releaseEmission();
        emissionFailed = false;
        if (sceneFbo != 0) GL30.glDeleteFramebuffers(sceneFbo);
        if (sceneColor != 0) GlStateManager._deleteTexture(sceneColor);
        if (sceneDepth != 0) GlStateManager._deleteTexture(sceneDepth);
        width = height = sceneFbo = sceneColor = sceneDepth = colorSource = depthSource = depthFormat = 0;
    }
}
