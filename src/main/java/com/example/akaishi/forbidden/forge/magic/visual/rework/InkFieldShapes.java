package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** Spatial accents in the existing world pass. Each one needs a paid receipt, never a local aim prediction. */
final class InkFieldShapes {
    private InkFieldShapes() {}

    static boolean ward(ReworkFxDescriptor d) {
        return d != null && d.delivery().equals(WordKey.PLACE.label())
                && d.effects().get(0).space().footprint() == Footprint.VOLUME
                && d.effects().get(0).word().equals(WordKey.WARD.word().id());
    }

    static boolean wave(ReworkFxDescriptor d) {
        return d != null && d.effects().get(0).space().footprint() == Footprint.WAVE;
    }

    static boolean vortex(ReworkFxDescriptor d, ReworkCastFx e) {
        return e.phase() == Phase.PULSE && d != null && d.effects().get(0).space().footprint() == Footprint.VORTEX;
    }

    static int tint(ReworkFxDirector.Style style, WordKey word) {
        return InkFlight.accent(style.descriptor(),word,style.ink());
    }

    static boolean paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, Vec3 origin, float age, float detail) {
        var e = cue.event();
        var d = cue.style().descriptor();
        if (d == null) return false;
        var effect = d.effects().get(e.effectIndex());
        var space = effect.space();
        var matrix = frame.poseStack().last().pose();
        float p = age / cue.ticks();
        if (e.phase() == Phase.ECHO && e.targetId() == ReworkCastFx.FIELD_GEOMETRY
                && d.inks().containsKey(WordKey.DELAY.word().id())) {
            float r = Math.max(.5f, ReworkWorldAmounts.hp(space.radius()));
            int rgb = tint(cue.style(), WordKey.DELAY);
            // Only the countdown runs out. The paid boundary stays legible until the switch.
            InkFields.groundArc(frame,buffers,matrix,origin,r,.034f,.45f,rgb,false,0,360,detail);
            InkSigil.anchors(frame,buffers,matrix,origin,space,r,age,1-.22f*p*p,detail,rgb);
            // The four dashes count down in place. The tip reaches twelve o'clock at the scheduled release.
            for (int i = 0; i < 4; i++) {
                float remaining = Math.min(1, 1 + i - 4*p);
                if (remaining > 0) InkFields.groundArc(frame,buffers,matrix,origin,r,.055f,.8f,rgb,true,
                        90 - i*90 - 84,84*remaining,detail);
            }
            double angle = 2*Math.PI*p;
            Vec3 offset = new Vec3(r*Math.sin(angle), 0, -r*Math.cos(angle));
            var tip = new Matrix4f(matrix).translate((float)offset.x,InkFields.groundLift(frame,origin.add(offset))+.04f,
                    (float)offset.z).rotate(frame.camera().rotation());
            InkBrush.glint(InkBrush.paper(buffers),tip,0,0,.14f+.075f*p,1,InkBrush.Paint.from(rgb));
            return true;
        }
        if (wave(d) && (e.phase() == Phase.TRACE || e.phase() == Phase.PULSE)) {
            if (e.phase() == Phase.TRACE || e.targetId() == ReworkCastFx.FIELD_GEOMETRY)
                crest(frame, buffers, matrix, cue, age, detail);
            return true;
        }
        if (e.phase() != Phase.PULSE || e.amountRatio() <= 0) return false;
        if (vortex(d,e)) {
            var pulses = effect.clock().pulses();
            int index = e.reason();
            float elapsed = pulses.get(index).tickOffset() + age;
            float alpha = index+1 == pulses.size() ? Math.min(1,(cue.ticks()-age)/3) : 1;
            float radius = ReworkWorldAmounts.hp(space.radius());
            int rgb = tint(cue.style(),WordKey.VORTEX);
            InkFields.groundArc(frame,buffers,matrix,origin,radius,.068f,alpha*.8f,rgb,false,elapsed*7,310,detail);
            InkSigil.anchors(frame,buffers,matrix,origin,space,radius,elapsed,alpha,detail,rgb);
            spiral(buffers,matrix,frame.camera().getPosition().subtract(origin),elapsed,radius,ReworkWorldAmounts.hp(space.dimensions().get("height")),
                    rgb,alpha,detail,false);
            return true;
        }
        if (space.footprint() == Footprint.RISE && e.targetId() == ReworkCastFx.FIELD_GEOMETRY) {
            float height = Math.min((float)(e.a().y-e.b().y),ReworkWorldAmounts.hp(space.dimensions().get("height")));
            if (height <= .05f || e.a().subtract(e.b()).horizontalDistanceSqr() > 1e-6) return true;
            float reach = .04f + (height-.04f)*FxEnvelope.smooth(Math.min(1,p*1.65f));
            float alpha = 1 - FxEnvelope.smooth((p-.54f)/.46f);
            int rgb = tint(cue.style(),WordKey.RISE);
            spiral(buffers,matrix,frame.camera().getPosition().subtract(origin),age,.5f,reach,rgb,alpha,detail,true);
            if (reach > .16f) risingLeaves(buffers,matrix,reach,p,alpha,rgb,detail);
            var cap = new Matrix4f(matrix).translate(0,reach-.022f,0).rotateX(-1.5707964f);
            var out = InkBrush.paper(buffers);
            var edge = InkBrush.Paint.from(rgb);
            for (int i=0;i<3;i++) {
                var petal = new Matrix4f(cap).rotateZ(age*.1745f+i*2.0944f);
                InkBrush.crescent(out,petal,11,.407f,.09f,.15,1.78,edge.bank(),edge.silk(),alpha);
                InkBrush.gem(out,petal,.28f,.065f,.159f,.051f,edge.body(),edge.light(),alpha);
                if (detail>.5f) InkBrush.glint(out,petal,.38f,.055f,.096f,alpha,edge);
            }
            return true;
        }
        if (d.delivery().equals(WordKey.PLACE.label()) && !ward(d) && !d.singleTarget()
                && (space.footprint()==Footprint.RING || space.footprint()==Footprint.VOLUME)) {
            float radius = ReworkWorldAmounts.hp(space.radius());
            float alpha = .94f * (1-p*p);
            InkFields.groundArc(frame,buffers,matrix,origin,radius,.054f,alpha,cue.style().ink(),true,35*p,360,detail);
            InkSigil.anchors(frame,buffers,matrix,origin,space,radius,age,alpha,detail,cue.style().ink());
            if (space.footprint()==Footprint.RING) {
                float inner = ReworkWorldAmounts.hp(space.dimensions().get("innerRadius"));
                InkFields.groundArc(frame,buffers,matrix,origin,inner+.046f,.046f,alpha,cue.style().ink(),true,-35*p,360,detail);
            }
        }
        return false;
    }

    // Loosely spaced slivers share the column front. No new births during its final fade.
    private static void risingLeaves(BufferSource buffers, Matrix4f matrix, float reach, float p, float alpha,
                                     int rgb, float detail) {
        var buffer = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE,EnergyGeometry.WHITE));
        int edge = VisualMath.mixRgb(rgb,0xFFF1C4,.72f);
        int count = detail>.5f ? 5 : 3;
        for (int i=0;i<count;i++) {
            float seed = (i*7 % 11)/11f;
            float t = (p - .27f*seed)/(.58f+.12f*seed);
            if (t<=0 || t>=1) continue;
            double a = i*2.4 + t*.82;
            double r = .31 + .13*seed;
            var axis = new Vec3(Math.cos(a),0,Math.sin(a));
            var side = new Vec3(-axis.z,0,axis.x);
            var tip = axis.scale(r).add(0,.04+(reach-.05)*t,0);
            double length = Math.min(tip.y-.028,.26+.45*seed);
            PathRibbon.emit(buffer,matrix,3,1,0,u -> {
                var pos = tip.add(0,-length*u,0).add(axis.scale(-u*.08));
                float k = alpha*(float)Math.sin(Math.PI*t);
                var width = side.scale(.087*Math.sin(Math.PI*u));
                return new PathRibbon.Section(new PathRibbon.Edge(pos.add(width),edge,k*(float)(1-u)),
                        new PathRibbon.Edge(pos.subtract(width),rgb,.71f*k));
            });
        }
    }

    private static void spiral(BufferSource buffers, Matrix4f matrix, Vec3 eye, float elapsed, float radius,
                               float height, int rgb, float alpha, float detail, boolean rise) {
        // Preserve the central view as each lobe passes in front of the subject.
        Vec3 sight = new Vec3(eye.x, 0, eye.z).normalize();
        int count = detail > .5f ? 3 : 2;
        var paint = InkBrush.Paint.from(rgb);
        var body = InkBrush.paper(buffers);
        double twist = rise ? 2.25 : 5.4;
        double rotation = elapsed * (rise ? .15 : .12);
        // A single solid fold carries the silhouette at every detail level. Its ridge and
        // the ink surface below follow the same pitch; no parallel highlight thread.
        for (int i = 0; i < count; i++) {
            double start = Math.PI * 2 * i / count + rotation;
            PathRibbon.emit(body, matrix, detail > .5f ? 24 : 12, 1, 1, t -> {
                double a = start - t * twist;
                double r = helixRadius(radius, rise, start, t);
                double y = .015 + Math.max(0, height - .04) * t;
                var radial = new Vec3(Math.cos(a), 0, Math.sin(a));
                var point = radial.scale(r).add(0, y, 0);
                double taper = Math.sin(Math.PI * t);
                // Tangent to the column for RISE, banked down and in for VORTEX.
                Vec3 across = rise ? new Vec3(-radial.z, 0, radial.x).scale(.17)
                        : radial.scale(-.109).add(0, -.203, 0);
                float flash = helixFlash(t, elapsed);
                float weight = alpha * (float)Math.sqrt(Math.max(0, taper)) * frontOpacity(sight, a);
                int edge = VisualMath.mixRgb(paint.silk(), paint.light(), flash);
                return new PathRibbon.Section(new PathRibbon.Edge(point, edge, weight),
                        new PathRibbon.Edge(point.add(across.scale(taper)), paint.bank(), weight));
            });
            if (!rise && detail > .5f) {
                for (int j = 0; j < 3; j++) {
                    float t = (elapsed * .032f + j / 3f + i * .062f) % 1;
                    float a = (float)(start - t * twist);
                    float r = radius * (.88f - .61f * t);
                    var leaf = new Matrix4f(matrix).rotateY(-a).translate(r, .15f + (height - .38f) * t, 0)
                            .rotateY(1.5708f).rotateZ(1.27f + .9f * t);
                    float life = alpha * (float)Math.sin(Math.PI * t);
                    InkBrush.gem(body, leaf, 0, 0, .184f, .054f, paint.body(), paint.light(), life);
                }
            }
        }
        var surface = InkLeaf.surface(buffers);
        var motif = rise ? InkLeaf.RISE : InkLeaf.EDDY;
        int lobes = rise ? 1 : 2;
        for (int i = 0; i < count; i++) {
            double start = Math.PI * 2 * i / count + rotation;
            for (int k = 0; k < lobes; k++) {
                int lobe = k;
                motif.mesh(surface, matrix, detail > .5f ? 10 : 6, 2, (u, v) -> {
                    double t = (lobe + u) / lobes;
                    double a = start - t * twist;
                    double r = helixRadius(radius, rise, start, t);
                    double y = .015 + Math.max(0, height - .04) * t;
                    double fill = Math.sin(t * Math.PI);
                    float light = helixFlash(t, elapsed);
                    if (rise) {
                        // Vary only the horizontal spread. Every tip remains below the reported ceiling.
                        a += (.12 - .95 * v) * fill;
                        r += .047 * Math.sin(v * Math.PI) * fill;
                    } else {
                        double fold = fill * (.24 - v) * (.67 + .15 * light);
                        r += fold * .33;
                        y += fold;
                    }
                    int tone = VisualMath.mixRgb(paint.body(), paint.silk(), .46f * (1 - v) + .48f * light);
                    float weight = alpha * (float)Math.sqrt(Math.max(0, fill)) * frontOpacity(sight, a);
                    return new PathRibbon.Edge(new Vec3(r * Math.cos(a), y, r * Math.sin(a)), tone,
                            weight * ((rise ? .82f : .70f) + .17f * light));
                });
            }
        }
    }

    private static float frontOpacity(Vec3 sight, double angle) {
        double towardEye = sight.x*Math.cos(angle) + sight.z*Math.sin(angle);
        return 1 - .68f * FxEnvelope.smooth((float)((towardEye - .48) / .48));
    }

    private static double helixRadius(float radius, boolean rise, double start, double t) {
        return radius * (rise ? .87 : .96 - .56 * t + .033 * Math.sin(start + 12 * t));
    }

    private static float helixFlash(double t, float elapsed) {
        return (float)Math.pow(.5 + .5 * Math.cos(11 * t - elapsed * .52), 4);
    }

    /** A is an orientation witness on the initial pulse. Only TRACE advances the leading edge. */
    private static void crest(Frame frame, BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float age, float detail) {
        var e = cue.event();
        var delta = e.b().subtract(e.a());
        if (delta.horizontalDistanceSqr() < 1e-8) return;
        boolean moving = e.phase() == Phase.TRACE;
        var center = moving ? delta.scale(Math.min(1,age)-1) : Vec3.ZERO;
        var forward = new Vec3(delta.x,0,delta.z).normalize();
        // Local +X is forward, +Z spans the front. The rolled side stays in the rear half of WAVE_DEPTH.
        var face = InkBrush.plane(new Matrix4f(matrix).translate((float)center.x,(float)center.y+.028f,
                (float)center.z),forward,new Vec3(0,1,0));
        float half = ReworkWorldAmounts.hp(cue.style().descriptor().effects().get(0).space().radius());
        if (half <= 0) return;
        var ink = InkBrush.Paint.from(tint(cue.style(),WordKey.WAVE));
        double time = (e.worldTick()%3600 + age)*Math.PI/9;
        float wash = FxEnvelope.smooth(age-1);
        float handoff = FxEnvelope.smooth((age-1)*3);
        float alpha = 1 - FxEnvelope.smooth((age-1)/(cue.ticks()-1));
        float rise = (1-.72f*wash) * (.26f+.74f*alpha);
        // The previous step is still at full height as the next one starts.
        if (moving) alpha *= FxEnvelope.smooth(age*3);
        alpha *= 1-.54f*handoff;
        if (alpha < .012f) return;
        float density = alpha;
        boolean fine = detail > .5f;
        int steps = fine && age < 2 ? 20 : 10;
        var body = InkBrush.paper(buffers);
        // Compute each profile only once. The three bands meet at exactly the same crest and shoulder.
        var sections = new PathRibbon.Section[3][steps+1];
        for (int i=0; i<=steps; i++) {
            double x = 2d*i/steps-1;
            double h = waveHeight(time,x)*rise;
            double z = x*half;
            float light = (float)(.5+.5*Math.cos(time+x*12));
            float a = density*(float)Math.min(1,(1-Math.abs(x))*5);
            var heel = new PathRibbon.Edge(new Vec3(-.485,0,z),ink.bank(),.22f*a);
            var slope = new PathRibbon.Edge(new Vec3(-.36,.61*h,z),ink.body(),.73f*a);
            var curl = new PathRibbon.Edge(new Vec3(-.129,.955*h,z),
                    VisualMath.mixRgb(ink.body(),ink.silk(),.32f+.54f*light),.91f*a);
            var rim = new PathRibbon.Edge(new Vec3(-.012,.76*h,z),ink.bank(),.47f*a);
            sections[0][i] = new PathRibbon.Section(heel,slope);
            sections[1][i] = new PathRibbon.Section(slope,curl);
            sections[2][i] = new PathRibbon.Section(curl,rim);
        }
        for (var band : sections)
            PathRibbon.emit(body,face,steps,1,0,u -> band[(int)Math.round(steps*u)]);
        var out = InkLeaf.surface(buffers);
        var eye = frame.camera().getPosition().subtract(e.b().add(center));
        var side = new Vec3(-forward.z,0,forward.x);
        double facing = side.dot(eye.normalize());
        float lip = density*(1-wash)*FxEnvelope.smooth((float)(Math.abs(facing)-.72)/.24f);
        if (lip > .002f) {
            // Roll the near end around the shoulder. A second flat cross section cuts through the midstream.
            double end = Math.copySign(.76,facing);
            InkLeaf.BREAKER.mesh(out,face,4,3,(u,v) -> {
                double x = end*(.96+.12*v-.18*(u-.5)*(u-.5));
                double h = waveHeight(time,x)*rise;
                var point = new Vec3(-.499+.498*u,h*1.2*(1-v),x*half);
                return new PathRibbon.Edge(point,VisualMath.mixRgb(ink.silk(),ink.body(),v),lip*(1-.7f*v*v));
            });
        }
        // Stretch foam across the actual curved crown, not across the camera.
        int sheets = fine ? 3 : 1;
        for (int j=0;j<sheets;j++) {
            int sheet = j;
            InkLeaf.FOAM.mesh(out,face,fine ? 6 : 8,1,(u,v) -> {
                double x = 2*(sheet+((sheet&1)==0 ? u : 1-u))/sheets-1;
                double h = waveHeight(time,x)*rise;
                var point = new Vec3(-.048-.243*v,h*(1.16-.68*v),x*half);
                float weight = density*(float)Math.min(1,(1-Math.abs(x))*6);
                return new PathRibbon.Edge(point,v == 0 ? 0xF1FDFF : ink.silk(),weight);
            });
        }
    }

    private static double waveHeight(double time, double x) {
        return .34 + .125*Math.sin(time + x*5) + .093*Math.cos(2*time - x*13) + .79*(1-x*x);
    }

    static void ward(Frame frame, BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float age, float detail) {
        var space = cue.style().descriptor().effects().get(0).space();
        float radius = ReworkWorldAmounts.hp(space.radius());
        float height = ReworkWorldAmounts.hp(space.dimensions().get("height"));
        var event = cue.event();
        int ink = cue.style().ink();
        int rim = VisualMath.mixRgb(ink,0xFFE9B7,.58f);
        if (event.phase() == Phase.SCREEN_RIPPLE) {
            // The pool reports absorption at its centre. A spent pool folds its last four plates inward.
            boolean spent = event.reason()==1;
            float p = age/cue.ticks();
            float sweep = spent ? 1-p*p : FxEnvelope.smooth(p*1.35f);
            float r = radius*sweep;
            float high = .06f + (height-.06f)*sweep;
            var wave = new Matrix4f(matrix).translate(0,high,0).rotateX(-1.5707964f);
            ring(buffers,wave,r,Math.max(0,r-.088f),1-p,rim,true);
            var surface = InkLeaf.surface(buffers);
            for (int i=0;i<4;i++) {
                var plate = new Matrix4f(wave).rotateZ(i*1.5707964f).translate(r*.75f,0,0).rotateZ(-1.5707964f)
                        .rotateX(spent ? p*1.56f : -.52f*(1-p));
                InkLeaf.VAULT.stamp(surface,plate,r*.47f,r*.42f,0xFFEDB3,rim,1-p);
            }
            return;
        }
        float alpha = Math.min(1,(cue.ticks()-age)/6);
        int bank = VisualMath.mixRgb(ink,0x151335,.5f);
        InkFields.groundArc(frame,buffers,matrix,event.b(),radius,.082f,.91f*alpha,ink,false,0,360,detail);
        InkSigil.anchors(frame,buffers,matrix,event.b(),space,radius,age,alpha,detail,ink);
        float open = FxEnvelope.smooth((age+.5f)*.19f);
        var surface = InkBrush.paper(buffers);
        // One bevel carries the upper edge at both grazing and elevated angles.
        for (int i=0; i<4; i++) {
            double a = i * Math.PI / 2;
            int slices = detail > .5f ? 14 : 7;
            PathRibbon.emit(surface,matrix,slices,1,0,u -> {
                double azimuth = a + (u - .5) * 1.16;
                var corner = new Vec3(Math.cos(azimuth)*radius,height,-Math.sin(azimuth)*radius);
                float taper = (float)(4*u*(1-u));
                return new PathRibbon.Section(
                        new PathRibbon.Edge(corner.add(-.048*taper*Math.cos(azimuth),-.083*taper,
                                .048*taper*Math.sin(azimuth)),bank,alpha*taper),
                        new PathRibbon.Edge(corner,rim,alpha*.94f*taper));
            });
        }
        var panes = InkLeaf.surface(buffers);
        var paint = InkBrush.Paint.from(ink);
        for (int i=0;i<4;i++) {
            double axis = i*Math.PI/2;
            float shine = (float)Math.pow(.5+.5*Math.cos(age*.18-axis),3);
            float lift = open*alpha;
            // A wing at the top and a shield at the foot wrap the actual cylinder, with a free band between.
            for (int j=0;j<2;j++) {
                boolean high = j==1;
                float span = high ? 1.10f : .76f;
                float extent = (high ? .26f : .39f)*height*(.95f+.05f*shine)*lift;
                InkLeaf.VAULT.mesh(panes,matrix,detail>.5f ? 7 : 4,2,(u,v) -> {
                    double a = axis + (high ? 0 : Math.PI/4) + (u-.5)*span;
                    double y = high ? height-extent*v : .02+extent*v;
                    var point = new Vec3(Math.cos(a)*radius,y,-Math.sin(a)*radius);
                    int color = VisualMath.mixRgb(paint.body(),rim,.21f+.46f*shine+.28f*v);
                    return new PathRibbon.Edge(point,color,lift*(high ? .74f : .80f));
                });
            }
        }
    }
}
