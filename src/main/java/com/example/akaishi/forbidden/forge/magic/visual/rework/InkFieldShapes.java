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
            InkSigil.anchors(frame,buffers,matrix,origin,r,age,1-.22f*p*p,detail,rgb);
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
                crest(buffers, matrix, cue, age, detail);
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
            InkSigil.anchors(frame,buffers,matrix,origin,radius,elapsed,alpha,detail,rgb);
            spiral(buffers,matrix,elapsed,radius,ReworkWorldAmounts.hp(space.dimensions().get("height")),
                    rgb,alpha,detail,false);
            return true;
        }
        if (space.footprint() == Footprint.RISE && e.targetId() == ReworkCastFx.FIELD_GEOMETRY) {
            float height = Math.min((float)(e.a().y-e.b().y),ReworkWorldAmounts.hp(space.dimensions().get("height")));
            if (height <= .05f || e.a().subtract(e.b()).horizontalDistanceSqr() > 1e-6) return true;
            float reach = .04f + (height-.04f)*FxEnvelope.smooth(Math.min(1,p*1.65f));
            float alpha = 1 - FxEnvelope.smooth((p-.54f)/.46f);
            int rgb = tint(cue.style(),WordKey.RISE);
            spiral(buffers,matrix,age,.5f,reach,rgb,alpha,detail,true);
            if (reach > .16f) risingLeaves(buffers,matrix,reach,p,alpha,rgb,detail);
            var cap = new Matrix4f(matrix).translate(0,reach-.022f,0).rotateX(-1.5707964f);
            var out = InkBrush.paper(buffers);
            var edge = InkBrush.Paint.from(rgb);
            for (int i=0;i<3;i++) {
                var petal = new Matrix4f(cap).rotateZ(age*.1745f+i*2.0944f);
                InkBrush.crescent(out,petal,11,.434f,.063f,.15,1.78,edge.bank(),edge.silk(),alpha);
                InkBrush.curve(out,petal,9,edge.body(),edge.light(),alpha,.037,
                        .07,0,.36,.05,.22,.27,.12,.39);
                if (detail>.5f) InkBrush.glint(out,petal,.38f,.055f,.096f,alpha,edge);
            }
            return true;
        }
        if (d.delivery().equals(WordKey.PLACE.label()) && !ward(d) && !d.singleTarget()
                && (space.footprint()==Footprint.RING || space.footprint()==Footprint.VOLUME)) {
            float radius = ReworkWorldAmounts.hp(space.radius());
            float alpha = .68f * (1-p*p);
            InkFields.groundArc(frame,buffers,matrix,origin,radius,.054f,alpha,cue.style().ink(),true,35*p,360,detail);
            InkSigil.anchors(frame,buffers,matrix,origin,radius,age,alpha,detail,cue.style().ink());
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
        int count = detail>.5f ? 9 : 4;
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
                var width = side.scale(.069*Math.sin(Math.PI*u));
                return new PathRibbon.Section(new PathRibbon.Edge(pos.add(width),edge,k*(float)(1-u)),
                        new PathRibbon.Edge(pos.subtract(width),rgb,.71f*k));
            });
        }
    }

    private static void spiral(BufferSource buffers, Matrix4f matrix, float elapsed, float radius, float height,
                               int rgb, float alpha, float detail, boolean rise) {
        int count = detail > .5f ? 3 : 2;
        int edge = VisualMath.mixRgb(rgb,0xFFF3D7,.65f);
        int bank = VisualMath.mixRgb(rgb,0x101834,.62f);
        var buffer = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
        for (int i=0; i<count; i++) {
            double angle = Math.PI*2*i/count + elapsed*(rise ? .15 : .12);
            PathRibbon.emit(buffer,matrix,detail > .5f ? 24 : 12,1,1,t -> {
                double a = angle - t*(rise ? 2.25 : 5.4);
                double r = radius*(rise ? .87 : .96-.56*t+.033*Math.sin(angle+12*t));
                double y = .015 + Math.max(0,height-.04)*t;
                var radial = new Vec3(Math.cos(a),0,Math.sin(a));
                var point = radial.scale(r).add(0,y,0);
                float taper = (float)Math.sin(Math.PI*t);
                // Give the column a tangential face. A purely radial strip vanishes when seen head-on.
                Vec3 across = rise ? new Vec3(-radial.z,0,radial.x).scale(.205)
                        : radial.scale(-.088).add(0,-.174,0);
                float glint = (float)Math.pow(.5+.5*Math.cos(11*t-elapsed*.52),4);
                float weight = alpha*(float)Math.sqrt(Math.max(0,taper));
                return new PathRibbon.Section(new PathRibbon.Edge(point,VisualMath.mixRgb(rgb,edge,.35f+.65f*glint),weight),
                        new PathRibbon.Edge(point.add(across.scale(taper)),bank,weight*(.73f+.22f*glint)));
            });
            if (detail <= .5f) continue;
            // A glancing thread runs beside each dark ribbon. Staggered fragments climb with it.
            var paint = InkBrush.Paint.from(rgb);
            PathRibbon.emit(buffer, matrix, 21, 1, 1, t -> {
                double a = angle - t*(rise ? 2.25 : 5.4);
                double r = radius*(rise ? .87 : .96-.56*t+.033*Math.sin(angle+12*t));
                double y = .015 + Math.max(0,height-.04)*t;
                var radial = new Vec3(Math.cos(a),0,Math.sin(a));
                var side = rise ? new Vec3(-radial.z,0,radial.x) : radial.scale(-.51).add(0,-1,0);
                var point = radial.scale(r).add(0,y,0);
                double taper = Math.sin(t*Math.PI);
                double pulse = .6+.4*Math.cos(t*11-elapsed*.52);
                return InkBrush.stroke(point.add(side.scale((.061+.045*pulse)*taper)),
                        side.scale(.031*taper),paint.silk(),paint.light(),alpha*(float)(.6+.4*pulse));
            });
            if (!rise) for (int j = 0; j < 4; j++) {
                float t = (elapsed*.032f+j*.25f+i*.062f)%1;
                float a = (float)angle - t*5.4f;
                float r = radius*(.88f-.61f*t);
                var leaf = new Matrix4f(matrix).rotateY(-a).translate(r,.15f+(height-.38f)*t,0)
                        .rotateY(1.5708f).rotateZ(1.27f+.9f*t);
                float life = alpha*(float)Math.sin(Math.PI*t);
                InkBrush.gem(buffer,leaf,0,0,.163f,.039f,paint.body(),paint.light(),life);
                InkBrush.gem(buffer,leaf,-.17f,-.04f,.072f,.016f,paint.body(),paint.silk(),life);
            }
        }
    }

    /** Travel along one confirmed step. Old steps shrink to low foam, without extrapolating through a wall. */
    private static void crest(BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float age, float detail) {
        var e = cue.event();
        var delta = e.b().subtract(e.a());
        if (delta.horizontalDistanceSqr() < 1e-8) return;
        var side = new Vec3(-delta.z,0,delta.x).normalize();
        var center = e.phase() == Phase.TRACE ? delta.scale(Math.min(1,age)-1) : Vec3.ZERO;
        double half = ReworkWorldAmounts.hp(cue.style().descriptor().effects().get(0).space().radius());
        int rgb = tint(cue.style(),WordKey.WAVE);
        int edge = VisualMath.mixRgb(rgb,0xE1FBFF,.72f);
        float alpha = 1 - FxEnvelope.smooth((age-1)/(cue.ticks()-1));
        double time = (e.worldTick()%3600 + age)*Math.PI/9;
        double curl = Math.min(.14,delta.horizontalDistance());
        var back = new Vec3(delta.x,0,delta.z).normalize().scale(-curl);
        int bank = VisualMath.mixRgb(rgb,0x111630,.48f);
        var buffer = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE,EnergyGeometry.WHITE));
        int layers = detail>.5f ? 2 : 1;
        for (int i=0;i<layers;i++) {
            boolean lip = i==1;
            PathRibbon.emit(buffer,matrix,detail>.5f?24:12,1,1,t -> {
                double x = 2*t-1;
                double h = (.28 + .15*Math.sin(time + x*5) + .49*(1-x*x))*alpha;
                var base = center.add(side.scale(half*x)).add(0,.045,0);
                float fade = Math.min(1,(float)(1-Math.abs(x))*6)*alpha;
                var crest = base.add(back.scale(.72)).add(0,h,0);
                if (lip) {
                    var roll = base.add(0,h*.86,0);
                    return new PathRibbon.Section(new PathRibbon.Edge(crest,edge,fade),
                            new PathRibbon.Edge(roll,rgb,fade*.6f));
                }
                return new PathRibbon.Section(new PathRibbon.Edge(base,bank,fade*.22f),
                        new PathRibbon.Edge(crest,layers==1 ? edge : rgb,fade*.84f));
            });
        }
        if (detail <= .5f || age >= 1.55f) return;
        // Droplets fold backward, entirely behind the last reported front.
        var paint = InkBrush.Paint.from(rgb);
        var along = delta.normalize();
        for (int i = 0; i < 9; i++) {
            double x = -.86+i*.215;
            double h = (.28 + .15*Math.sin(time+x*5) + .49*(1-x*x))*alpha;
            var at = center.add(side.scale(half*x)).add(back.scale(.79)).add(0,h+.042,0);
            var lip = new Matrix4f(matrix).translate((float)at.x,(float)at.y,(float)at.z);
            var sprig = InkBrush.plane(lip,along.scale(-1),new Vec3(0,1,0));
            float size = Math.min((float)delta.horizontalDistance(),.37f)*(.56f+.37f*(float)Math.sin(time+i*2.17));
            sprig.scale(size);
            InkBrush.curve(buffer,sprig,8,paint.body(),paint.light(),alpha,.116,
                    0,0,.11,.96,.68,.93,.79,.28);
            InkBrush.gem(buffer,sprig,.64f,1.13f,.09f,.153f,paint.body(),paint.silk(),alpha);
        }
    }

    static void ward(Frame frame, BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float age, float detail) {
        var space = cue.style().descriptor().effects().get(0).space();
        float radius = ReworkWorldAmounts.hp(space.radius());
        float height = ReworkWorldAmounts.hp(space.dimensions().get("height"));
        var event = cue.event();
        int ink = cue.style().ink();
        int rim = VisualMath.mixRgb(ink,0xFFE9B7,.58f);
        if (event.phase() == Phase.SCREEN_RIPPLE) {
            float p = age/cue.ticks();
            float r = radius*(event.reason()==1 ? 1-p*p : FxEnvelope.smooth(p));
            var wave = new Matrix4f(matrix).translate(0,.06f+height*p,0).rotateX(-1.5707964f);
            ring(buffers,wave,r,Math.max(0,r-.088f),1-p,rim,true);
            return;
        }
        float alpha = Math.min(1,(cue.ticks()-age)/6);
        int bank = VisualMath.mixRgb(ink,0x151335,.5f);
        InkFields.groundArc(frame,buffers,matrix,event.b(),radius,.082f,.91f*alpha,ink,false,0,360,detail);
        InkSigil.anchors(frame,buffers,matrix,event.b(),radius,age,alpha,detail,ink);
        double lift = .42 + .045*Math.sin(age*.15);
        var surface = InkBrush.paper(buffers);
        // A short vertical return under the rim remains readable against sky at grazing angles.
        // The two faces meet at the server's radius and height.
        var top = new Matrix4f(matrix).translate(0,height,0).rotateX(-1.5707964f);
        for (int i=0; i<4; i++) {
            double a = i * Math.PI / 2;
            int slices = detail > .5f ? 14 : 7;
            PathRibbon.emit(surface,matrix,slices,1,0,u -> {
                double azimuth = a + (u - .5) * 1.16;
                var corner = new Vec3(Math.cos(azimuth)*radius,height,-Math.sin(azimuth)*radius);
                float taper = (float)(4*u*(1-u));
                return new PathRibbon.Section(
                        new PathRibbon.Edge(corner.add(0,-.078*taper,0),bank,alpha*taper),
                        new PathRibbon.Edge(corner,rim,alpha*.94f*taper));
            });
            InkBrush.crescent(surface,top,slices,radius-.034f,.033f,a-.58,1.16,bank,ink,alpha);
            if (detail <= .5f) continue;
            // Four shield crests touch only the perimeter, leaving targets in the centre readable.
            PathRibbon.emit(surface,matrix,12,1,0,u -> {
                double x = u*2-1;
                double azimuth = a + x*.28;
                var anchor = new Vec3(Math.cos(azimuth)*radius,0,-Math.sin(azimuth)*radius);
                double point = 1-Math.abs(x);
                float opacity = alpha*(float)Math.min(1,point*4);
                return new PathRibbon.Section(
                        new PathRibbon.Edge(anchor.add(0,lift-.31*point,0),bank,opacity*.92f),
                        new PathRibbon.Edge(anchor.add(0,lift+.15*point,0),rim,opacity*.5f));
            });
        }
        if (detail <= .5f) return;
        for (int i=0; i<4; i++) {
            double a = i * Math.PI / 2;
            var pillar = new Matrix4f(matrix).translate((float)Math.cos(a)*radius,.05f,-(float)Math.sin(a)*radius);
            ribbon(buffers,pillar,new Vec3(0,height-.05,0),frame.camera().getPosition().subtract(event.b())
                    .add(-Math.cos(a)*radius,-.05,Math.sin(a)*radius),ink,alpha*.72f,.046f,true);
        }
    }
}
