package com.example.akaishi.forbidden.visual.internal.client;

import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Per-view lazy shared scene depth/color snapshot pool.
 *
 * <p>Deduplicates full-screen framebuffer blits across multiple consumers (soft intersection,
 * depth-tested layers, scene optics) within the same view while enforcing strict read/write
 * feedback-loop guards, viewport-resize reallocation, host-FBO invalidation, and idempotent
 * render-thread disposal.</p>
 */
public final class FrameSnapshotPool implements AutoCloseable {
    /** Backend abstraction allowing deterministic headless lifecycle verification without a GL context. */
    public interface Backend {
        int allocateDepthTarget(int width, int height, int hostDepthTex);
        int allocateColorTarget(int width, int height, int hostColorTex);
        void copyDepth(int hostFbo, int depthTargetHandle, int width, int height);
        void copyColor(int hostFbo, int colorTargetHandle, int width, int height);
        int textureId(int targetHandle);
        void disposeTarget(int targetHandle);

        default int probeDepthFormat(int hostDepthTex) {
            return GL14.GL_DEPTH_COMPONENT24;
        }
    }

    private record DepthStorageSpec(int internalFormat, int pixelFormat, int pixelType, int attachment) { }

    public static final int DEFAULT_IDLE_FRAME_LIMIT = 30;
    private static final FrameSnapshotPool SHARED = new FrameSnapshotPool(new GlBackend());

    private final Backend backend;
    private long viewId = Long.MIN_VALUE;
    private int hostFbo;
    private int hostDepth;
    private int hostColor;
    private int width;
    private int height;

    private int depthTarget;
    private int depthFormat;
    private int colorTarget;
    private boolean depthValidForView;
    private boolean colorValidForView;
    private int depthIdleFrames;
    private int colorIdleFrames;
    private volatile boolean reloadPending;

    private int depthCopies;
    private int colorCopies;
    private int allocations;
    private int disposals;

    public FrameSnapshotPool(Backend backend) {
        this.backend = Objects.requireNonNull(backend, "backend");
    }

    public static FrameSnapshotPool shared() {
        return SHARED;
    }

    public static void requestSharedReload() {
        SHARED.requestReload();
    }

    public static void onResourceReload() {
        requestSharedReload();
    }

    public static void releaseShared() {
        SHARED.close();
    }

    public static boolean tickSharedIdle() {
        return SHARED.tickIdle();
    }

