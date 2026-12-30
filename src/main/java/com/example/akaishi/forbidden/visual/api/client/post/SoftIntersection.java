package com.example.akaishi.forbidden.visual.api.client.post;

import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool;
import com.example.akaishi.forbidden.visual.internal.client.PostCompositeDispatcher;
import org.lwjgl.opengl.GL14;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/** A depth-only snapshot scoped to one ready world batch. The usual LEQUAL test is always retained. */
@Mod.EventBusSubscriber(modid = VisualLibrary.NAMESPACE, value = Dist.CLIENT)
public final class SoftIntersection {
    private static int texture, width, height, source;
    private static int graphDepthSource, graphDepthWidth, graphDepthHeight;
    private static int failedFbo, failedDepth, failedWidth, failedHeight;
    private static VisualRenderGraph.PixelFormat cachedGraphDepthFormat;
    private static boolean failed;
    private static volatile boolean release;
    private static ResourceLocation program;
    private static float distance;

    private SoftIntersection() { }

    public static float distance(ResourceLocation id) { return id.equals(program) ? distance : 0f; }

    public static void onReload() {
        release = true;
        FrameSnapshotPool.requestSharedReload();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { requestRelease(); }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) { requestRelease(); }

    private static void requestRelease() {
        if (RenderSystem.isOnRenderThread()) {
            destroy();
            clearFailure();
        } else {
            release = true;
        }
    }

    /** Pure self-healing check: recovers automatically once the host framebuffer, depth texture, or viewport changes. */
    public static boolean shouldRecoverFromFailure(boolean failed,
                                                   int failedFbo, int failedDepth, int failedWidth, int failedHeight,
                                                   int currentFbo, int currentDepth, int currentWidth, int currentHeight) {
        if (!failed) return false;
        if (currentWidth < 1 || currentHeight < 1 || currentDepth <= 0 || currentFbo <= 0) return false;
        return failedFbo != currentFbo || failedDepth != currentDepth
                || failedWidth != currentWidth || failedHeight != currentHeight;
    }

