package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.ritual.RitualChalkBlockEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.IQuadTransformer;
import net.minecraftforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;

/** A sliver of silver travels over the ink of the actual baked word-table glyph. */
public final class ChalkSheen {
    private static final int PERIOD = 137;
    private static final int SWEEP_TICKS = 21;
    private static final Map<BlockPos, Sweep> pending = new HashMap<>();
    private static final BufferBuilder composite = new BufferBuilder(1024);
    private static ClientLevel collecting;

    // The block entity renderer and its font geometry cache are rebuilt on resource reload.
    private final Map<String, Glyph> glyphs = new HashMap<>();

    public void render(RitualChalkBlockEntity mark, float partial, Font font, FormattedCharSequence word,
                       Matrix4f pose, MultiBufferSource buffers) {
        if (!(mark.getLevel() instanceof ClientLevel level)) return;
        BlockPos pos = mark.getBlockPos();
        float age = Math.floorMod(level.getGameTime() + Mth.getSeed(pos), PERIOD) + partial;
        if (age >= SWEEP_TICKS) return;
        float head = -.17f + 1.52f * age / SWEEP_TICKS;
        if (head + .13f <= 0 || head - .32f >= 1) return;
        if (ClientVisualBudget.detailScale(level, Vec3.atCenterOf(pos)) <= 0) return;
        Glyph glyph = glyphs.computeIfAbsent(mark.wordId(), id -> bake(font, word));
        if (glyph == null) return;
        if (PostComposite.deferred()) {
            if (collecting == level) pending.put(pos, new Sweep(glyph, new Matrix4f(pose), head));
        } else {
            glyph.draw(buffers.getBuffer(glyph.type), pose, head);
        }
    }

    // Ask the active font provider for both its ink bounds and its actual stitched texture coordinates.
    private static Glyph bake(Font font, FormattedCharSequence word) {
        Glyph[] result = new Glyph[1];
        font.drawInBatch(word, -font.width(word) * .5f, -3.5f, -1, false, new Matrix4f(),
                type -> new QuadBakingVertexConsumer(quad -> {
                    int[] data = quad.getVertices();
                    int corner = 2 * IQuadTransformer.STRIDE;
                    int xy = IQuadTransformer.POSITION, uv = IQuadTransformer.UV0;
                    result[0] = new Glyph(type, number(data, xy), number(data, corner + xy),
                            number(data, xy + 1), number(data, corner + xy + 1),
                            number(data, uv), number(data, corner + uv), number(data, uv + 1), number(data, corner + uv + 1));
                }), Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        return result[0];
    }

    private static float number(int[] data, int offset) {
        return Float.intBitsToFloat(data[offset]);
    }

    private record Glyph(RenderType type, float left, float right, float top, float bottom,
                         float u0, float u1, float v0, float v1) {
        void draw(VertexConsumer out, Matrix4f pose, float head) {
            strip(out, pose, head - .32f, head - .09f, 0xb7ccdf, 220);
            strip(out, pose, head - .09f, head + .13f, 0xffffff, 255);
        }

        private void strip(VertexConsumer out, Matrix4f pose, float start, float end, int color, int alpha) {
            float a = Math.max(0, start), b = Math.min(1, end);
            if (b <= a) return;
            float x0 = Mth.lerp(a, left, right), x1 = Mth.lerp(b, left, right);
            float ua = Mth.lerp(a, u0, u1), ub = Mth.lerp(b, u0, u1);
            vertex(out, pose, x0, top, ua, v0, color, alpha);
            vertex(out, pose, x0, bottom, ua, v1, color, alpha);
            vertex(out, pose, x1, bottom, ub, v1, color, alpha);
            vertex(out, pose, x1, top, ub, v0, color, alpha);
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, float x, float y, float u, float v, int color, int alpha) {
        out.vertex(pose, x, y, .045f).color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha)
                .uv(u, v).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private record Sweep(Glyph glyph, Matrix4f pose, float head) { }

    static void clear() {
        collecting = null;
        pending.clear();
    }

    static void beginFrame() {
        clear();
        if (PostComposite.deferred()) collecting = Minecraft.getInstance().level;
    }

    static boolean hasPending() { return !pending.isEmpty(); }

    static void flush(ClientLevel level) {
        if (level != collecting || pending.isEmpty()) return;
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        try {
            for (Sweep sweep : pending.values()) {
                RenderType type = sweep.glyph.type;
                type.setupRenderState();
                try {
                    RenderSystem.depthMask(false);
                    composite.begin(type.mode(), type.format());
                    sweep.glyph.draw(composite, sweep.pose, sweep.head);
                    BufferUploader.drawWithShader(composite.end());
                } finally {
                    type.clearRenderState();
                }
            }
        } finally {
            RenderSystem.depthMask(depthWrite);
            clear();
        }
    }
}
