package com.example.akaishi.forbidden.visual.api.client.text;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.VisualSettings;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * Draws {@link VectorFont} glyphs with exact per-pixel coverage, and anti-aliased flat rectangles, straight onto the
 * frame that is already on screen.
 *
 * <p>{@link #draw} is meant for the GUI stage (for example {@code RenderGuiEvent.Pre}), after the world and any shader
 * pack's final composite: nothing drawn here enters a shader pack's gbuffers, so it is not relit, blurred or
 * re-graded. Callers pass the projection and model-view matrices they recorded where the content belongs (for instance
 * while rendering a held item) and the pose of each glyph or rectangle. Within one call, items are drawn in the order
 * they are queued, so a rectangle queued first sits under the glyphs. No framebuffer is bound or replaced; the output
 * goes to whatever target is current. Projection, model-view, shader, texture unit 0, blend enable and function, depth
 * test and culling are saved on entry and restored on every exit path; the blend equation is never changed. The blend
 * block of {@code vector_text.json} equals the one every vanilla core shader declares, so applying the program leaves
 * vanilla's last-applied blend cache as it was.
 *
 * <p>Callers check {@link #availableAfterWorld()} each frame and keep their vanilla path otherwise: the program
 * failed to load, local shaders are disabled, vanilla rendering is forced, or the shader-pack state is unknown.
 */
@Mod.EventBusSubscriber(modid = VisualLibrary.NAMESPACE, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class VectorText {
    public static final ResourceLocation SHADER_ID = VisualLibrary.id("vector_text");
    private static final String BAND_RANGE = "forbidden_hex_BandRange";
    private static final String BANDS = "forbidden_hex_Bands";
    private static final String FIXED = "forbidden_hex_Fixed";
    private static final String SORTED = "forbidden_hex_Sorted";
    private static final String BLUR_STEP = "forbidden_hex_BlurStep";
    /** Quad margin around glyph bounds, in em, so the anti-aliasing ramp is never clipped. */
    private static final float MARGIN_EM = 0.04f;
    /** Blur radius resolution: levels per em, stored as 7 bits per vertex (so at most 127 / 128 em). */
    private static final int BLUR_LEVELS_PER_EM = 128;
    private static final int MAX_BLUR_LEVEL = 0x7F;
    /** UV2.y bit marking a rectangle. */
    private static final int RECT_FLAG = 1 << 14;
    /** Rectangle quad margin in pose units, so the anti-aliased edge is never clipped. */
    private static final float RECT_MARGIN = 0.5f;

    private static final BufferBuilder BUFFER = new BufferBuilder(1 << 16);
    private static ShaderInstance shader;
    private static boolean drawing;

    /** Receives glyphs and rectangles for one {@link #draw} call, drawn in the order they are queued. */
    public interface Sink {
        /**
         * Queues one code point centered in a cell of width {@code cell} whose left edge is {@code x} and whose line
         * top is {@code y}, at {@code size} units per em, in the space of {@code pose} (y grows downward, like GUI
         * and page layouts), box-blurred by {@code blur} em (0 = sharp; clamped to 127 / 128 em). Colors follow
         * vanilla text: an {@code argb} with no alpha bits is opaque. Returns false when the font lacks the code
         * point, so the caller can draw it another way.
         */
        boolean cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb, float blur);

        /** Sharp glyph; see {@link #cell(Matrix4f, int, float, float, float, float, int, float)}. */
        default boolean cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb) {
            return cell(pose, codepoint, x, y, cell, size, argb, 0f);
        }

        /**
         * Queues a flat rectangle from ({@code x0}, {@code y0}) to ({@code x1}, {@code y1}) in the space of
         * {@code pose}, with anti-aliased edges. Empty rectangles are skipped. Colors follow vanilla text.
         */
        void rect(Matrix4f pose, float x0, float y0, float x1, float y1, int argb);
    }

    private VectorText() { }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) {
        shader = null;
        try {
            ShaderInstance instance = new ShaderInstance(event.getResourceProvider(), SHADER_ID,
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
            if (instance.getUniform(BAND_RANGE) == null || instance.getUniform(BANDS) == null
                    || instance.getUniform(FIXED) == null || instance.getUniform(SORTED) == null
                    || instance.getUniform(BLUR_STEP) == null) {
                instance.close();
                throw new IllegalArgumentException("Missing vector text uniform");
            }
            event.registerShader(instance, loaded -> {
                shader = loaded;
                LogUtils.getLogger().info("Loaded vector text shader");
            });
        } catch (IOException | RuntimeException exception) {
            shader = null;
            LogUtils.getLogger().warn("Vector text shader unavailable; callers use vanilla text", exception);
        }
    }

    /**
     * True when {@link #draw} may run this frame. Allowed while a shader pack is active, because the output is drawn
     * after its final composite and never enters its pipeline; blocked when the pack state is unknown, when vanilla
     * rendering is forced or local shaders are disabled. Read every frame.
     */
    public static boolean availableAfterWorld() {
        VisualSettings settings = VisualLibrary.settings();
        return shader != null && settings.energyShaders() && !settings.forceVanillaRendering()
                && ClientShaderCompatibility.state() != ShaderCompatibility.State.UNKNOWN;
    }

    /**
     * Collects glyphs and rectangles from {@code content} and draws them immediately with {@code projection} and
     * {@code modelView}. Render thread only. Returns false, drawing nothing, when vector text is unavailable or the
     * font's data texture could not be uploaded; the caller then draws its vanilla fallback.
     */
    public static boolean draw(VectorFont font, Matrix4f projection, Matrix4f modelView, Consumer<Sink> content) {
        RenderSystem.assertOnRenderThread();
        ShaderInstance program = shader;
        if (drawing || program == null || !availableAfterWorld()) {
            return false;
        }
        int texture = font.textureId();
        if (texture < 0) {
            return false;
        }
        drawing = true;
        try {
            BUFFER.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
            int[] count = {0};
            Sink sink = new Sink() {
                @Override
                public boolean cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb,
                                    float blur) {
                    VectorFont.Glyph glyph = font.glyph(codepoint);
                    if (glyph == null) {
                        return false;
                    }
                    if (glyph.visible()) {
                        quad(font, glyph, pose, x, y, cell, size, argb, blur);
                        count[0]++;
                    }
                    return true;
                }

                @Override
                public void rect(Matrix4f pose, float x0, float y0, float x1, float y1, int argb) {
                    if (x1 > x0 && y1 > y0) {
                        rectQuad(pose, x0, y0, x1, y1, argb);
                        count[0]++;
                    }
                }
            };
            try {
                content.accept(sink);
            } catch (RuntimeException exception) {
                BUFFER.end().release();
                throw exception;
            }
            BufferBuilder.RenderedBuffer rendered = BUFFER.end();
            if (count[0] == 0) {
                rendered.release();
                return true;
            }
            submit(program, font, texture, projection, modelView, rendered);
            return true;
        } finally {
            drawing = false;
        }
    }

    private static int opaque(int argb) {
        return (argb & 0xFC000000) == 0 ? argb | 0xFF000000 : argb;
    }

    private static void quad(VectorFont font, VectorFont.Glyph g, Matrix4f pose, float x, float y, float cell,
                             float size, int argb, float blur) {
        int color = opaque(argb);
        int level = Math.max(0, Math.min(MAX_BLUR_LEVEL, Math.round(blur * BLUR_LEVELS_PER_EM)));
        float unit = size / font.em();
        float margin = MARGIN_EM * font.em() + level * font.em() / BLUR_LEVELS_PER_EM;
        float pen = x + (cell - g.advance() * unit) / 2;
        float fx0 = g.minX() - margin, fx1 = g.maxX() + margin;
        float fy0 = g.minY() - margin, fy1 = g.maxY() + margin;
        float x0 = pen + fx0 * unit, x1 = pen + fx1 * unit;
        float yTop = y + (font.ascent() - fy1) * unit, yBottom = y + (font.ascent() - fy0) * unit;
        int lo = g.base() & 0x7FFF;
        int hi = (g.base() >>> 15) & 0x7F | level << 7;
        BUFFER.vertex(pose, x0, yTop, 0).color(color).uv(fx0, fy1).uv2(lo, hi).endVertex();
        BUFFER.vertex(pose, x0, yBottom, 0).color(color).uv(fx0, fy0).uv2(lo, hi).endVertex();
        BUFFER.vertex(pose, x1, yBottom, 0).color(color).uv(fx1, fy0).uv2(lo, hi).endVertex();
        BUFFER.vertex(pose, x1, yTop, 0).color(color).uv(fx1, fy1).uv2(lo, hi).endVertex();
    }

    private static void rectQuad(Matrix4f pose, float x0, float y0, float x1, float y1, int argb) {
        int color = opaque(argb);
        float du = RECT_MARGIN / (x1 - x0);
        float dv = RECT_MARGIN / (y1 - y0);
        float l = x0 - RECT_MARGIN, r = x1 + RECT_MARGIN, t = y0 - RECT_MARGIN, b = y1 + RECT_MARGIN;
        BUFFER.vertex(pose, l, t, 0).color(color).uv(-du, -dv).uv2(0, RECT_FLAG).endVertex();
        BUFFER.vertex(pose, l, b, 0).color(color).uv(-du, 1 + dv).uv2(0, RECT_FLAG).endVertex();
        BUFFER.vertex(pose, r, b, 0).color(color).uv(1 + du, 1 + dv).uv2(0, RECT_FLAG).endVertex();
        BUFFER.vertex(pose, r, t, 0).color(color).uv(1 + du, -dv).uv2(0, RECT_FLAG).endVertex();
    }

    private static void submit(ShaderInstance program, VectorFont font, int texture, Matrix4f projection,
                               Matrix4f modelView, BufferBuilder.RenderedBuffer rendered) {
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        Matrix4f savedProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        ShaderInstance savedShader = RenderSystem.getShader();
        int savedTexture = RenderSystem.getShaderTexture(0);
        PoseStack modelViewStack = RenderSystem.getModelViewStack();
        modelViewStack.pushPose();
        try {
            modelViewStack.setIdentity();
            modelViewStack.mulPoseMatrix(modelView);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, VertexSorting.ORTHOGRAPHIC_Z);
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(() -> program);
            RenderSystem.setShaderTexture(0, texture);
            program.safeGetUniform(BAND_RANGE).set(font.bandY0(), font.bandY1());
            program.safeGetUniform(BANDS).set((float) font.bands());
            program.safeGetUniform(FIXED).set(font.fixedOffset(), font.fixedScale());
            program.safeGetUniform(SORTED).set(font.sortedBands() ? 1f : 0f);
            program.safeGetUniform(BLUR_STEP).set(font.em() / BLUR_LEVELS_PER_EM);
            BufferUploader.drawWithShader(rendered);
        } finally {
            modelViewStack.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(savedProjection, savedSorting);
            if (blend) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (depth) {
                RenderSystem.enableDepthTest();
            } else {
                RenderSystem.disableDepthTest();
            }
            if (cull) {
                RenderSystem.enableCull();
            } else {
                RenderSystem.disableCull();
            }
            RenderSystem.setShader(() -> savedShader);
            RenderSystem.setShaderTexture(0, savedTexture);
        }
    }
}