    @SubscribeEvent
    public static void tick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (release) {
            destroy();
            clearFailure();
            release = false;
            return;
        }
        var mc = Minecraft.getInstance();
        var main = mc.getMainRenderTarget();
        if (mc.level == null) {
            if (failed || texture != 0 || FrameSnapshotPool.shared().liveTargets() > 0) {
                destroy();
                clearFailure();
            }
            return;
        }
        if (failed && main != null && shouldRecoverFromFailure(
                failed, failedFbo, failedDepth, failedWidth, failedHeight,
                main.frameBufferId, main.getDepthTextureId(), main.width, main.height)) {
            clearFailure();
            FrameSnapshotPool.requestSharedReload();
        }
        if (texture != 0 && (main.width != width || main.height != height || main.getDepthTextureId() != source)) {
            destroy();
            return;
        }
        if (FrameSnapshotPool.tickSharedIdle() && texture != 0 && !FrameSnapshotPool.shared().hasDepthTarget()) {
            clearDepthCache();
        }
    }

    private static void clearFailure() {
        failed = false;
        failedFbo = failedDepth = failedWidth = failedHeight = 0;
    }

    private static void clearDepthCache() {
        texture = source = width = height = 0;
    }

    private static void destroy() {
        FrameSnapshotPool.releaseShared();
        clearDepthCache();
        graphDepthSource = graphDepthWidth = graphDepthHeight = 0;
        cachedGraphDepthFormat = null;
    }

    public static void flush(ResourceLocation id, ResourceLocation shader, Matrix4f projection,
                             float range, Runnable batch) {
        flushBatch(java.util.List.of(id), shader, projection, range, batch);
    }

    /** One private snapshot for adjacent depth-tested, color-only batches of one shader.
     * The callback owns its buffers, flushes them here, and still runs once on every fallback.
     */
    public static void flushBatch(Iterable<ResourceLocation> materials, ResourceLocation shader, Matrix4f projection,
                                  float range, Runnable batch) {
        if (program != null) {
            // Keep the outer scope's depth binding intact and avoid a second copy.
            batch.run();
            return;
        }
        var main = Minecraft.getInstance().getMainRenderTarget();
        if (failed && main != null && shouldRecoverFromFailure(
                failed, failedFbo, failedDepth, failedWidth, failedHeight,
                main.frameBufferId, main.getDepthTextureId(), main.width, main.height)) {
            clearFailure();
            FrameSnapshotPool.requestSharedReload();
        }
        var settings = VisualLibrary.settings();
        if (release || failed || main == null || !settings.postEffects() || settings.postStrength() <= 0
                || !Float.isFinite(range) || range <= 0 || !supports(materials, shader)
                || !ClientVisualShaders.available(shader)
                || !ClientVisualShaders.supportsSoftIntersection(shader)
                || !projection.isFinite() || Math.abs(projection.determinant()) < 1e-7f
                || !projection.equals(RenderSystem.getProjectionMatrix(), 1e-5f)) {
            PostComposite.sample("soft-unavailable", 0);
            batch.run();
            return;
        }
        int active = GlStateManager._getActiveTexture();
        int previous = RenderSystem.getShaderTexture(1);
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        int binding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            try {
                if (copy(main)) {
                    distance = (float) (range * settings.postStrength());
                    program = shader;
                    RenderSystem.setShaderTexture(1, texture);
                    PostComposite.sample("private-depth-copy", 0);
                } else PostComposite.sample("soft-invalid-target", 0);
            } catch (RuntimeException | LinkageError error) {
                failed = true;
                failedFbo = main.frameBufferId;
                failedDepth = main.getDepthTextureId();
                failedWidth = main.width;
                failedHeight = main.height;
                destroy();
                LogUtils.getLogger().warn("Depth fade unavailable until target change or reload. Preserving the original batch", error);
            }
            GlStateManager._bindTexture(binding);
            GlStateManager._activeTexture(active);
            batch.run();
        } finally {
            program = null;
            distance = 0;
            RenderSystem.setShaderTexture(1, previous);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(binding);
            GlStateManager._activeTexture(active);
        }
    }

    /**
     * Acquires a shared per-view scene depth snapshot texture ID when the bound main target is eligible,
     * or returns {@code 0} if depth snapshots are disabled or unavailable for this view.
     */
    public static int acquireSharedDepthTexture() {
        RenderSystem.assertOnRenderThread();
        var settings = VisualLibrary.settings();
        if (release || !settings.postEffects() || settings.postStrength() <= 0.0 || settings.forceVanillaRendering()) {
            return 0;
        }
        var main = Minecraft.getInstance().getMainRenderTarget();
        if (main == null) return 0;
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (!SceneDepthAttachment.canCopy(main, draw)) return 0;
        FrameSnapshotPool pool = FrameSnapshotPool.shared();
        pool.beginView(PostCompositeDispatcher.currentViewId(), draw,
                main.getDepthTextureId(), main.getColorTextureId(), main.width, main.height);
        return pool.acquireDepthSnapshot(main.getDepthTextureId());
    }

    /** Query actual storage before selecting a compatible graph target for a depth blit. */
    public static VisualRenderGraph.PixelFormat graphDepthFormat() {
        RenderSystem.assertOnRenderThread();
        var main = Minecraft.getInstance().getMainRenderTarget();
        if (!SceneDepthAttachment.canCopy(main, GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING))) return null;
        int depth = main.getDepthTextureId();
        if (cachedGraphDepthFormat != null && graphDepthSource == depth
                && graphDepthWidth == main.width && graphDepthHeight == main.height) {
            return cachedGraphDepthFormat;
        }
        int active = GlStateManager._getActiveTexture();
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._bindTexture(depth);
            if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != main.width
                    || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != main.height) return null;
            VisualRenderGraph.PixelFormat resolved = switch (SceneDepthAttachment.boundFormat()) {
                case GL14.GL_DEPTH_COMPONENT16 -> VisualRenderGraph.PixelFormat.DEPTH16;
                case GL14.GL_DEPTH_COMPONENT24 -> VisualRenderGraph.PixelFormat.DEPTH24;
                case GL14.GL_DEPTH_COMPONENT32 -> VisualRenderGraph.PixelFormat.DEPTH32;
                case GL30.GL_DEPTH_COMPONENT32F -> VisualRenderGraph.PixelFormat.DEPTH32F;
                case GL30.GL_DEPTH24_STENCIL8 -> VisualRenderGraph.PixelFormat.DEPTH24_STENCIL8;
                case GL30.GL_DEPTH32F_STENCIL8 -> VisualRenderGraph.PixelFormat.DEPTH32F_STENCIL8;
                default -> null;
            };
            if (resolved != null) {
                graphDepthSource = depth;
                graphDepthWidth = main.width;
                graphDepthHeight = main.height;
                cachedGraphDepthFormat = resolved;
            }
            return resolved;
        } finally {
            GlStateManager._bindTexture(previous);
            GlStateManager._activeTexture(active);
        }
    }

    public static boolean graphSupported(ResourceLocation material, ResourceLocation shader, Matrix4f projection) {
        var settings = VisualLibrary.settings();
        var main = Minecraft.getInstance().getMainRenderTarget();
        boolean canAttempt = !failed || (main != null && shouldRecoverFromFailure(
                failed, failedFbo, failedDepth, failedWidth, failedHeight,
                main.frameBufferId, main.getDepthTextureId(), main.width, main.height));
        return program == null && !release && canAttempt && settings.postEffects() && settings.postStrength() > 0
                && !settings.forceVanillaRendering() && supports(java.util.List.of(material), shader)
                && ClientVisualShaders.available(shader) && ClientVisualShaders.supportsSoftIntersection(shader)
                && projection.isFinite() && Math.abs(projection.determinant()) >= 1e-7f
                && projection.equals(RenderSystem.getProjectionMatrix(), 1e-5f);
    }

    /** Bind the graph's private depth snapshot for this draw only. Never take ownership or copy again. */
    public static void withGraphDepth(VisualRenderGraph.PassContext<?> pass, String input,
                                      ResourceLocation shader, float range, Runnable draw) {
        var depth = pass.resource(input);
        if (program != null || !pass.reads(input) || depth.external() || !depth.format().depth()
                || !(range > 0) || !Float.isFinite(range)) throw new IllegalArgumentException("Invalid graph depth scope");
        int previous = RenderSystem.getShaderTexture(1);
        try {
            distance = (float) (range * VisualLibrary.settings().postStrength());
            program = shader;
            RenderSystem.setShaderTexture(1, depth.textureId());
            draw.run();
        } finally {
            program = null;
            distance = 0;
            RenderSystem.setShaderTexture(1, previous);
        }
    }

    private static boolean supports(Iterable<ResourceLocation> materials, ResourceLocation shader) {
        boolean found = false;
        for (var id : materials) {
            var material = VisualMaterials.get(id);
            if (material.pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA || !shader.equals(material.shader())) {
                return false;
            }
            found = true;
        }
        return found;
    }

    private static boolean copy(RenderTarget main) {
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int depth = main.getDepthTextureId();
        if (!SceneDepthAttachment.canCopy(main, draw)) return false;
        if (width != main.width || height != main.height || source != depth) {
            GlStateManager._bindTexture(depth);
            if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != main.width
                    || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != main.height) {
                return false;
            }
        }
        FrameSnapshotPool pool = FrameSnapshotPool.shared();
        pool.beginView(PostCompositeDispatcher.currentViewId(), draw, depth, main.getColorTextureId(),
                main.width, main.height);
        int snapped = pool.acquireDepthSnapshot(depth);
        if (snapped <= 0) return false;
        texture = snapped;
        source = depth;
        width = main.width;
        height = main.height;
        return true;
    }
}
