package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.radial;

/** A world-anchored ward; the live boundary and its harmless release are separate cues. */
final class AncientSanctuaryVisual {
    private static final Vec3 BASE = new Vec3(0, .055, 0);
    private static final int IVORY = 0xffebbc;
    private static final int GOLD = 0xe2b668;
    private static final int AMBER = 0xc08b56;
    private static final int KEYSTONES = 8;
    private static final int SHELL_ROWS = 5;
    private static final float CROWN = Mth.HALF_PI;
    private static final float RISE_TICKS = 10;
    private static final float RELEASE_TICKS = 8;

    private AncientSanctuaryVisual() { }

    static void field(AncientFieldBrush brush, float radius, float age) {
        if (radius <= 0) return;
        float rise = smooth((age + 1) / RISE_TICKS);
        float height = radius * .88f * rise;
        brush.ring(BASE, radius, .075f, .84f, IVORY);
        brush.ring(BASE.add(0, .012, 0), radius * .89f, .032f, .47f, GOLD);
        if (brush.detail > .5f) for (int i = 0; i < KEYSTONES; i++) {
            Vec3 point = BASE.add(radial(i * Math.PI * 2 / KEYSTONES, radius * .94, .015));
            brush.groundMark(point, .14f, 1 + i % 4, .72f);
        }
        shell(brush, radius, height, rise);
        if (brush.detail > .5f) ribs(brush, radius, height, rise);
        // A moving fold traverses the local surface, driven by spell age even on the vanilla path.
        float cycle = (age % 34f) / 34f;
        float crest = .12f + 1.32f * cycle;
        float fade = smooth(cycle * 6) * smooth((1 - cycle) * 5) * rise;
        fold(brush, radius, height, crest, fade);
    }

    static void release(AncientFieldBrush brush, float radius, float elapsed) {
        if (radius <= 0 || elapsed >= RELEASE_TICKS) return;
        float left = 1 - smooth(elapsed / RELEASE_TICKS);
        // Pull the remaining light off the live perimeter as soon as STOP arrives.
        float shrinking = radius * (.22f + .73f * left);
        brush.ring(BASE, shrinking, .055f, .76f * left, GOLD);
        fold(brush, shrinking, radius * .62f * left, .65f + .43f * left, left);
    }

    private static void shell(AncientFieldBrush brush, float radius, float height, float strength) {
        VertexConsumer vertices = brush.buffers.getBuffer(EnergyGeometry.energyType());
        Matrix4f pose = brush.pose.last().pose();
        for (int row = 0; row < SHELL_ROWS; row++) {
            float low = CROWN * row / SHELL_ROWS;
            float high = CROWN * (row + 1) / SHELL_ROWS;
            band(vertices, pose, brush.segments, radius, height, low, high,
                    shellOpacity(low) * strength, shellOpacity(high) * strength, AMBER, true);
        }
    }

    private static float shellOpacity(float latitude) {
        return .17f * (1 - latitude / CROWN) + .015f;
    }

    private static void ribs(AncientFieldBrush brush, float radius, float height, float strength) {
        VertexConsumer vertices = brush.buffers.getBuffer(EnergyGeometry.energyType());
        Matrix4f pose = brush.pose.last().pose();
        for (int rib = 0; rib < KEYSTONES; rib++) {
            float angle = rib * Mth.TWO_PI / KEYSTONES;
            for (int row = 0; row < SHELL_ROWS; row++) {
                float low = CROWN * row / SHELL_ROWS;
                float high = CROWN * (row + 1) / SHELL_ROWS;
                float loRadius = (radius + .012f) * Mth.cos(low), hiRadius = (radius + .012f) * Mth.cos(high);
                float loY = (float) BASE.y + height * Mth.sin(low), hiY = (float) BASE.y + height * Mth.sin(high);
                float loAlpha = .32f * strength * (1 - low / CROWN);
                float hiAlpha = .32f * strength * (1 - high / CROWN);
                vertex(vertices, pose, angle - .009f, loRadius, loY, loAlpha, IVORY);
                vertex(vertices, pose, angle + .009f, loRadius, loY, loAlpha, IVORY);
                vertex(vertices, pose, angle + .009f, hiRadius, hiY, hiAlpha, IVORY);
                vertex(vertices, pose, angle - .009f, hiRadius, hiY, hiAlpha, IVORY);
            }
        }
    }

    private static void fold(AncientFieldBrush brush, float radius, float height, float crest, float strength) {
        if (strength <= .02f) return;
        // The existing additive energy shader deepens the fold; glow() already selects a vanilla fallback.
        VertexConsumer vertices = brush.buffers.getBuffer(EnergyRenderTypes.glow(EnergyGeometry.WHITE));
        Matrix4f pose = brush.pose.last().pose();
        float lower = Math.max(0, crest - .14f);
        float upper = Math.min(CROWN, crest + .035f);
        band(vertices, pose, brush.segments, radius, height, lower, crest, 0, .40f * strength, GOLD, false);
        band(vertices, pose, brush.segments, radius, height, crest, upper, .40f * strength, 0, IVORY, false);
    }

    private static void band(VertexConsumer vertices, Matrix4f pose, int segments, float radius, float height,
                             float low, float high, float alphaLow, float alphaHigh, int rgb, boolean panels) {
        float loRadius = radius * Mth.cos(low), hiRadius = radius * Mth.cos(high);
        float loY = (float) BASE.y + height * Mth.sin(low), hiY = (float) BASE.y + height * Mth.sin(high);
        for (int i = 0; i < segments; i++) {
            float start = (float) (i * Math.PI * 2 / segments);
            float end = (float) ((i + 1) * Math.PI * 2 / segments);
            float shade = panels && (i * KEYSTONES / segments) % 2 != 0 ? .74f : 1;
            vertex(vertices, pose, start, loRadius, loY, alphaLow * shade, rgb);
            vertex(vertices, pose, end, loRadius, loY, alphaLow * shade, rgb);
            vertex(vertices, pose, end, hiRadius, hiY, alphaHigh * shade, rgb);
            vertex(vertices, pose, start, hiRadius, hiY, alphaHigh * shade, rgb);
        }
    }

    private static void vertex(VertexConsumer vertices, Matrix4f pose, float angle, float radius, float y,
                               float alpha, int rgb) {
        EnergyGeometry.vertex(vertices, pose, Mth.cos(angle) * radius, y, Mth.sin(angle) * radius, .5f, .5f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
