package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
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
        float size = (flow ? .122f : link ? .086f : .077f) * (float)Math.min(1, length * 1.45);
        int slices = (int)Math.min(fine ? 48 : 20, Math.max(8, length * (fine ? (flow ? 7 : 4.5) : 2.5)));
        var pose = frame.poseStack().last().pose();
        double turns = Math.min(4.1, .54 + length * (flow ? .34 : .19));
        double spin = (e.session().getLeastSignificantBits() & 63) * .1 - age * (flow ? .81 : 1.11);
        int lit = VisualMath.mixRgb(accent, paint.silk(), .74f);
        var veil = InkLeaf.motion(buffers);
        Vec3 depth = axis.cross(side);
        double spanWidth = extent - breakOff;
        double flat = Math.abs(axis.dot(view.subtract(span.scale(.5)).normalize()));
        double height = size * (flow ? 3.38 : link ? 2.36 : 2.74);
        // A torn sheet under the bevel. Roll through the plane as the root peels away.
        InkLeaf.DUST.mesh(veil, pose, slices, fine ? 3 : 1, (u,v) -> {
            double t = breakOff + spanWidth * u;
            Vec3 at = span.scale(1 - t);
            double a = t * 2 * Math.PI * turns + spin;
            double rim = 1 - 2 * v;
            double wave = Math.sin(a + rim * .77);
            double swell = 1 - FxEnvelope.smooth((float)(Math.abs(t - lead) * length * .81));
            double near = Math.min(1, view.distanceTo(at) * (.96 - .57 * flat));
            double cap = Math.min(1, Math.min(u * 5.8, (1 - u) * 7.8));
            double r = height * near * cap * (.89 + .23 * wave + .26 * swell + .21 * Math.cos(2.6*a));
            double ridge = r * (.31 * Math.sin(a - v) + rim);
            Vec3 point = at.add(side.scale(ridge)).add(depth.scale(.54 * r * rim * Math.cos(a)));
            int shadow = VisualMath.mixRgb(paint.body(), paint.silk(), (float)(.47 + .39 * wave));
            int color = VisualMath.mixRgb(shadow, lit, (float)(.53 * swell + .34 * (1 - v)));
            return new PathRibbon.Edge(point, color, alpha * (float)(.77 - .19 * flat));
        });
        // A brighter wave and two independent wakes, cut off at the actual paid segment.
        int plumes = fine ? (flow ? 4 : 2) : 1;
        for (int i = 0; i < plumes; i++) {
            boolean front = i == 0;
            double travel = front ? lead : (age * (flow ? .13 : .21) + .59 * i) % 1.82 - .38;
            double radius = Math.min(.46, (flow ? 1.69 : .88) / length);
            double lo = Math.max(breakOff, travel - radius * (front ? 1.5 : 1));
            double hi = Math.min(extent, travel + radius * (front ? .11 : .65));
            if (hi - lo <= .012) continue;
            double weight = Math.min(1,(hi - lo) / radius);
            double sign = i % 2 == 1 ? -1 : 1;
            boolean peel = i == 2 || breakOff > .02;
            var sheet = peel ? InkLeaf.DUST : front ? InkLeaf.SURGE : InkLeaf.PLUME;
            sheet.mesh(veil,pose,fine ? 13 : 6,2,(u,v) -> {
                double t = lo + (hi - lo) * u;
                Vec3 at = span.scale(1 - t);
                double x = t * 2 * Math.PI * turns + spin;
                double angle = x * .89 + sign * (.57 * v + .33) + (front ? 0 : travel * 1.12);
                double r = Math.min(1,view.distanceTo(at) * (.86 - .56 * flat)) * height * weight;
                double curl = Math.sin(angle) * (front ? .37 : .68);
                double half = (front ? .55 : peel ? .94 : .39) * (1.1 - .43 * Math.cos(u * 6.28));
                double delta = (.09 + curl + half * (1 - 2*v)) * r * Math.sin(Math.PI * u);
                Vec3 point = at.add(side.scale(sign * delta)).add(depth.scale(.42 * r * Math.cos(angle)));
                int tint = VisualMath.mixRgb(paint.body(), paint.silk(), front ? .42f + .57f * u : .46f + .54f * v);
                return new PathRibbon.Edge(point, tint, (float)(alpha * weight * (front ? .77 : peel ? .78 : .56)));
            });
        }
        if (flow) {
            float mouth = (float)(size * Math.min(1, view.distanceTo(span) * .61));
            float open = (1 - FxEnvelope.smooth((p - .55f) * 4.6f)) * alpha;
            var face = plane(new Matrix4f(pose).translate((float)span.x,(float)span.y,(float)span.z),
                    side, view.subtract(span).normalize().cross(side));
            var root = new Matrix4f(face).scale(mouth).rotateZ(age * .26f);
            InkLeaf.RUPTURE.stamp(veil,root,5.9f,5.9f,lit,paint.body(),open * .73f);
            for (int i = 0; i < 3; i++) {
                var tooth = new Matrix4f(root).rotateZ(2.0944f * i).translate(0, 1.84f, 0).rotateZ(.69f);
                InkLeaf.PETAL.stamp(veil,tooth,1.43f,2.12f,paint.silk(),paint.body(),open);
            }
            if (fine) InkLeaf.SPRAY.stamp(veil,root,9.2f,9.2f,paint.silk(),accent,open * .66f);
        }
        // The local tangents follow the released segment. A broken root sheds matter in place.
        if (fine) {
            int count = flow ? 54 : 18;
            for (int i = 0; i < count; i++) {
                double lane = i * .618033989 + age * (.027 + .005 * (i % 7));
                double t = lane - Math.floor(lane);
                if (t > extent) continue;
                Vec3 at = span.scale(1 - t);
                double radius = height * Math.min(1, view.distanceTo(at) * .63);
                double phase = t * turns * Math.PI * 2 + spin + 2.4 * i;
                double scatter = radius * (.28 + .19 * (i % 6) + breakOff * .55);
                Vec3 point = at.add(side.scale(scatter * Math.sin(phase))).add(depth.scale(scatter * Math.cos(phase)));
                float s = (float)Math.min((.016 + .006 * (i % 5)) * radius, length * Math.min(t, extent - t) * .29);
                if (s < .001f) continue;
                float fade = (float)(.81 + .18 * Math.cos(i * 12.31 + age * 1.38)) * alpha;
                var drift = plane(new Matrix4f(pose).translate((float)point.x,(float)point.y,(float)point.z),axis,side);
                if (i % 4 == 0) InkLeaf.FLARE.stamp(veil,drift,s * 5,s * 5,paint.light(),paint.silk(),fade);
                else InkLeaf.LANCE.stamp(veil,drift,s * 5,s * 2.4f,paint.silk(),lit,fade);
            }
        }
        var brush = buffers.getBuffer(EnergyRenderTypes.material(ForbiddenVisualMaterials.INK_TRACE, EnergyGeometry.WHITE));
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
                double core = flow ? .26 + .12 * left : .23 + .34 * left;
                double width = radius * (core + (flow ? .32 : .62) * front) * (.92 + .31 * Math.sin(phase * 1.62) + .19 * Math.cos(phase * 3.4));
                double pulse = flow ? 1.22 : link ? .85 : 1.06;
                Vec3 center = at.add(side.scale(width * swell * pulse));
                // One continuous beam. The ridge turns through the body as the pulse passes.
                double bevel = -.15 + .41 * Math.cos(phase);
                return facet(light, center, side.scale(width * (flow ? 1.31 : 1.17)), bevel,
                        paint.bank(), paint.body(), paint.silk(), 0xFAFFFF, fade);
            });
        }
        // Only a travelling hop or an attachment has a head. The channel's endpoint
        // is accented separately by the receipt, never by a second star in midair.
        if (flow) {
            if (fine) {
                var strip = buffers.getBuffer(EnergyRenderTypes.glow(SpellVfx.GLOW));
                PathRibbon.emit(strip,pose,slices,1,1.0 / (length * spanWidth),u -> {
                    double t = breakOff + spanWidth * u;
                    Vec3 at = span.scale(1 - t);
                    double wave = Math.sin(t * 2 * Math.PI * turns + spin);
                    double cap = Math.min(1, Math.min(u, 1-u) * 8);
                    double w = height * cap * (.95 + .31 * wave) * Math.min(1, view.distanceTo(at) * .58);
                    return stroke(at,side.scale(w),accent,paint.silk(),alpha * .49f);
                });
            }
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
        var along = plane(head, axis, side);
        var face = new Matrix4f(head).rotate(frame.camera().rotation());
        float cap = Math.min(headSize, (float)length * (extent - breakOff) / 9);
        var flare = new Matrix4f(along).scale(cap).translate(-3.9f,0,0);
        InkLeaf.PINION.stamp(InkLeaf.motion(buffers), flare, 7.8f, 5.3f, lit, accent, alpha);
        var out = paper(buffers);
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
