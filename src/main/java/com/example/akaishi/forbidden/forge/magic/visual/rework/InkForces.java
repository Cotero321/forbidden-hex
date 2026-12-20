package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** Short receipts around a live target. These movements never displace the entity. */
final class InkForces {
    private InkForces() {}

    static void arrows(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f face, float radius, float half, float progress,
                       float alpha, float detail, int ink, boolean down) {
        var p = Paint.from(ink);
        float unit = Math.min(1.43f, Math.min(radius * 2,half * 1.6f));
        float hit = FxEnvelope.smooth(progress * 2.7f);
        var motion = InkLeaf.motion(buffers);
        if (down) {
            float y = half + unit * (.37f - .33f * hit);
            var land = new Matrix4f(face).translate(0,y,radius);
            var press = new Matrix4f(land).translate(0,.14f * unit,0).rotateZ(1.5708f);
            InkLeaf.JET.stamp(motion,press,unit * .61f,unit * .85f,p.silk(),ink,alpha * .69f);
            if (detail > .5f) {
                var wave = new Matrix4f(land).scale(1,.24f,1);
                float ring = unit * (.55f + .93f * hit);
                InkLeaf.RUPTURE.stamp(motion,wave,ring,ring,p.silk(),p.body(),alpha * hit);
                InkLeaf.SPRAY.stamp(motion,wave,ring * 1.3f,ring * 2.13f,p.light(),p.silk(),alpha * hit);
            }
        } else {
            for (int i = 0; i < 3; i++) {
                var pull = new Matrix4f(face).rotateZ(i * 2.0944f + .28f * (1 - hit))
                        .translate(0,radius + (.39f - .32f * hit) * unit,radius * .68f).rotateZ(-1.57f);
                InkLeaf.SURGE.stamp(motion,pull,.86f * unit,.49f * unit,p.silk(),ink,alpha * .82f);
                if (detail > .5f) InkLeaf.DUST.stamp(motion,pull,1.12f * unit,.68f * unit,p.light(),ink,alpha * .7f);
            }
        }
        var pieces = InkLeaf.relief(buffers);
        if (!down) {
            float h = FxEnvelope.smooth(progress * 1.78f + .08f);
            for (int i = 0; i < 3; i++) {
                var arrow = new Matrix4f(face).rotateZ(i * 2.0944f + .31f * (1 - h))
                        .translate(0,radius + (.44f - .47f * h) * unit,radius * .84f);
                InkLeaf.GRIP.stamp(pieces,arrow,unit * (.43f - .08f * hit),unit * .59f,p.silk(),p.light(),alpha);
            }
            return;
        }
        // A single plumb weight rides the descending jet. Its small shoulders split off at impact.
        float release = FxEnvelope.smooth((progress - .33f)*2.5f);
        var weight = new Matrix4f(face).translate(0,half + (.46f - .39f*hit) * unit,radius * 1.03f);
        InkLeaf.WEIGHT.stamp(pieces,weight,unit*(.81f+.13f*hit),unit*(.69f-.21f*hit),
                p.silk(),p.body(),alpha*(1-release));
        if (detail > .5f) {
            var out = paper(buffers);
            for (int s = -1; s <= 1; s += 2) {
                var wing = new Matrix4f(weight).scale(s*unit,unit,unit);
                double x = .36 + .42*release;
                double y = .23-.15*hit-.17*release;
                cut(out,wing,alpha,p.bank(),ink,p.silk(),p.light(),
                        x+.073,y+.21,x+.081,y,x-.064,y-.16,.047);
            }
            var land = new Matrix4f(face).translate(0,half+.02f*unit,radius).scale(1,.36f,1);
            light(buffers,land,.64f*unit,alpha*hit,ink);
        }
    }

    static void push(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, float radius, float half, float progress,
                     float alpha, float detail, int ink) {
        var p = Paint.from(ink);
        float travel = 1 - (1-progress)*(1-progress);
        float r = radius * .74f + .77f * travel;
        var wave = new Matrix4f(base).translate(0,-half*.72f-.13f*travel,0).rotateX(-1.5708f);
        var sheet = InkLeaf.surface(buffers);
        // Join the two halves edge to edge. One curved pressure front, with spray only on its crests.
        for (int i = 0; i < 2; i++) {
            var lip = new Matrix4f(wave).rotateZ(i * 3.14159f + .16f * travel);
            InkLeaf.BREAKER_LIP.mesh(sheet,lip,detail > .5f ? 16 : 9,3,(u,v) -> {
                double a = Math.PI*u;
                double lift = (.63+.12*Math.sin(a*4))*(1-.64*progress);
                double d = r + .073*(1-v) - (.31-.15*travel)*v*v;
                double z = lift*(1-v);
                int pigment = v < .5f ? p.silk() : v < 1 ? ink : p.bank();
                return new PathRibbon.Edge(new Vec3(Math.cos(a)*d,Math.sin(a)*d,z),pigment,alpha);
            });
        }
        if (detail <= .5f) return;
        var spray = InkLeaf.motion(buffers);
        for (int i=0; i<3; i++) {
            var jet = new Matrix4f(wave).rotateZ(.47f+i*2.0944f+.17f*travel);
            InkLeaf.DUST.mesh(spray,jet,5,3,(u,v) -> {
                double angle = (u-.5)*1.62;
                double d = r-.16+(.25+.26*travel)*(1-v);
                double z = .048+(.58+.34*travel)*(1-v);
                // Transparent side vertices dissolve the hard edges of the dust mask.
                float a = alpha*travel*4*u*(1-u)*(1-v*v);
                return new PathRibbon.Edge(new Vec3(Math.cos(angle)*d,Math.sin(angle)*d,z),p.silk(),a);
            });
        }
    }

