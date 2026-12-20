package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.post.GravitySceneLensRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.UP;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.radial;

final class AncientGravityVisual {
    private static final Vec3 GROUND = new Vec3(0, .075, 0);
    private static final int CORE = 0x1c102a;
    private static final int FLOW = 0x9d73cb;
    private static final int RIM = 0xc8a5eb;
    private static final int FLASH = 0xe4d6fa;
    private static final int DURATION = 120;
    private static final float GROW_TICKS = 18;
    private static final float HOLD_END_TICK = 88;
    private static final float SHRINK_TICKS = DURATION - HOLD_END_TICK;

    private AncientGravityVisual() { }

    static GravitySceneLensRenderer.Field lens(Vec3 origin, float age) {
        if (age <= 0 || age >= DURATION) return null;
        float envelope = envelope(age);
        float radius = .32f + 3.18f * envelope;
        return new GravitySceneLensRenderer.Field(origin.add(0, .415, 0), radius, envelope, age);
    }

    static void field(AncientFieldBrush brush, float radius, float age, int seed) {
        if (radius <= 0 || age >= DURATION) return;
        float envelope = envelope(age);
        if (envelope <= .001f) return;
        float phase = (seed & 255) * 1.40625f;
        float displayRadius = radius * envelope;
        for (int i = 0; i < 4; i++) {
            brush.arc(GROUND, UP, displayRadius, .11f, phase + i * 90, 35 + 39 * envelope,
                    .84f * envelope, FLOW);
        }
        int streams = brush.detail <= .5f ? 4 : brush.detail <= .72f ? 6 : 8;
        int segments = brush.detail <= .5f ? 9 : 15;
        float reach = displayRadius;
        for (int i = 0; i < streams; i++) {
            double position = age / 25.0 + i / (double) streams;
            float travel = (float) (position - Math.floor(position));
            float strength = smooth(travel * 6) * smooth((1 - travel) * 5) * envelope;
            double turn = phase * Mth.DEG_TO_RAD + i * (2 * Math.PI / streams) - age * .047;
            drawStream(brush, reach, travel, turn, segments, strength * 1.18f);
        }
        float core = envelope;
        Vec3 center = GROUND.add(0, .34, 0);
        AncientTempest.accretion(AncientCinder.local(brush), center, reach, envelope, age, seed);
        brush.orb(center, .57f * core, .27f * core, age * .028f, .94f * core, CORE);
        brush.arc(GROUND.add(0, .23, 0), UP, .71f * core, .045f,
                phase - age * 3, 164, .88f * core, RIM);
    }

    static void pulse(AncientFieldBrush brush, float radius, float age, int seed) {
        if (radius <= 0) return;
        float remaining = 1 - Mth.clamp(age / 5, 0, 1);
        float release = 1 - remaining * remaining;
        float strength = 1 - smooth(age / 10);
        float front = radius * (.14f + .86f * release);
        float phase = (seed & 255) * 1.40625f;
        for (int i = 0; i < 4; i++) {
            float angle = phase + i * 90;
            brush.arc(GROUND, UP, front, .24f * strength, angle, 71, strength * .87f, RIM);
            brush.arc(GROUND.add(0, .038, 0), UP, front * .88f, .24f * strength,
                    angle + 12, 52, strength * .37f, FLOW);
        }
        if (age < 4) {
            float peak = 1 - age / 4;
            brush.orb(GROUND.add(0, .24, 0), .21f + .53f * peak, .11f + .25f * peak,
                    phase, .78f * peak, FLASH);
        }
    }

    private static void drawStream(AncientFieldBrush brush, float reach, float travel, double turn,
                                   int segments, float alpha) {
        if (alpha <= .01f) return;
        EnergyGeometry.Sink vertices = brush.sink();
        Matrix4f matrix = brush.matrix();
        FlowEdge last = edge(reach, travel, turn, 0, alpha);
        for (int i = 1; i <= segments; i++) {
            FlowEdge next = edge(reach, travel, turn, i / (float) segments, alpha);
            vertex(vertices, matrix, last.outer(), FLOW, 0);
            vertex(vertices, matrix, next.outer(), FLOW, 0);
            vertex(vertices, matrix, next.center(), RIM, next.alpha());
            vertex(vertices, matrix, last.center(), RIM, last.alpha());
            vertex(vertices, matrix, last.center(), RIM, last.alpha());
            vertex(vertices, matrix, next.center(), RIM, next.alpha());
            vertex(vertices, matrix, next.inner(), FLOW, 0);
            vertex(vertices, matrix, last.inner(), FLOW, 0);
            last = next;
        }
    }

    private static FlowEdge edge(float reach, float travel, double turn, float along, float alpha) {
        float radius = reach * (.055f + .84f * (1 - travel) * (1 - .66f * along));
        float profile = Mth.sin(Mth.PI * along);
        float width = Math.min(radius * .32f, .024f + .31f * profile * (.55f + .45f * (1 - travel)));
        double angle = turn - travel * 1.34 - along * 1.66;
        double height = .11 + .76 * profile * (1 - travel) + .29 * along;
        return new FlowEdge(radial(angle, radius + width, height + .018), radial(angle, radius, height),
                radial(angle, radius - width, height - .018), alpha * Math.max(0, profile));
    }

    private static void vertex(EnergyGeometry.Sink consumer, Matrix4f matrix, Vec3 point, int rgb, float alpha) {
        EnergyGeometry.vertex(consumer, matrix, (float) point.x, (float) point.y, (float) point.z, .5f, .5f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static float smooth(float t) {
        float x = Mth.clamp(t, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float envelope(float age) {
        float grow = smooth(age / GROW_TICKS);
        float shrink = 1 - smooth((age - HOLD_END_TICK) / SHRINK_TICKS);
        return grow * shrink;
    }

    private record FlowEdge(Vec3 outer, Vec3 center, Vec3 inner, float alpha) { }
}
