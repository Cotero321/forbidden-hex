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
        // The line is already paid, so the thin filament connects at once. Its thick front races along it.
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
        Vec3 up = axis.cross(side);
        float size = (flow ? .101f : link ? .055f : .041f) * (float)Math.min(1, length * 1.45);
        int slices = (int)Math.min(fine ? 48 : 20, Math.max(8, length * (fine ? (flow ? 7 : 4.5) : 2.5)));
        var pose = frame.poseStack().last().pose();
        int layers = fine && alpha > .5f ? (flow ? 5 : 3) : 2;
        var brush = buffers.getBuffer(EnergyRenderTypes.material(ForbiddenVisualMaterials.INK_TRACE, EnergyGeometry.WHITE));
        double turns = Math.min(4.2, .48 + length * (flow ? .40 : .25));
        double spin = (e.session().getLeastSignificantBits() & 63) * .1 - age * (flow ? .86 : 1.24);
        for (int layer = 0; layer < layers; layer++) {
            int band = layer;
            int thread = band == 2 ? accent : paint.body();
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
                double pulse = flow ? .33 : link ? .78 : 1.6;
                Vec3 center = at.add(side.scale(width * swell * pulse));
                if (band == 0) return stroke(center, side.scale(width), paint.bank(), paint.body(), fade);
                if (band == 1) return stroke(center.add(side.scale(-.13 * width)), side.scale(width * .32),
                        paint.silk(), paint.light(), fade);
                double theta = phase + (band - 2) * (Math.PI * 2 / 3);
                double spread = radius * (.26 + (flow ? 1.73 : 1.34) * left + .63 * front);
                Vec3 roll = side.scale(Math.cos(theta)).add(up.scale(Math.sin(theta)));
                Vec3 helix = center.add(roll.scale(spread));
                return stroke(helix, side.add(roll.scale(.36)).scale(width * (band == 2 ? .31 : .17)),
                        thread, band == 4 ? paint.light() : paint.silk(), fade * .89f);
            });
        }
        var out = paper(buffers);
        int count = fine ? Math.min(9, (int)Math.ceil(length / 1.85)) : 0;
        int light = VisualMath.mixRgb(accent, paint.light(), .69f);
        for (int i = 0; i < count; i++) {
            double t = (i + p * (flow ? 2.84 : 1)) / count;
            if (t >= lead || t <= breakOff) continue;
            double a = t * 2 * Math.PI * turns + spin;
            Vec3 pos = span.scale(1 - t).add(side.scale(size * Math.cos(a) * 2.41));
            var chip = new Matrix4f(pose).translate((float)pos.x, (float)pos.y, (float)pos.z);
            float w = size * (float)Math.min(1, view.distanceTo(pos));
            gem(out, plane(chip, axis, side), 0, 0, w * 1.13f, w * .23f, paint.body(), light, alpha);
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
                float r = (float)Math.min(size * 3.45 * Math.min(1, eye.length()),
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
        var along = plane(head, axis, side);
        var face = new Matrix4f(head).rotate(frame.camera().rotation());
        for (int arm = -1; arm <= 1; arm += 2) {
            float s = Math.min(headSize, (float)length * lead / 6);
            var barb = new Matrix4f(along).scale(s, arm * s, s);
            curve(out, barb, fine ? 8 : 4, paint.bank(), paint.silk(), alpha, .43,
                    -5.8, .19, -3.8, 2.4, -1.1, 2.11, 0, 0);
        }
        glint(out, face, 0, 0, headSize * (link ? 2.35f : 1.67f), alpha, paint);
        if (fine) light(buffers, face, headSize * 4.45f, alpha * .64f, paint.body());
    }
}