    /** Begins (or switches to) a view, invalidating stale snapshots and reallocating on resize/reload. */
    public void beginView(long viewId, int hostFbo, int hostDepth, int hostColor, int width, int height) {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("Invalid snapshot viewport: " + width + "x" + height);
        }
        boolean extentChanged = (this.width != 0 && (this.width != width || this.height != height));
        if (reloadPending || extentChanged) {
            releaseTargets();
            reloadPending = false;
        }
        if (this.viewId != viewId || this.hostFbo != hostFbo
                || this.hostDepth != hostDepth || this.hostColor != hostColor || extentChanged) {
            depthValidForView = false;
            colorValidForView = false;
        }
        this.viewId = viewId;
        this.hostFbo = hostFbo;
        this.hostDepth = hostDepth;
        this.hostColor = hostColor;
        this.width = width;
        this.height = height;
    }

    /** Returns the shared private depth snapshot texture ID for the current view, blitting at most once. */
    public int acquireDepthSnapshot(int activeWriteAttachmentId) {
        if (width < 1 || height < 1) {
            throw new IllegalStateException("FrameSnapshotPool.beginView must be called before acquiring snapshots");
        }
        int probedFormat = (depthTarget == 0 || !depthValidForView)
                ? backend.probeDepthFormat(hostDepth)
                : depthFormat;
        if (depthTarget != 0 && !depthValidForView && probedFormat != depthFormat) {
            releaseDepthTarget();
        }
        if (depthTarget == 0) {
            depthTarget = backend.allocateDepthTarget(width, height, hostDepth);
            if (depthTarget == 0) {
                throw new IllegalStateException("Failed to allocate private depth snapshot target");
            }
            depthFormat = probedFormat;
            allocations++;
        }
        int texId = backend.textureId(depthTarget);
        if (texId <= 0 || texId == activeWriteAttachmentId) {
            throw new IllegalStateException("Depth snapshot feedback loop on texture " + activeWriteAttachmentId);
        }
        if (!depthValidForView) {
            backend.copyDepth(hostFbo, depthTarget, width, height);
            depthCopies++;
            depthValidForView = true;
        }
        depthIdleFrames = 0;
        return texId;
    }

    /** Returns the shared private color snapshot texture ID for the current view, blitting at most once. */
    public int acquireColorSnapshot(int activeWriteAttachmentId) {
        if (width < 1 || height < 1) {
            throw new IllegalStateException("FrameSnapshotPool.beginView must be called before acquiring snapshots");
        }
        if (colorTarget == 0) {
            colorTarget = backend.allocateColorTarget(width, height, hostColor);
            if (colorTarget == 0) {
                throw new IllegalStateException("Failed to allocate private color snapshot target");
            }
            allocations++;
        }
        int texId = backend.textureId(colorTarget);
        if (texId <= 0 || texId == activeWriteAttachmentId) {
            throw new IllegalStateException("Color snapshot feedback loop on texture " + activeWriteAttachmentId);
        }
        if (!colorValidForView) {
            backend.copyColor(hostFbo, colorTarget, width, height);
            colorCopies++;
            colorValidForView = true;
        }
        colorIdleFrames = 0;
        return texId;
    }

    /** Marks the cached color snapshot dirty for the current view without releasing the pooled target. */
    public void invalidateColor() {
        colorValidForView = false;
    }

    /** Marks the cached depth snapshot dirty for the current view without releasing the pooled target. */
    public void invalidateDepth() {
        depthValidForView = false;
    }

    /** Marks targets for render-thread recreation on the next view (safe to call from reload listeners). */
    public void requestReload() {
        reloadPending = true;
    }

    /**
     * Advances per-target idle counters once per rendered frame and independently releases targets
     * that have been unused for more than {@link #DEFAULT_IDLE_FRAME_LIMIT} frames.
     *
     * @return {@code true} if at least one pooled target was released
     */
    public boolean tickIdle() {
        return tickIdle(DEFAULT_IDLE_FRAME_LIMIT);
    }

    /**
     * Advances per-target idle counters once per rendered frame and independently releases targets
     * that have been unused for more than {@code maxIdleFrames} frames.
     *
     * @return {@code true} if at least one pooled target was released
     */
    public boolean tickIdle(int maxIdleFrames) {
        if (maxIdleFrames < 1) {
            throw new IllegalArgumentException("maxIdleFrames must be >= 1: " + maxIdleFrames);
        }
        boolean released = false;
        if (reloadPending) {
            boolean hadTargets = depthTarget != 0 || colorTarget != 0;
            releaseTargets();
            reloadPending = false;
            return hadTargets;
        }
        if (depthTarget != 0 && ++depthIdleFrames > maxIdleFrames) {
            releaseDepthTarget();
            released = true;
        }
        if (colorTarget != 0 && ++colorIdleFrames > maxIdleFrames) {
            releaseColorTarget();
            released = true;
        }
        return released;
    }

    private void releaseDepthTarget() {
        if (depthTarget != 0) {
            int handle = depthTarget;
            depthTarget = 0;
            backend.disposeTarget(handle);
            disposals++;
        }
        depthFormat = 0;
        depthValidForView = false;
        depthIdleFrames = 0;
    }

    private void releaseColorTarget() {
        if (colorTarget != 0) {
            int handle = colorTarget;
            colorTarget = 0;
            backend.disposeTarget(handle);
            disposals++;
        }
        colorValidForView = false;
        colorIdleFrames = 0;
    }

    private void releaseTargets() {
        releaseDepthTarget();
        releaseColorTarget();
    }

    @Override
    public void close() {
        releaseTargets();
        viewId = Long.MIN_VALUE;
        hostFbo = 0;
        hostDepth = 0;
        hostColor = 0;
        width = 0;
        height = 0;
        reloadPending = false;
    }

    public int depthCopyCount() { return depthCopies; }
    public int colorCopyCount() { return colorCopies; }
    public int allocationCount() { return allocations; }
    public int disposedCount() { return disposals; }
    public boolean hasDepthTarget() { return depthTarget != 0; }
    public boolean hasColorTarget() { return colorTarget != 0; }
    public int liveTargets() { return (depthTarget != 0 ? 1 : 0) + (colorTarget != 0 ? 1 : 0); }

    /**
     * Resolves sized OpenGL depth/depth-stencil internal storage formats, including drivers and targets
     * that report unsized {@link GL11#GL_DEPTH_COMPONENT} or {@link GL30#GL_DEPTH_STENCIL}.
     */
    public static int resolveDepthInternalFormat(int rawInternalFormat, int depthBits, int stencilBits, int depthType) {
        if (isSizedDepthFormat(rawInternalFormat)) {
            return rawInternalFormat;
        }
        if (rawInternalFormat <= 0) {
            return GL14.GL_DEPTH_COMPONENT24;
        }
        if (stencilBits > 0 || rawInternalFormat == GL30.GL_DEPTH_STENCIL) {
            return (depthType == GL11.GL_FLOAT || depthBits > 24)
                    ? GL30.GL_DEPTH32F_STENCIL8
                    : GL30.GL_DEPTH24_STENCIL8;
        }
        if (rawInternalFormat == GL11.GL_DEPTH_COMPONENT) {
            if (depthType == GL11.GL_FLOAT) {
                return GL30.GL_DEPTH_COMPONENT32F;
            }
            if (depthBits == 16) return GL14.GL_DEPTH_COMPONENT16;
            if (depthBits == 32) return GL14.GL_DEPTH_COMPONENT32;
            return GL14.GL_DEPTH_COMPONENT24;
        }
        return rawInternalFormat;
    }

    private static boolean isSizedDepthFormat(int format) {
        return format == GL14.GL_DEPTH_COMPONENT16
                || format == GL14.GL_DEPTH_COMPONENT24
                || format == GL14.GL_DEPTH_COMPONENT32
                || format == GL30.GL_DEPTH_COMPONENT32F
                || format == GL30.GL_DEPTH24_STENCIL8
                || format == GL30.GL_DEPTH32F_STENCIL8;
    }

    private static DepthStorageSpec depthStorageSpec(int resolvedFormat) {
        return switch (resolvedFormat) {
            case GL14.GL_DEPTH_COMPONENT16 -> new DepthStorageSpec(
                    GL14.GL_DEPTH_COMPONENT16, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_SHORT, GL30.GL_DEPTH_ATTACHMENT);
            case GL14.GL_DEPTH_COMPONENT24 -> new DepthStorageSpec(
                    GL14.GL_DEPTH_COMPONENT24, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_INT, GL30.GL_DEPTH_ATTACHMENT);
            case GL14.GL_DEPTH_COMPONENT32 -> new DepthStorageSpec(
                    GL14.GL_DEPTH_COMPONENT32, GL11.GL_DEPTH_COMPONENT, GL11.GL_UNSIGNED_INT, GL30.GL_DEPTH_ATTACHMENT);
            case GL30.GL_DEPTH_COMPONENT32F -> new DepthStorageSpec(
                    GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL30.GL_DEPTH_ATTACHMENT);
            case GL30.GL_DEPTH24_STENCIL8 -> new DepthStorageSpec(
                    GL30.GL_DEPTH24_STENCIL8, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, GL30.GL_DEPTH_STENCIL_ATTACHMENT);
            case GL30.GL_DEPTH32F_STENCIL8 -> new DepthStorageSpec(
                    GL30.GL_DEPTH32F_STENCIL8, GL30.GL_DEPTH_STENCIL, GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV, GL30.GL_DEPTH_STENCIL_ATTACHMENT);
            default -> throw new IllegalStateException(
                    "Unsupported depth snapshot texture format: 0x" + Integer.toHexString(resolvedFormat));
        };
    }

    /** Render-thread OpenGL 3.0 framebuffer + texture pool backend with full GL state restoration. */
    private static final class GlBackend implements Backend {
        private final Map<Integer, int[]> targets = new HashMap<>();
        private int nextHandle = 1;

        @Override
        public int probeDepthFormat(int hostDepthTex) {
            if (hostDepthTex <= 0) {
                return GL14.GL_DEPTH_COMPONENT24;
            }
            int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                GlStateManager._bindTexture(hostDepthTex);
                return queryBoundDepthFormat();
            } finally {
                GlStateManager._bindTexture(prevTex);
                GlStateManager._activeTexture(prevActive);
            }
        }

        private static int queryBoundDepthFormat() {
            int raw = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
            if (isSizedDepthFormat(raw)) {
                return raw;
            }
            int depthBits = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL14.GL_TEXTURE_DEPTH_SIZE);
            int stencilBits = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL30.GL_TEXTURE_STENCIL_SIZE);
            int depthType = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL30.GL_TEXTURE_DEPTH_TYPE);
            return resolveDepthInternalFormat(raw, depthBits, stencilBits, depthType);
        }

        @Override
        public int allocateDepthTarget(int width, int height, int hostDepthTex) {
            int prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int prevUnpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
            int fbo = 0;
            int tex = 0;
            try {
                if (prevUnpack != 0) GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
                int resolvedFormat = GL14.GL_DEPTH_COMPONENT24;
                if (hostDepthTex > 0) {
                    GlStateManager._bindTexture(hostDepthTex);
                    resolvedFormat = queryBoundDepthFormat();
                }
                DepthStorageSpec spec = depthStorageSpec(resolvedFormat);
                fbo = GL30.glGenFramebuffers();
                tex = GlStateManager._genTexture();
                if (fbo <= 0 || tex <= 0) {
                    throw new IllegalStateException("Depth snapshot GL allocation failed");
                }
                GlStateManager._bindTexture(tex);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, spec.internalFormat(), width, height, 0,
                        spec.pixelFormat(), spec.pixelType(), (ByteBuffer) null);
                GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
                GL11.glDrawBuffer(GL11.GL_NONE);
                GL11.glReadBuffer(GL11.GL_NONE);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, spec.attachment(), GL11.GL_TEXTURE_2D, tex, 0);
                if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("Incomplete depth snapshot framebuffer");
                }
                int handle = nextHandle++;
                targets.put(handle, new int[]{fbo, tex});
                fbo = 0;
                tex = 0;
                return handle;
            } finally {
                if (tex > 0) GlStateManager._deleteTexture(tex);
                if (fbo > 0) GL30.glDeleteFramebuffers(fbo);
                if (prevUnpack != 0) GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prevUnpack);
                GlStateManager._bindTexture(prevTex);
                GlStateManager._activeTexture(prevActive);
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
            }
        }

        @Override
        public int allocateColorTarget(int width, int height, int hostColorTex) {
            int prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int prevUnpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
            int fbo = 0;
            int tex = 0;
            try {
                if (prevUnpack != 0) GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
                fbo = GL30.glGenFramebuffers();
                tex = GlStateManager._genTexture();
                if (fbo <= 0 || tex <= 0) {
                    throw new IllegalStateException("Color snapshot GL allocation failed");
                }
                GlStateManager._bindTexture(tex);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
                if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("Incomplete color snapshot framebuffer");
                }
                int handle = nextHandle++;
                targets.put(handle, new int[]{fbo, tex});
                fbo = 0;
                tex = 0;
                return handle;
            } finally {
                if (tex > 0) GlStateManager._deleteTexture(tex);
                if (fbo > 0) GL30.glDeleteFramebuffers(fbo);
                if (prevUnpack != 0) GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prevUnpack);
                GlStateManager._bindTexture(prevTex);
                GlStateManager._activeTexture(prevActive);
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
            }
        }

        @Override
        public void copyDepth(int hostFbo, int depthTargetHandle, int width, int height) {
            int[] pair = targets.get(depthTargetHandle);
            if (pair == null) throw new IllegalStateException("Invalid depth snapshot handle " + depthTargetHandle);
            blit(hostFbo, pair[0], width, height, GL11.GL_DEPTH_BUFFER_BIT);
        }

        @Override
        public void copyColor(int hostFbo, int colorTargetHandle, int width, int height) {
            int[] pair = targets.get(colorTargetHandle);
            if (pair == null) throw new IllegalStateException("Invalid color snapshot handle " + colorTargetHandle);
            blit(hostFbo, pair[0], width, height, GL11.GL_COLOR_BUFFER_BIT);
        }

        private static void blit(int srcFbo, int dstFbo, int width, int height, int mask) {
            int prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            try {
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, srcFbo);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dstFbo);
                GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height, mask, GL11.GL_NEAREST);
            } finally {
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
            }
        }

        @Override
        public int textureId(int targetHandle) {
            int[] pair = targets.get(targetHandle);
            return pair != null ? pair[1] : 0;
        }

        @Override
        public void disposeTarget(int targetHandle) {
            int[] pair = targets.remove(targetHandle);
            if (pair == null) return;
            if (pair[1] > 0) GlStateManager._deleteTexture(pair[1]);
            if (pair[0] > 0) GL30.glDeleteFramebuffers(pair[0]);
        }
    }
}
