package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** Fixed ornaments of a footprint. The light travels, the four marks never rotate with it. */
final class InkSigil {
    private InkSigil() {}

    static void anchors(Frame frame, BufferSource buffers, Matrix4f base, Vec3 at, float radius,
                        float age, float alpha, float detail, int ink) {
        if (alpha <= 0 || radius < .36f) return;
        var out = paper(buffers);
        var paint = Paint.from(ink);
        float unit = Math.min(.28f,radius*.132f);
        float form = FxEnvelope.smooth(.34f + age*.37f);
        for (int i = 0; i < 4; i++) {
            float angle = i*1.5707964f;
            float light = (float)Math.pow(.5+.5*Math.cos(age*.19-angle),3);
            float pulse = alpha*(.58f+.42f*light);
            float distance = radius - unit;
            float x = (float)Math.cos(angle)*distance, z = -(float)Math.sin(angle)*distance;
            float y = InkFields.groundLift(frame,at.add(x,0,z))+.018f;
            var mark = new Matrix4f(base).translate(x,y,z).rotateX(-1.5707964f).rotateZ(angle).scale(unit);
            gem(out,mark,-.15f,0,.88f,.4f,paint.bank(),paint.body(),alpha);
            glint(out,mark,-.15f,0,.43f+.23f*light,alpha,paint);
            if (detail <= .5f) continue;
            for (int sign = -1; sign <= 1; sign += 2) {
                var wing = new Matrix4f(mark).scale(1,sign*form,1);
                curve(out,wing,7,paint.bank(),paint.silk(),alpha,.13,
                        .79,.09,-.03,.19,-.76,.8,-1.35,.12);
                curve(out,wing,7,paint.body(),paint.light(),pulse,.067,
                        .26,.38,-.58,1.08,-.09,1.55,.12,1.95);
                gem(out,wing,-.41f,1.11f,.119f,.22f,paint.silk(),paint.light(),pulse);
            }
            var ring = new Matrix4f(base).translate(0,y,0).rotateX(-1.5707964f).rotateZ(angle);
            crescent(out,ring,11,radius-1.72f*unit,.068f*unit,.31,.95,paint.body(),paint.silk(),pulse);
        }
    }

    /** A pair of knots between a line's actual ends. A curtain also has a height, a line does not. */
    static void ends(Frame frame, BufferSource buffers, Matrix4f base, Vec3 origin, Vec3 line, float half,
                     float height, float age, float alpha, int ink) {
        double distance = line.length();
        if (distance < .06 || half <= .01) return;
        var dir = line.normalize();
        var y = new Vec3(0,1,0);
        var paint = Paint.from(ink);
        var brush = paper(buffers);
        float lift = height*FxEnvelope.smooth(.18f+.19f*age);
        var axis = plane(base,dir,y);
        for (int i = 0; i < 2; i++) {
            var at = origin.add(line.scale(i));
            float ground = InkFields.groundLift(frame,at);
            var post = new Matrix4f(axis).translate((float)distance*i,ground,0).scale(1-2*i,1,1);
            if (height > 0 && lift > ground) {
                float span = Math.min((float)distance*.16f,.28f);
                float high = lift-ground;
                curve(brush,post,8,paint.bank(),paint.silk(),alpha,.031,
                        .015,0,.052,high*.41,0,high*.95,span,high);
                gem(brush,post,.04f,high*.6f,.052f,Math.min(high*.3f,.33f),paint.body(),paint.light(),alpha);
                curve(brush,post,7,paint.body(),paint.light(),alpha,.014,
                        .012,high*.77,span*.46,high*.99,span*1.1,high*.79,span*1.66,high*.98);
            }
            var seal = new Matrix4f(post).rotateX(-1.5708f);
            float len = Math.min(.18f,(float)distance*.22f);
            gem(brush,seal,len,0,len,half*.82f,paint.bank(),paint.body(),alpha);
            glint(brush,seal,len,0,Math.min(len,half),alpha,paint);
        }
        double pulse = .5 + .5*Math.cos(age*.18);
        var center = new Matrix4f(axis).translate((float)(distance*(.16+.68*pulse)),.057f,0).rotateX(-1.5708f);
        gem(brush,center,0,0,Math.min(.29f,(float)distance*.15f),half*.32f,paint.body(),paint.silk(),alpha);
    }
}
