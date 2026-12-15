package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/** Water-like crests in the mirror's local XY plane; no scene sampling or screen compositing. */
final class AncientMirrorWaves {
    private static final float EDGE = 1.475f;
    private static final float SURFACE = .01f;
    private static final int RIPPLE_TICKS = 15;
    private record Contact(int instance, long tick, float x, float y, boolean returned) { }
    private final Contact[] contacts = new Contact[3];
    private int next;

    void add(AncientSpellFx hit, float x, float y) {
        for (Contact previous : contacts) if (previous != null && previous.instance() == hit.instance()) return;
        contacts[next] = new Contact(hit.instance(), hit.worldTick(), Mth.clamp(x, -EDGE, EDGE),
                Mth.clamp(y, -EDGE, EDGE), hit.p1() == 1);
        next = (next + 1) % contacts.length;
    }

    static void ambient(VertexConsumer consumer, Matrix4f pose, float age, float fade, float detail) {
        int segments = detail > .72f ? 26 : 20;
        for (int layer = 0; layer < 2; layer++) {
            float phase = age * (layer == 0 ? .095f : -.077f) + layer * 2.5f;
            float base = (layer == 0 ? -.48f : .42f) + .21f * Mth.sin(phase * .68f);
            float x1 = -EDGE;
            float y1 = swell(x1, base, phase);
            float a1 = 0;
            for (int i = 1; i <= segments; i++) {
                float x2 = Mth.lerp((float) i / segments, -EDGE, EDGE);
                float y2 = swell(x2, base, phase);
                float a2 = ambientAlpha(x2, phase, fade);
                // Draw a soft blue shoulder and a finer, brighter crest, always leaving the middle readable.
                strip(consumer, pose, x1, y1, a1 * .74f, x2, y2, a2 * .74f, -.055f, .038f, .40f, .70f, .91f);
                strip(consumer, pose, x1, y1, a1, x2, y2, a2, -.014f, .008f, .74f, .93f, 1);
                x1 = x2;
                y1 = y2;
                a1 = a2;
            }
        }
    }

    private static float swell(float x, float center, float phase) {
        return center + .115f * Mth.sin(x * 2.65f - phase * 1.25f) + .044f * Mth.sin(x * 5.2f + phase * .62f);
    }

    private static float ambientAlpha(float x, float phase, float fade) {
        float edgeFade = FxEnvelope.smooth((EDGE - Math.abs(x)) / .40f);
        float middle = .34f + .66f * FxEnvelope.smooth(Math.abs(x) / .88f);
        return .35f * fade * edgeFade * middle * (.76f + .24f * Mth.sin(phase + x * 1.6f));
    }

    void render(VertexConsumer consumer, Matrix4f pose, long tick, float partial, float fade, float detail) {
        int segments = detail > .72f ? 44 : 36;
        for (Contact contact : contacts) {
            if (contact == null) continue;
            // A client can be one tick behind the server when the confirmed contact arrives.
            float age = Math.max(0, tick - contact.tick() + partial);
            if (age >= RIPPLE_TICKS) continue;
            float alpha = (.86f - .65f * FxEnvelope.smooth(age / 11)) * (1 - FxEnvelope.smooth((age - 8) / 7)) * fade;
            float radius = .075f + 1.92f * (float) Math.pow(age / RIPPLE_TICKS, .78);
            ripple(consumer, pose, contact, radius, .051f + .042f * age / RIPPLE_TICKS, alpha, age * .21f, segments);
            if (age > 2 && detail > .72f)
                ripple(consumer, pose, contact, radius * .64f, .050f,
                        .42f * alpha * FxEnvelope.smooth((age - 2) / 3), age * .18f + 1.2f, segments);
        }
    }

    private static void ripple(VertexConsumer consumer, Matrix4f pose, Contact hit, float radius, float width,
                               float alpha, float phase, int segments) {
        float dx1 = 1, dy1 = 0;
        float bound1 = limit(hit, dx1, dy1);
        float swell1 = radiusScale(0, phase);
        float inner = Math.max(0, radius - width);
        for (int i = 1; i <= segments; i++) {
            float angle = i == segments ? 0 : (Mth.TWO_PI * i) / segments;
            float dx2 = Mth.cos(angle), dy2 = Mth.sin(angle);
            float bound2 = limit(hit, dx2, dy2);
            float swell2 = radiusScale(angle, phase);
            if (Math.max(bound1, bound2) > inner * Math.min(swell1, swell2)) {
                // A transparent shoulder joins the bright crest, tapering before the mirror frame.
                ringQuad(consumer, pose, hit, dx1, dy1, dx2, dy2, bound1, bound2,
                        swell1, swell2, inner, radius, 0, alpha);
                ringQuad(consumer, pose, hit, dx1, dy1, dx2, dy2, bound1, bound2,
                        swell1, swell2, radius, radius + .026f, alpha, 0);
            }
            dx1 = dx2;
            dy1 = dy2;
            bound1 = bound2;
            swell1 = swell2;
        }
    }

    private static float radiusScale(float angle, float phase) {
        return 1 + .022f * Mth.sin(3 * angle - phase) + .012f * Mth.sin(5 * angle + phase * .7f);
    }

    private static float limit(Contact hit, float dx, float dy) {
        float x = Math.abs(dx) < 1e-5f ? Float.POSITIVE_INFINITY : ((dx > 0 ? EDGE : -EDGE) - hit.x()) / dx;
        float y = Math.abs(dy) < 1e-5f ? Float.POSITIVE_INFINITY : ((dy > 0 ? EDGE : -EDGE) - hit.y()) / dy;
        return Math.max(0, Math.min(x, y));
    }

    private static void ringQuad(VertexConsumer consumer, Matrix4f pose, Contact hit,
                                 float dx1, float dy1, float dx2, float dy2, float bound1, float bound2,
                                 float swell1, float swell2, float near, float far, float nearAlpha, float farAlpha) {
        ringVertex(consumer, pose, hit, dx1, dy1, bound1, near * swell1, nearAlpha);
        ringVertex(consumer, pose, hit, dx1, dy1, bound1, far * swell1, farAlpha);
        ringVertex(consumer, pose, hit, dx2, dy2, bound2, far * swell2, farAlpha);
        ringVertex(consumer, pose, hit, dx2, dy2, bound2, near * swell2, nearAlpha);
    }

    private static void ringVertex(VertexConsumer consumer, Matrix4f pose, Contact hit, float dx, float dy,
                                   float boundary, float radius, float alpha) {
        float r = Math.min(radius, boundary);
        float edge = FxEnvelope.smooth((boundary - radius) / .085f);
        vertex(consumer, pose, hit.x() + dx * r, hit.y() + dy * r,
                hit.returned() ? .72f : .61f, .90f, 1, alpha * edge);
    }

    private static void strip(VertexConsumer consumer, Matrix4f pose,
                              float x1, float y1, float a1, float x2, float y2, float a2,
                              float bottom, float top, float red, float green, float blue) {
        vertex(consumer, pose, x1, y1 + bottom, red, green, blue, a1 * .30f);
        vertex(consumer, pose, x1, y1 + top, red, green, blue, a1);
        vertex(consumer, pose, x2, y2 + top, red, green, blue, a2);
        vertex(consumer, pose, x2, y2 + bottom, red, green, blue, a2 * .30f);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose, float x, float y,
                               float red, float green, float blue, float alpha) {
        EnergyGeometry.vertex(consumer, pose, x, y, SURFACE, .5f, .5f, red, green, blue, alpha);
    }
}