    static void chip(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f face, float radius, float t, float alpha, float detail, int ink) {
        var p = Paint.from(ink);
        float spread = FxEnvelope.smooth(t * 1.53f);
        float size = Math.min(1.36f,radius * 2);
        var plates = InkLeaf.relief(buffers);
        var chest = new Matrix4f(face).translate(0,.08f*size,radius*1.08f);
        float snap = 1 - FxEnvelope.smooth((t - .13f)*3.7f);
        InkLeaf.SCAR.stamp(plates,chest,size*.73f,size*.81f,p.light(),p.silk(),alpha*snap);
        for (int i = 0; i < 4; i++) {
            float side = (i & 1) == 0 ? -1 : 1;
            float drift = (.17f + (.47f + .087f*i)*spread)*size;
            var panel = new Matrix4f(chest).translate(side*drift,
                    ((i < 2 ? .17f : -.13f) + .31f*spread - .68f*t*t)*size, -.17f*spread)
                    .rotateZ(side*(.18f+t*(2.23f+i*.38f))).rotateY(.79f * (float)Math.sin(.86f*i + t*3.1f));
            float w = size*(i < 2 ? .39f : .31f);
            InkLeaf.PLATE.stamp(plates,panel,w,w*1.13f,p.silk(),p.body(),alpha);
        }
        var spray = InkLeaf.motion(buffers);
        float reach = (.61f + 1.84f*spread)*size;
        var scatter = new Matrix4f(chest).translate(0,-.47f*t*t,0).rotateZ(.41f*t);
        InkLeaf.SPRAY.stamp(spray,scatter,reach,.77f*reach,p.light(),p.silk(),alpha);
        if (detail > .5f) InkLeaf.FLARE.stamp(spray,chest,size*.82f,size*.74f,p.light(),p.body(),snap*alpha);
    }

    /** Separate ribs close from the sides. Leave the face and the space between ribs open. */
    static void seal(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, float radius, float half, float t,
                     float alpha, float detail, int ink) {
        var p = Paint.from(ink);
        float lock = FxEnvelope.smooth(t * 2.32f);
        float loose = FxEnvelope.smooth((t - .62f) / .38f);
        float r = radius * (1.69f - .57f * lock + .18f * loose);
        float size = Math.min(1.36f,Math.min(radius * 2, half * 1.49f));
        var plates = InkLeaf.relief(buffers);
        for (int i = 0; i < 4; i++) {
            var rib = new Matrix4f(base).rotateY(i * 1.5708f + .62f * (1 - lock));
            for (int s = -1; s <= 1; s += 2) {
                var arm = new Matrix4f(rib).scale(1,s,1);
                InkLeaf.WISP.mesh(plates,arm,2,detail > .5f ? 8 : 5,(u,v) -> {
                    double h = 1 - v;
                    double a = .44 * h * (1 - lock) + h*h*.47 + (u - .5) * .96;
                    double y = half * (.068 * (1 - lock) + .91*h*(1-loose));
                    double span = r * (1.16 - .41*h*h);
                    var point = new Vec3(span*Math.sin(a),y,span*Math.cos(a));
                    return new PathRibbon.Edge(point,v > .5f ? p.body() : p.silk(),alpha);
                });
            }
            var latch = new Matrix4f(rib).translate(0,0,r*1.19f);
            InkLeaf.LOCK.stamp(plates,latch,size * .62f,size * (.48f + .26f * lock),p.light(),p.body(),alpha * lock);
        }
        if (detail > .5f) {
            var inkMist = InkLeaf.motion(buffers);
            for (int i = 0; i < 4; i++) {
                var hinge = new Matrix4f(base).rotateY(i * 1.5708f).translate(0,0,r * 1.21f);
                InkLeaf.FLARE.stamp(inkMist,hinge,size * .53f,size * .75f,p.light(),p.silk(),
                        alpha * lock * (1 - FxEnvelope.smooth((t - .33f) * 4)));
            }
        }
    }

    static void mark(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f pose, float r, float alpha, int ink) {
        var p = Paint.from(ink);
        InkLeaf.BEACON.stamp(InkLeaf.relief(buffers),pose,r*2.37f,r*2.52f,p.light(),p.body(),alpha);
        glint(paper(buffers),pose,0,0,r*.56f,alpha,p);
    }
}
