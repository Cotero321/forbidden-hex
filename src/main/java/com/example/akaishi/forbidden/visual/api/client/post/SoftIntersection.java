package com.example.akaishi.forbidden.visual.api.client.post;

import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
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
    private static int texture, framebuffer, width, height, source, internalFormat, idle;
    private static int graphDepthSource, graphDepthWidth, graphDepthHeight;
    private static VisualRenderGraph.PixelFormat cachedGraphDepthFormat;
    private static boolean failed;
    private static volatile boolean release;
    private static ResourceLocation program;
    private static float distance;

    private SoftIntersection() { }

    public static float distance(ResourceLocation id) { return id.equals(program) ? distance : 0f; }

    public static void onReload() { release = true; }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { requestRelease(); }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) { requestRelease(); }

    private static void requestRelease() {
        if (RenderSystem.isOnRenderThread()) destroy();
        else release = true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (release) {
            destroy();
            failed = release = false;
        } else if (texture != 0) {
            var mc = Minecraft.getInstance();
            var main = mc.getMainRenderTarget();
            if (mc.level == null || main.width != width || main.height != height
                    || main.getDepthTextureId() != source || ++idle > 30) destroy();
        }
    }

    private static void destroy() {
        if (framebuffer != 0) GL30.glDeleteFramebuffers(framebuffer);
        if (texture != 0) GlStateManager._deleteTexture(texture);
        texture = framebuffer = source = width = height = internalFormat = idle = 0;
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
        var settings = VisualLibrary.settings();
        if (release || failed || !settings.postEffects() || settings.postStrength() <= 0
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
                if (copy(Minecraft.getInstance().getMainRenderTarget())) {
                    distance = (float) (range * settings.postStrength());
                    program = shader;
                    RenderSystem.setShaderTexture(1, texture);
                    PostComposite.sample("private-depth-copy", 0);
                } else PostComposite.sample("soft-invalid-target", 0);
            } catch (RuntimeException | LinkageError error) {
                failed = true;
                destroy();
                LogUtils.getLogger().warn("Depth fade unavailable until reload. Preserving the original batch", error);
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
        return program == null && !release && settings.postEffects() && settings.postStrength() > 0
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
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int depth = main.getDepthTextureId();
        if (!SceneDepthAttachment.canCopy(main, draw)) return false;
        try {
            if (framebuffer == 0 || texture == 0 || width != main.width || height != main.height
                    || source != depth || internalFormat == 0) {
                GlStateManager._bindTexture(depth);
                if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != main.width
                        || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != main.height) return false;
                int format = SceneDepthAttachment.boundFormat();
                destroy();
                framebuffer = GL30.glGenFramebuffers();
                texture = GlStateManager._genTexture();
                if (framebuffer <= 0 || texture <= 0 || framebuffer == draw || texture == depth) {
                    throw new IllegalStateException("Invalid private depth allocation");
                }
                GlStateManager._bindTexture(texture);
                GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
                GL11.glDrawBuffer(GL11.GL_NONE);
                GL11.glReadBuffer(GL11.GL_NONE);
                SceneDepthAttachment.allocate(format, main.width, main.height, texture, framebuffer);
                if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("Incomplete depth-only framebuffer");
                }
                internalFormat = format;
                source = depth;
                width = main.width;
                height = main.height;
            }
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height,
                    GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            idle = 0;
            return true;
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        }
    }
}
