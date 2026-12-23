package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.visual.WardVisualEvent;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** The four open shields belong to the ward owner. Only an absorption receipt lights a face. */
public final class InkWard {
    private static final Paint JADE = new Paint(0x102E43, 0x278F89, 0x9DECDC, 0xFFE8A8);
    private static final float QUARTER = (float)(Math.PI * .5);

    private InkWard() {}

    /** The caller has already applied the interpolated body anchor and the world view. */
    public static void guard(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, float width, float height, float age,
                             float remaining, float capacity, float detail) {
        float enter = FxEnvelope.smooth(age / 5);
        float leave = FxEnvelope.smooth(remaining / 8);
        float alpha = enter * leave * (.42f + .58f * capacity);
        if (alpha <= .001f) return;
        boolean fine = detail > .5f;
        float beat = (float)Math.sin(age * .18f);
        float open = 1 - FxEnvelope.smooth((age - 4) / 6);
        float radius = width * .5f + .25f + .105f * open - .13f * (1 - leave);
        float h = Math.min(.45f, height * .215f);
        float w = Math.min(.36f, radius * .49f);
        // Slow drift leaves the face, shoulders and the spaces between the shields open.
        var axis = new Matrix4f(base).rotateY(.43f + age * .013f - (1 - enter) * .67f);
        var crests = InkLeaf.relief(buffers);
        for (int i = 0; i < 4; i++) {
            var shield = face(axis,i,beat,h,radius,enter,leave,open).scale(w,h,w);
            // A spine and two receding wings keep the plate visible in profile.
            InkLeaf.GUARD.mesh(crests,shield,4,fine ? 4 : 2,(u,v) -> {
                double x = (u-.5)*2.26, y = (1-2*v)*1.13;
                double z = .43 - Math.abs(x)*.54 - .24*y*y;
                int color = v < .45f ? JADE.silk() : JADE.body();
                return new PathRibbon.Edge(new Vec3(x,y,z),color,alpha);
            });
        }
        var out = paper(buffers);
        for (int i = 0; i < 4; i++) {
            var shield = face(axis,i,beat,h,radius,enter,leave,open).scale(w,h,w);
            var spine = shield.translate(0,.085f,.44f);
            float flash = Math.max(0,(float)Math.cos(.22f*age-i*QUARTER));
            gem(out,spine,0,0,.137f,.29f,JADE.body(),JADE.light(),alpha);
            if (fine) glint(out,spine,0,.04f,.43f,alpha*(open+(1-open)*flash*flash),JADE);
        }
        var seam = new Matrix4f(axis).rotateZ(.13f + .051f*beat).rotateX(-QUARTER);
        for (int i = 0; i < 4; i++) {
            double start = i*QUARTER+.38;
            arc(out,seam,fine ? 6 : 4,radius,.061f,start,.81,JADE,alpha*.72f);
        }
    }

    private static Matrix4f face(Matrix4f axis, int i, float beat, float h, float radius,
                                 float enter, float leave, float open) {
        float sway = (i%2 == 0 ? 1 : -1) * beat;
        return new Matrix4f(axis).rotateY(i*QUARTER)
                .translate(0,h*(sway*.12f-.57f*(1-enter)-.45f*(1-leave)),radius)
                .rotateX(-.19f + open*.31f);
    }

    /** Tangent to the reported surface. The shallow folds stay legible when viewed edge-on. */
    public static void absorb(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f face, float age, float absorbed, float detail) {
        float release = FxEnvelope.smooth(age / 4);
        float fade = 1 - FxEnvelope.smooth((age - 2) / (WardVisualEvent.HIT_TICKS - 2));
        float radius = (.17f + release * .25f + age * .009f) * (.8f + .35f * absorbed);
        var plane = new Matrix4f(face).translate(0, 0, .018f).rotateZ(.15f + release * .39f).scale(radius);
        if (ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BARRIER_RIPPLE)) {
            arc(paper(buffers), plane, 12, 1.15f, .16f, 0, Math.PI * 2, JADE, fade * .45f);
            return;
        }
        boolean fine = detail > .5f;
        var shields = InkLeaf.relief(buffers);
        var center = new Matrix4f(plane).rotateZ(-.35f);
        InkLeaf.GUARD.stamp(shields,center,1.46f,1.87f,JADE.light(),JADE.body(),fade*(1-.81f*release));
        for (int i = 0; i < 6; i++) {
            var side = new Matrix4f(plane).rotateZ(i*(float)(Math.PI/3));
            InkLeaf.CREST.mesh(shields,side,fine ? 5 : 3,2,(u,v) -> {
                double a = u*1.08;
                double r = 1.31 - .62*v;
                double height = (.14+.36*(1-release))*(1-v);
                return new PathRibbon.Edge(new Vec3(r*Math.cos(a),r*Math.sin(a),height),
                        v < .5f ? JADE.light() : JADE.body(),fade);
            });
        }
        if (fine) {
            var spray = InkLeaf.motion(buffers);
            InkLeaf.RUPTURE.stamp(spray,plane,3.16f,3.16f,JADE.silk(),JADE.body(),fade*.76f*(1-release));
            InkLeaf.SPRAY.stamp(spray,plane,3.68f,3.68f,JADE.light(),JADE.silk(),fade*release);
        }
    }

    /** No incoming direction was supplied. Do not fabricate a point of contact. */
    public static void ripple(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f horizontal, float width, float age) {
        float t = age / WardVisualEvent.HIT_TICKS;
        float fade = 1 - FxEnvelope.smooth(t);
        float radius = width * .5f + .21f + .39f * (1 - (1 - t) * (1 - t));
        var inlay = InkLeaf.relief(buffers);
        for (int i = 0; i < 4; i++) {
            var bend = new Matrix4f(horizontal).rotateZ(i*QUARTER+t);
            InkLeaf.WISP.mesh(inlay,bend,2,6,(u,v) -> {
                double a = (1-v)*1.65;
                double d = radius - .26*u;
                return new PathRibbon.Edge(new Vec3(d*Math.cos(a),d*Math.sin(a),.31*(.5-u)),
                        u < .5f ? JADE.silk() : JADE.body(),fade);
            });
        }
    }
}
