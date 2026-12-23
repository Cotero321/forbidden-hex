package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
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

    static boolean paint(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, Vec3 origin, float age, float detail) {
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
            float inner = space.footprint() == Footprint.RING
                    ? ReworkWorldAmounts.hp(space.dimensions().get("innerRadius")) : 0;
            InkSigil.countdown(frame,buffers,matrix,origin,r,inner,p,detail,rgb);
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
            boolean ue5 = ReworkFxDirector.hasAsset(ReworkFxDirector.FX_VORTEX_TEMPEST);
            float rimAlpha = ue5 ? alpha * .58f : alpha;
            InkFields.groundArc(frame,buffers,matrix,origin,radius,.056f,rimAlpha*.8f,rgb,false,elapsed*7,310,detail);
            InkSigil.anchors(frame,buffers,matrix,origin,space,radius,elapsed,rimAlpha,detail,rgb);
            if (!ue5) {
                spiral(buffers,matrix,frame.camera().getPosition().subtract(origin),elapsed,radius,
                        ReworkWorldAmounts.hp(space.dimensions().get("height")),rgb,alpha,detail);
            }
            return true;
        }
        if (space.footprint() == Footprint.RISE && e.targetId() == ReworkCastFx.FIELD_GEOMETRY) {
            float height = Math.min((float)(e.a().y-e.b().y),ReworkWorldAmounts.hp(space.dimensions().get("height")));
            if (height <= .05f || e.a().subtract(e.b()).horizontalDistanceSqr() > 1e-6) return true;
            float reach = .04f + (height-.04f)*FxEnvelope.smooth(Math.min(1,p*1.65f));
            float alpha = 1 - FxEnvelope.smooth((p-.54f)/.46f);
            int rgb = tint(cue.style(),WordKey.RISE);
            if (ReworkFxDirector.hasAsset(ReworkFxDirector.FX_VORTEX_TEMPEST)) {
                var paint = InkBrush.Paint.from(rgb);
                var out = InkBrush.paper(buffers);
                var top = new Matrix4f(matrix).translate(0, reach, 0).rotateX(-1.5708f);
                InkBrush.arc(out, top, 16, .46f, .042f, 0, Math.PI * 2, paint, alpha * .56f);
                var foot = new Matrix4f(matrix).translate(0, .03f, 0).rotateX(-1.5708f);
                InkBrush.arc(out, foot, 16, .48f, .042f, 0, Math.PI * 2, paint, alpha * .48f);
            } else {
                lift(buffers,matrix,frame.camera().getPosition().subtract(origin),reach,p,rgb,alpha,detail);
            }
            return true;
        }
        if (d.delivery().equals(WordKey.PLACE.label()) && !ward(d) && !d.singleTarget()
                && (space.footprint()==Footprint.RING || space.footprint()==Footprint.VOLUME)) {
            float radius = ReworkWorldAmounts.hp(space.radius());
            float alpha = (ReworkFxDirector.hasAsset(ReworkFxDirector.FX_FIELD_SANCTUM) ? .62f : .94f) * (1-p*p);
            InkFields.groundArc(frame,buffers,matrix,origin,radius,.050f,alpha,cue.style().ink(),true,35*p,360,detail);
            InkSigil.anchors(frame,buffers,matrix,origin,space,radius,age,alpha,detail,cue.style().ink());
            if (space.footprint()==Footprint.RING) {
                float inner = ReworkWorldAmounts.hp(space.dimensions().get("innerRadius"));
                InkFields.groundArc(frame,buffers,matrix,origin,inner+.044f,.044f,alpha,cue.style().ink(),true,-35*p,360,detail);
            }
        }
        return false;
    }

    /** A lifted cup, followed by three asynchronous petals. The receipt already limits the ceiling. */
    private static void lift(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, Vec3 eye, float reach, float t, int rgb,
                             float alpha, float detail) {
        var sight = new Vec3(eye.x,0,eye.z).normalize();
        var p = InkBrush.Paint.from(rgb);
        float open = FxEnvelope.smooth(t*4.7f);
        float recoil = FxEnvelope.smooth((t-.51f)*2.41f);
        float spread = .29f+.18f*open;
        float height = reach-.025f;
        // A short surge at the foot opens first. Keep the central column and face readable.
        var ink = InkLeaf.motion(buffers);
        var lip = new Matrix4f(base).translate(0,.024f,0).rotateX(-1.5708f).rotateZ(1.9f*t);
        float size = spread*2;
        InkLeaf.RUPTURE.stamp(ink,lip,size,size,p.silk(),p.body(),alpha*(1-recoil));
        if (detail > .5f) {
            InkLeaf.FLARE.stamp(ink,lip,size*.86f,size*.96f,p.light(),rgb,alpha*(1-open));
        }
        if (height < .06f) return;
        var plates = InkLeaf.surface(buffers);
        for (int i=0; i<3; i++) {
            double turn = i*2.0944+t*1.86;
            double shoulder = 1-(.12 + .064*i)*open*(1-recoil);
            // The enclosing face is narrow at the heel and folds open along its outer edge.
            InkLeaf.PLUNGE.mesh(plates,base,detail > .5f ? 6 : 4,4,(u,v) -> {
                double h = recoil*.77 + v*(1-recoil*.77);
                double a = turn + .76*h + (u-.5)*(1.26+.91*h);
                double r = spread*(.68+.29*h-.19*Math.sin(v*Math.PI)+.14*Math.abs(u-.5));
                double y = .022 + height*h*shoulder;
                float light = helixFlash(v,t*10);
                int dye = VisualMath.mixRgb(p.body(),p.silk(),Math.min(1,.19f+.48f*light+.33f*v));
                return new PathRibbon.Edge(new Vec3(r*Math.cos(a),y,r*Math.sin(a)),dye,
                        alpha*frontOpacity(sight,a));
            });
            // A second turn lifts the crown. Its tips fold back in after the upward surge.
            InkLeaf.SPLASH.mesh(plates,base,detail > .5f ? 5 : 3,3,(u,v) -> {
                double a = turn + .75 + 2.11*(u-.5) + .38*v;
                double r = spread*(.98-.52*v-.19*recoil);
                double h = 1-v*(.28+.39*(1-open)+.21*recoil);
                double y = .022 + height*h;
                int dye = v < .3f ? p.light() : v < .66f ? p.silk() : rgb;
                return new PathRibbon.Edge(new Vec3(r*Math.cos(a),y,r*Math.sin(a)),dye,
                        alpha*frontOpacity(sight,a));
            });
        }
        if (detail <= .5f) return;
        // Separate chips lift in the wake, never higher than the paid top or past its deadline.
        var brush = InkBrush.paper(buffers);
        for (int i=0;i<5;i++) {
            float seed = (i*7 % 11)/11f;
            float f = (t - .19f*seed)/(.61f+.12f*seed);
            if (f<=0 || f>=1) continue;
            double a = i*2.4+f*.82;
            float r = .29f+.126f*seed;
            float y = .021f+height*f;
            var shard = new Matrix4f(base).rotateY((float)-a).translate(r,y,0).rotateY(1.5708f).rotateZ(1.34f);
            float w = Math.min(.24f,Math.min(y-.02f,reach-y));
            InkBrush.gem(brush,shard,0,0,w,w*.29f,p.body(),p.light(),alpha*(float)Math.sin(Math.PI*f));
        }
    }

    /** A spiral pulls the skirts inward and lifts them. No sheet spans the whole cylinder. */
    private static void spiral(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 eye, float elapsed, float radius,
                               float height, int rgb, float alpha, float detail) {
        Vec3 sight = new Vec3(eye.x, 0, eye.z).normalize();
        boolean fine = detail > .5f;
        int count = fine ? 3 : 2;
        var paint = InkBrush.Paint.from(rgb);
        double twist = 5.17;
        double rotation = elapsed*.12;
        var body = InkBrush.paper(buffers);
        for (int i = 0; i < count; i++) {
            double start = Math.PI * 2 * i / count + rotation;
            // The same ridge carries the silhouette as the outer membrane lifts away.
            PathRibbon.emit(body,matrix,fine ? 24 : 12,1,0,t -> {
                double a = start - t*twist;
                double r = helixRadius(radius,start,t);
                double y = .025+(height-.05)*t;
                var radial = new Vec3(Math.cos(a),0,Math.sin(a));
                var point = radial.scale(r).add(0,y,0);
                double taper = Math.sin(Math.PI*t);
                var across = radial.scale(-.16).add(0,-.24,0).scale(taper*taper);
                float weight = alpha*(float)Math.sqrt(Math.max(0,taper))*frontOpacity(sight,a);
                int edge = VisualMath.mixRgb(paint.silk(),paint.light(),helixFlash(t,elapsed));
                return new PathRibbon.Section(new PathRibbon.Edge(point,edge,weight),
                        new PathRibbon.Edge(point.add(across),paint.bank(),weight));
            });
            if (!fine) continue;
            for (int j = 0; j < 2; j++) {
                float t = (elapsed*.032f + j*.5f + i*.079f) % 1;
                float a = (float)(start-t*twist);
                float r = radius*(.88f-.64f*t);
                var leaf = new Matrix4f(matrix).rotateY(-a).translate(r,.17f+(height-.38f)*t,0)
                        .rotateY(1.5708f).rotateZ(.56f+t*.72f);
                float life = alpha*(float)Math.sin(Math.PI*t)*frontOpacity(sight,a);
                InkBrush.cut(body,leaf,life,paint.bank(),rgb,paint.silk(),paint.light(),
                        -.24,-.05,.03,.06,.27,.03,.096);
            }
        }
        var membrane = InkLeaf.motion(buffers);
        for (int i=0; i<count; i++) {
            double start = Math.PI*2*i/count+rotation;
            // A low skirt rolls inward from the circumference. Stagger the pickup at each arm.
            InkLeaf.SURGE.mesh(membrane,matrix,fine ? 9 : 6,2,(u,v) -> {
                double a = start+.46-u*1.78-.26*v;
                double r = radius*(.94-u*.47-.21*v);
                double y = .045+(.8-.56*v)*u*u;
                float w = frontOpacity(sight,a)*alpha*(.74f-.16f*v);
                int color = v == 0 ? paint.silk() : rgb;
                return new PathRibbon.Edge(new Vec3(r*Math.cos(a),y,r*Math.sin(a)),color,w);
            });
        }
        var surface = InkLeaf.surface(buffers);
        for (int i=0; i<count; i++) {
            double start = Math.PI*2*i/count+rotation;
            // One uninterrupted lift. As the ridge turns away, its underside rolls inward
            // and lags behind. A staggered shoulder keeps the three silhouettes distinct.
            double delay = i*1.91+.37*elapsed;
            InkLeaf.EDDY.mesh(surface,matrix,fine ? 24 : 12,3,(u,v) -> {
                double t = u;
                double a = start-t*twist;
                double taper = Math.sin(Math.PI*t);
                double offset = .5+.5*Math.cos(11*t-delay);
                float flash = helixFlash(t,elapsed);
                double width = taper * (.7+.44*offset+.18*flash);
                double fold = width*(.49-v);
                double turn = a + taper*(.35*v*v-.11);
                double y = .025+(height-.05)*t+fold;
                double r = helixRadius(radius,start,t)+.11*fold-.31*width*v*v;
                int tint = VisualMath.mixRgb(rgb,paint.light(),flash*.77f);
                int tone = v > .5f ? VisualMath.mixRgb(tint,paint.bank(),.46f*v)
                        : VisualMath.mixRgb(tint,paint.silk(),.75f*(1-2*v));
                float weight = alpha*(float)Math.sqrt(Math.max(0,taper))*frontOpacity(sight,turn);
                return new PathRibbon.Edge(new Vec3(r*Math.cos(turn),y,r*Math.sin(turn)),tone,weight);
            });
        }
    }

    private static float frontOpacity(Vec3 sight, double angle) {
        double towardEye = sight.x*Math.cos(angle) + sight.z*Math.sin(angle);
        return 1 - .68f * FxEnvelope.smooth((float)((towardEye - .48) / .48));
    }

    private static double helixRadius(float radius, double start, double t) {
        return radius * (.96 - .56*t + .033*Math.sin(start+12*t));
    }

    private static float helixFlash(double t, float elapsed) {
        return (float)Math.pow(.5 + .5 * Math.cos(11 * t - elapsed * .52), 4);
    }

    /** A is an orientation witness on the initial pulse. Only TRACE advances the leading edge. */
    private static void crest(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float age, float detail) {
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
        float fade = 1-FxEnvelope.smooth((age-1)/(cue.ticks()-1));
        float rise = (1-.87f*wash)*(.26f+.74f*fade);
        // The prior receipt carries the crest through the first third of the new step.
        float weight = moving ? FxEnvelope.smooth(age*3) : 1;
        float density = fade*weight*(1-.53f*handoff);
        if (density < .012f) return;
        boolean fine = detail > .5f;
        // Do not flatten the entire old sheet onto the ground every step. As the next
        // crest takes over, leave only two asymmetric patches of swept, receding foam.
        if (age > 1.12f) {
            var sheet = InkLeaf.surface(buffers);
            for (int i=0; i<2; i++) {
                int side = i==0 ? -1 : 1;
                double offset = .39+.11*Math.sin(time*2+side);
                InkLeaf.FOAM.mesh(sheet,face,fine ? 7 : 4,2,(u,v)-> {
                    double x = side*offset+(u-.5)*.91;
                    double billow = Math.sin(Math.PI*u);
                    double width = (.14+.23*billow)*(.56+.44*wash);
                    double trail = -.062-.053*Math.sin(time+11*x)-width*v;
                    double y = (.024+.13*billow)*(1-v)*(.62+.38*Math.cos(12*x+time));
                    return new PathRibbon.Edge(new Vec3(trail,y,x*half),
                            v < .5 ? ink.silk() : ink.body(),fade*handoff*(.91f-.62f*v));
                });
            }
            density *= 1-FxEnvelope.smooth((age-1.12f)/.63f);
            if (density < .012f) return;
        }
        float bodyAlpha = density;
        int steps = fine ? 20 : 10;
        var body = InkBrush.paper(buffers);
        var sections = new PathRibbon.Section[4][steps+1];
        for (int i=0; i<=steps; i++) {
            double x = 2d*i/steps-1;
            double h = waveHeight(time,x)*rise;
            double z = x*half;
            float light = (float)(.5+.5*Math.cos(time+x*12));
            float a = density*(float)Math.min(1,(1-Math.abs(x))*5);
            // The heel, curl and hollow front share vertices, and stay within the rear half-block.
            double roll = .5 + .5*Math.cos(time*2+12*x);
            double foot = Math.min(1,(1-Math.abs(x))*3);
            var heel = new PathRibbon.Edge(new Vec3(-.32-(.09+.085*roll)*foot,.008,z),ink.bank(),.12f*a);
            var slope = new PathRibbon.Edge(new Vec3(-.295-.056*roll,.74*h,z),ink.body(),.86f*a);
            var curl = new PathRibbon.Edge(new Vec3(-.194,.983*h,z),
                    VisualMath.mixRgb(ink.body(),ink.silk(),.32f+.54f*light),.98f*a);
            var foam = new PathRibbon.Edge(new Vec3(-.026,.91*h,z),ink.silk(),.79f*a);
            var rim = new PathRibbon.Edge(new Vec3(-.084,.713*h,z),ink.bank(),.59f*a);
            sections[0][i] = new PathRibbon.Section(heel,slope);
            sections[1][i] = new PathRibbon.Section(slope,curl);
            sections[2][i] = new PathRibbon.Section(curl,foam);
            sections[3][i] = new PathRibbon.Section(foam,rim);
        }
        for (var band : sections)
            PathRibbon.emit(body,face,steps,1,0,u -> band[(int)Math.round(steps*u)]);
        var out = InkLeaf.surface(buffers);
        var eye = frame.camera().getPosition().subtract(e.b().add(center));
        var side = new Vec3(-forward.z,0,forward.x);
        double facing = side.dot(eye.normalize());
        float lip = density*(1-wash)*FxEnvelope.smooth((float)(Math.abs(facing)-.42)/.49f);
        if (lip > .002f) {
            // Shape the near end of the cross-section into a crest with a hollow mouth.
            double end = Math.copySign(.79,facing);
            InkLeaf.BREAKER.mesh(out,face,5,3,(u,v) -> {
                double x = end*(.96+.12*v-.18*(u-.5)*(u-.5));
                double h = waveHeight(time,x)*rise;
                var point = new Vec3(-.499+.498*u,h*1.37*(1-v),x*half);
                return new PathRibbon.Edge(point,VisualMath.mixRgb(ink.silk(),ink.body(),v),lip*(1-.42f*v*v));
            });
        }
        // Turn the sheet over the lip. The irregular fold is tied to the water's world clock,
        // so a new step replaces its predecessor without a fresh random pattern.
        InkLeaf.BREAKER_LIP.mesh(out,face,steps,3,(u,v) -> {
            double x = 2*u-1;
            double h = waveHeight(time,x)*rise;
            double a = -1.23+3.65*v;
            var point = new Vec3(-.236+.224*Math.cos(a),h*(.82-.35*Math.sin(a)),x*half);
            int color = v < .5f ? ink.light() : ink.silk();
            float w = bodyAlpha*(float)Math.min(1,(1-Math.abs(x))*6);
            return new PathRibbon.Edge(point,color,w*(1-.37f*v));
        });
        if (!fine || age >= 2) return;
        var froth = InkLeaf.motion(buffers);
        // A few loose crests lead the darker water. Each has a different phase and breadth.
        for (int i=0; i<3; i++) {
            int j = i;
            double pulse = .5+.5*Math.cos(time*2+i*2.1);
            InkLeaf.SPRAY.mesh(froth,face,4,2,(u,v) -> {
                double x = (j-1)*.53+(u-.5)*.76;
                double h = waveHeight(time,x)*rise;
                double y = h*(1.05+.2*pulse-.44*v)+(.143+.22*pulse)*(1-v)*(1-wash);
                var pos = new Vec3(-.026-.39*v,Math.min(1.96,y),x*half);
                return new PathRibbon.Edge(pos,v<.5 ? ink.light() : ink.silk(),bodyAlpha*(1-wash));
            });
        }
    }

    private static double waveHeight(double time, double x) {
        return .34 + .125*Math.sin(time + x*5) + .093*Math.cos(2*time - x*13) + .79*(1-x*x);
    }

    static void ward(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float age, float detail) {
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
