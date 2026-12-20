package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** One closed seal in flight. Its hooks open on contact, leaving the six ground claws to the field. */
final class AncientPrisonDelivery {
    private static final int PALE = 0xF0C7FF, GOLD = 0xFFDF86;

    private AncientPrisonDelivery() {}

    static void draw(AncientFieldBrush brush, AncientSpellFx event, VisualTrail trail, Vec3 launch,
                     Vec3 camera, float elapsed) {
        boolean hit = event.phase() == AncientSpellFx.Phase.HIT;
        if (!hit && event.phase() != AncientSpellFx.Phase.BEGIN && event.phase() != AncientSpellFx.Phase.UPDATE) return;
        Vec3 center = hit ? event.a().lerp(event.b(), .105) : AncientBoltClock.head(event, launch, elapsed);
        float near = (float) Math.min(1, camera.distanceTo(center) * .27);
        float open = hit ? FxEnvelope.smooth(elapsed / 6) : 0;
        float alpha = 1 - open;
        if (alpha < .005f || near < .01f) return;
        Matrix4f view = brush.matrix();
        Vec3 p = center.subtract(event.a());
        AncientDread.prison(AncientInlay.local(brush.sink(), view, brush.detail), p,
                event.b().subtract(event.a()).normalize(), near * (1 + open), open,
                (event.p0() + elapsed) * .21f + open * .57f, alpha);
        EnergyGeometry.Sink out = brush.sink();
        if (event.phase() == AncientSpellFx.Phase.UPDATE)
            wake(out, view, event, trail, launch, center, camera, elapsed);
        Matrix4f face = new Matrix4f(view).translate((float) p.x, (float) p.y, (float) p.z).rotate(brush.facing)
                .rotateZ((event.p0() + elapsed) * .21f + open * .57f);
        float scale = near * (1 + open);
        AncientPrism.LATCH.stamp(out, face, .175f * scale, alpha, PALE);
        float radius = (.135f + open * .38f) * scale;
        int hooks = hit ? 6 : 3;
        for (int i = 0; i < hooks; i++) {
            Matrix4f hook = new Matrix4f(face).rotateZ(i * 6.2831855f / hooks).translate(0, radius, .009f * near);
            AncientPrism.CROOK.stamp(out, hook, .122f * scale, alpha, i % 3 == 0 ? GOLD : PALE);
        }
        AncientPrism.STAR.stamp(out, new Matrix4f(face).translate(0, 0, .016f * near),
                (.075f + open * .34f) * near, alpha, GOLD);
    }

    private static void wake(EnergyGeometry.Sink out, Matrix4f view, AncientSpellFx event, VisualTrail trail,
                             Vec3 launch, Vec3 head, Vec3 camera, float elapsed) {
        float fade = AncientBoltClock.rootFade(event, launch, elapsed);
        Vec3 prev = fade > 0 ? launch : null;
        Vec3 half = null;
        for (var sample : trail.samples()) {
            float age = event.worldTick() - sample.tick() + elapsed;
            if (age >= 6) continue;
            boolean tip = sample.tick() == event.worldTick();
            Vec3 at = tip ? head : AncientBoltClock.history(event, sample, launch);
            float strength = tip ? 1 : 1 - age / 6;
            if (prev != null && prev.distanceToSqr(at) > 1e-8) {
                Vec3 axis = at.subtract(prev).cross(camera.subtract(prev)).normalize();
                if (half == null) half = axis.scale(width(prev, camera, fade));
                if (axis.dot(half) < 0) axis = axis.scale(-1);
                Vec3 next = axis.scale(width(at, camera, strength));
                AncientPrism.WAKE.edge(out, view, prev.subtract(event.a()), half, fade * .9f, fade, PALE, true);
                AncientPrism.WAKE.edge(out, view, at.subtract(event.a()), next, strength * .9f, strength, PALE, false);
                half = next;
            }
            prev = at;
            fade = strength;
        }
    }

    private static double width(Vec3 point, Vec3 camera, float amount) {
        return Math.min(.127, point.distanceTo(camera) * .023) * amount;
    }
}
