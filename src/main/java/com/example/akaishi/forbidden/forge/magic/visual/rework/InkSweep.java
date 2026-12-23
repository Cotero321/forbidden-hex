package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** One folded fan for a contiguous run of clear sweep samples. All positions are relative to B. */
final class InkSweep {
    private InkSweep() {}

    // At admission the director has checked adjacency, length, angle, time and pivot drift.
    // Share just the extent, not a chain of cues. Missing samples start a fresh taper.
    static final class Span {
        final ReworkCastFx before;
        final int index;
        private final Span first;
        private int accepted;

        Span(ReworkCastFx before, Span prior) {
            this.before = before;
            index = prior == null ? 0 : prior.index + 1;
            first = prior == null ? this : prior.first;
        }

        void admit() { first.accepted = index + 1; }
        float front(float age) { return Math.min(age + index, first.accepted); }
    }

    static void paint(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, Vec3 outlet,
                      float age, float detail) {
        var event = cue.event();
        var pose = frame.poseStack().last().pose();
        var p = Paint.from(cue.style().ink());
        var end = event.b().subtract(event.a());
        var span = cue.sweep();
        boolean ue5 = ReworkFxDirector.hasAsset(ReworkFxDirector.FX_SWEEP_CRESCENT);
        if (span == null) {
            // First ray, obstruction or contact. Only the first open ray has a sampled crystal.
            float fade = 1 - FxEnvelope.smooth(age / 1.65f);
            if (fade <= .005f) return;
            float reach = 1 - FxEnvelope.smooth((age - .54f)/1.11f);
            var tail = outlet == null ? end.scale(-.35*fade) : outlet.subtract(event.b()).scale(reach);
            if (tail.lengthSqr() < 1e-7) return;
            var across = across(tail,frame.camera().getPosition().subtract(event.b()));
            if (!ue5) {
                InkLeaf.JET.mesh(InkLeaf.motion(buffers),pose,detail > .5f ? 7 : 4,2,(u,v) -> {
                    double w = (.066 + .52 * Math.sin(3.14159*u)) * (1-.38*u);
                    return new PathRibbon.Edge(tail.scale(u).add(across.scale((v-.5)*w*fade)),
                            v == .5f ? p.light() : p.body(),fade);
                });
            }
            var paper = paper(buffers);
            float rimFade = ue5 ? fade * .52f : fade;
            for (int i = 0; i < 2; i++) {
                boolean lit = i == 1;
                PathRibbon.emit(paper,pose,6,1,0,u -> {
                    double w = (.019 + .137 * (1-u) * Math.sin(3.14159*u)) * rimFade;
                    var at = tail.scale(u).add(across.scale(.57*w));
                    return facet(lit,at,across.scale(w),.24,p.bank(),p.body(),p.silk(),p.light(),rimFade);
                });
            }
            return;
        }

        float extent = Math.min(1,age);
        if (extent <= 0 || age >= cue.ticks()) return;
        float front = span.front(age);
        var from = span.before.b().subtract(span.before.a());
        var drift = span.before.a().subtract(event.a());
        var normal = from.cross(end).normalize();
        var arc = new Arc(from,end,drift,normal.y < 0 ? normal.scale(-1) : normal,
                end.length(),span.index,front,age);
        int slices = detail > .5f ? 11 : 6;
        // The broken inside is one motif moving along the fan. Crop it at every server
        // boundary, leaving the outer crease independent of texture resolution.
        if (!ue5) {
            float start = 1 - (front - span.index) * .25f;
            InkLeaf.SHEAR.strip(InkLeaf.surface(buffers),pose,slices,detail > .5f ? 4 : 2,
                    start,start+extent*.25f,(u,v) -> {
                        float along = extent*u;
                        var s = arc.sample(along);
                        double curl = (.52 - .84*v) * v + v*v*s.peel;
                        var pos = s.at(.076 + .924*v,curl,arc.up);
                        int pigment = VisualMath.mixRgb(p.body(),p.silk(),.78f*(1-v));
                        return new PathRibbon.Edge(pos,pigment,s.alpha);
                    });
        }
        var paper = paper(buffers);
        float edgeScale = ue5 ? .66f : 1f;
        for (int i = 0; i < 2; i++) {
            boolean lit = i == 1;
            PathRibbon.emit(paper,pose,slices,extent,0,u -> {
                var s = arc.sample((float)u);
                var crest = s.at(.094,.079,arc.up);
                float a = s.alpha * edgeScale;
                return lit
                        ? new PathRibbon.Section(new PathRibbon.Edge(s.outer,p.silk(),a),
                                new PathRibbon.Edge(crest,p.light(),a))
                        : new PathRibbon.Section(new PathRibbon.Edge(crest,p.body(),a),
                                new PathRibbon.Edge(s.at(.23,.031,arc.up),p.bank(),a*.82f));
            });
        }
        if (!ue5 && age < 1 && detail > .5f) {
            var head = arc.sample(extent).outer;
            var face = new Matrix4f(pose).translate((float)head.x,(float)head.y,(float)head.z)
                    .rotate(frame.camera().rotation()).rotateZ(-.49f);
            glint(paper,face,0,0,.123f,.9f,p);
            light(buffers,face,.28f,.76f,p.body());
        }
    }

    private record Edge(Vec3 outer, Vec3 radial, double width, double peel, float alpha) {
        Vec3 at(double inward, double lift, Vec3 up) {
            return outer.subtract(radial.scale(width*inward)).add(up.scale(width*lift));
        }
    }

    private record Arc(Vec3 from, Vec3 end, Vec3 drift, Vec3 up, double radius, int index, float front, float age) {
        Edge sample(float u) {
            // Age at passage and distance from either tip agree on shared sector boundaries.
            float elapsed = age-u;
            float behind = Math.max(0,front-index-u);
            float fade = 1-FxEnvelope.smooth((elapsed-.38f)/2.62f);
            float open = FxEnvelope.smooth((index+u)*1.45f);
            double point = Math.sqrt(Math.min(1,behind*1.76));
            // Shape the spent edge before the material's alpha cutoff can cut across a wide fan.
            // The ridge outlasts the inside: both edges meet at the same narrow moving tip.
            double retreat = 1 - FxEnvelope.smooth((elapsed-1.06f)/1.59f);
            double width = (.91+.19*Math.sin(3.7*behind)) * point * open * retreat;
            var radial = from.lerp(end,u).normalize();
            var outer = radial.scale(radius).subtract(end).add(drift.scale(1-u));
            double peel = FxEnvelope.smooth((elapsed-.33f)*.66f) * (.52+.35*Math.sin(5*behind));
            return new Edge(outer,radial,width,peel,fade);
        }
    }
}
