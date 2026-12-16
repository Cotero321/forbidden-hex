package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** One paid pulse or one authorized hop. No target search and no extrapolation. */
final class InkStream {
    private InkStream() {}

    static void pulse(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, Vec3 start,
                      float age, float detail, WordKey delivery) {
        var e = cue.event();
        Vec3 span = start.subtract(e.b());
        double length = span.length();
        if (length < .015) return;
        boolean flow = delivery == WordKey.CHANNEL;
        boolean link = delivery == WordKey.CHAIN;
        boolean fine = detail > .5f;
        var d = cue.style().descriptor();
        int ink = cue.style().ink();
        int accent = d == null ? ink : InkFlight.accent(d, link ? delivery : flow ? WordKey.LINE : WordKey.ATTACH, ink);
        var paint = Paint.from(link ? accent : ink);
        float p = age / cue.ticks();
        // A paid stroke connects at once. The thicker front then travels along it.
        // For a chain, reveal only the part that has reached the next body at the LINK clock.
        float lead = link ? Math.min(1, age / ReworkFxDirector.LINK_TRAVEL)
                : flow ? Math.min(1, .085f + age * .72f) : .38f + .62f * FxEnvelope.smooth(p * 2);
        float breakOff = link ? Math.max(0, (age - ReworkFxDirector.LINK_TRAVEL) / 3)
                : FxEnvelope.smooth(flow ? (p - .77f) / .23f : (p - .33f) / .67f);
        float strength = 1 - FxEnvelope.smooth((p - (flow ? .81f : .55f)) / (flow ? .19f : .45f));
        if (d != null && d.inks().containsKey(WordKey.RESTRAIN.word().id())) strength *= .5f;
        float alpha = strength;
        float extent = link ? lead : 1;
        if (extent <= breakOff || alpha <= 0) return;
        Vec3 view = frame.camera().getPosition().subtract(e.b());
        Vec3 axis = span.normalize().scale(-1);
        Vec3 side = across(span, view);
        float size = (flow ? .101f : link ? .055f : .041f) * (float)Math.min(1, length * 1.45);
        int slices = (int)Math.min(fine ? 48 : 20, Math.max(8, length * (fine ? (flow ? 7 : 4.5) : 2.5)));
        var pose = frame.poseStack().last().pose();
        var brush = buffers.getBuffer(EnergyRenderTypes.material(ForbiddenVisualMaterials.INK_TRACE, EnergyGeometry.WHITE));
        double turns = Math.min(4.2, .48 + length * (flow ? .40 : .25));
        double spin = (e.session().getLeastSignificantBits() & 63) * .1 - age * (flow ? .86 : 1.24);
        int lit = VisualMath.mixRgb(accent, paint.silk(), .74f);
        for (int layer = 0; layer < 2; layer++) {
            boolean light = layer == 1;
            PathRibbon.emit(brush, pose, slices, 1, 1, u -> {
                double t = breakOff + (extent - breakOff) * u;
                Vec3 at = span.scale(1 - t);
                double phase = Math.PI * 2 * turns * t + spin;
                double swell = Math.sin(phase);
                float front = 1 - FxEnvelope.smooth((float)(Math.abs(lead - t) * length * 1.78));
                float left = FxEnvelope.smooth((float)((lead - t) * length * 3.1));
                // Keep the paid channel continuous on both sides of the travelling swell.
                float floor = flow ? .86f : .45f;
                float fade = alpha * (floor + (1 - floor) * Math.max(left, front));
                double cap = Math.min(1, Math.min(u, 1-u) * 16);
                double radius = size * cap * Math.min(1, view.distanceTo(at) * 1.18);
                double core = flow ? .48 + .34 * left : .18 + .64 * left;
                double width = radius * (core + (flow ? .32 : .62) * front) * (.91 + .09 * swell);
                double pulse = flow ? .17 : link ? .42 : .72;
                Vec3 center = at.add(side.scale(width * swell * pulse));
                // One continuous beam. The ridge turns through the body as the pulse passes.
                double bevel = .24 + .28 * Math.cos(phase);
                return facet(light, center, side.scale(width * (flow ? 1.31 : 1.17)), bevel,
                        paint.bank(), paint.body(), lit, paint.light(), fade);
            });
        }
        // Only a travelling hop or an attachment has a head. The channel's endpoint
        // is accented separately by the receipt, never by a second star in midair.
        if (flow) {
            if (cue.style().sustained()) {
                // The moving pair stays between the clipped endpoints of this paid pulse.
                double t = Math.min(lead, .23 + .46 * p);
                Vec3 at = span.scale(1 - t);
                var collar = new Matrix4f(pose).translate((float)at.x, (float)at.y, (float)at.z);
                Vec3 eye = view.subtract(at);
                float r = (float)Math.min(size * 2.35 * Math.min(1, eye.length()),
                        .68 * length * Math.max(0, Math.min(t - breakOff, 1 - t)));
                // Keep a narrow ellipse when looking across the stream instead of a single pixel.
                Vec3 normal = eye.normalize();
                Vec3 minor = normal.cross(side).scale(.5 + .5 * Math.abs(normal.dot(axis)));
                if (r > .005f) InkNib.sustain(buffers, plane(collar, side, minor), cue.style(), r, p, alpha, detail);
            }
            return;
        }
        Vec3 offset = span.scale(1 - lead);
        float headSize = size * (float)Math.min(1, view.distanceTo(offset));
        var head = new Matrix4f(pose).translate((float)offset.x, (float)offset.y, (float)offset.z);
        var out = paper(buffers);
        var along = plane(head, axis, side);
        var face = new Matrix4f(head).rotate(frame.camera().rotation());
        for (int arm = -1; arm <= 1; arm += 2) {
            float s = Math.min(headSize, (float)length * lead / 6);
            var barb = new Matrix4f(along).scale(s, arm * s, s);
            cut(out, barb, alpha, paint.bank(), paint.body(), lit, paint.light(),
                    -5.4, .26, -2.45, 1.35, 0, 0, .8);
        }
        glint(out, face, 0, 0, headSize * (link ? 2.35f : 1.67f), alpha, paint);
        if (fine) light(buffers, face, headSize * 4.45f, alpha * .64f, paint.body());
    }
}
