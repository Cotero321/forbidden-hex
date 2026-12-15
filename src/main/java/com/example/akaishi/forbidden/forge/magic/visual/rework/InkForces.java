package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** Short receipts around a live target. These movements never displace the entity. */
final class InkForces {
    private InkForces() {}

    static void arrows(BufferSource buffers, Matrix4f face, float radius, float half, float progress,
                       float alpha, float detail, int ink, boolean down) {
        var out = paper(buffers);
        var p = Paint.from(ink);
        float unit = Math.min(1.43f, radius * 2);
        for (int i = 0; i < 3; i++) {
            float t = FxEnvelope.smooth((progress * 1.61f - (down ? i*.17f : 0)) + .08f);
            float length = (down ? .29f - i*.044f : .225f) * unit;
            var arrow = new Matrix4f(face);
            if (down) arrow.translate(0, half + (.31f + i*.165f - .59f*t)*unit, radius*.99f);
            else arrow.rotateZ(i*2.0944f + .26f*(1-t)).translate(0, radius + (.51f - .55f*t)*unit, radius*.99f);
            for (int side = -1; side <= 1; side += 2) {
                var arm = new Matrix4f(arrow).scale(side*length, length, length);
                curve(out, arm, 7, p.bank(), p.body(), alpha, .22,
                        0,-.04, .27,.44, .79,.34, 1,.83);
                curve(out, arm, 6, p.silk(), p.light(), alpha, .064,
                        0,-.08, .3,.22, .77,.31, 1,.82);
                if (detail > .5f && (!down || i == 2)) {
                    curve(out, arm, 9, p.body(), p.silk(), alpha, .053 * (1-t*.68),
                            .69,.57, 1.6,1.5, -.42,1.53, .63,2.67);
                    gem(out, arm, .82f, 1.52f, .07f, .21f, p.body(), p.light(), alpha);
                }
            }
            gem(out, arrow, 0, .17f*length, length*.20f, length*.52f, p.bank(), p.light(), alpha);
            glint(out, arrow, 0, 0, length * (.18f + .37f*t), alpha, p);
        }
        if (down && detail > .5f) {
            var land = new Matrix4f(face).translate(0, half-.12f*unit, radius*.64f).scale(1,.28f,1);
            light(buffers, land, .64f*unit, alpha*FxEnvelope.smooth(progress*2), ink);
        }
    }

    static void push(BufferSource buffers, Matrix4f base, float radius, float half, float progress,
                     float alpha, float detail, int ink) {
        var out = paper(buffers);
        var p = Paint.from(ink);
        float travel = 1 - (1-progress)*(1-progress);
        float r = radius * .74f + .77f * travel;
        var wave = new Matrix4f(base).translate(0, -half*.56f-.18f*travel, 0).rotateX(-1.5708f);
        for (int i = 0; i < 2; i++) {
            wave.rotateZ((float)Math.PI);
            crescent(out, wave, 16, r, .112f*(1-progress), .09, 2.85, p.bank(), p.body(), alpha);
            crescent(out, wave, 15, r+.084f*(1-progress), .027f, .20, 2.73, p.silk(), p.light(), alpha);
            if (detail > .5f) {
                crescent(out, wave, 13, r * .82f, .013f, .45, 1.68, p.body(), p.silk(), alpha);
                for (int s = 0; s < 4; s++) {
                    var line = new Matrix4f(wave).rotateZ(.44f+s*.75f).translate(r,0,0).rotateY(-.39f);
                    gem(out, line, .035f, 0, (.13f + (s%2)*.05f)*(1-progress),
                            .034f, p.bank(), p.light(), alpha);
                }
            }
        }
    }

    static void chip(BufferSource buffers, Matrix4f face, float radius, float t, float alpha, float detail, int ink) {
        var out = paper(buffers);
        var p = Paint.from(ink);
        float spread = FxEnvelope.smooth(t * 1.53f);
        for (int i = 0; i < 4; i++) {
            float side = (i & 1) == 0 ? -1 : 1;
            var panel = new Matrix4f(face).translate(side*(radius*.69f+(.35f+.061f*i)*spread),
                    (i < 2 ? .24f : -.064f)+.21f*spread-.58f*t*t, radius*.75f)
                    .rotateZ(side*(.28f+t*(2.23f+i*.38f))).rotateY(.32f*i);
            gem(out, panel, 0,0,.106f,.175f, p.bank(), p.body(), alpha);
            curve(out, panel, 4, p.silk(), p.light(), alpha, .026,
                    -.11,.02, -.04,.02, .05,-.058, .12,-.011);
            if (detail > .5f) {
                gem(out, panel, .09f*side, .18f+.139f*spread, .022f, .071f, p.body(), p.silk(), alpha);
                glint(out, panel, .11f, .014f, .097f*(1-spread), alpha, p);
            }
        }
    }

    /** Separate ribs close from the sides. Leave the face and the space between ribs open. */
    static void seal(BufferSource buffers, Matrix4f base, float radius, float half, float t,
                     float alpha, float detail, int ink) {
        var out = paper(buffers);
        var p = Paint.from(ink);
        float lock = FxEnvelope.smooth(t*2.32f);
        float loose = FxEnvelope.smooth((t-.62f)/.38f);
        float r = radius * (1.69f - .57f*lock + .18f*loose);
        for (int i = 0; i < 4; i++) {
            var rib = new Matrix4f(base).rotateY(i*1.5708f + .62f*(1-lock));
            for (int s = -1; s <= 1; s += 2) {
                var arm = new Matrix4f(rib).scale(1,s,1);
                PathRibbon.emit(out, arm, detail > .5f ? 11 : 6, 1, 0, u -> {
                    double a = .60*u*(1-lock) + u*u*.67;
                    double y = half*(.086*(1-lock) + .92*u*(1-loose));
                    double span = r * (1 - .50*u*u);
                    var point = new Vec3(span*Math.sin(a),y,span*Math.cos(a));
                    return stroke(point,new Vec3((1-u)*.054, 0, -.018),p.bank(),p.silk(),alpha);
                });
                if (detail > .5f) {
                    var cap = new Matrix4f(arm).translate(0, half*.64f, 0).rotateX(1.5708f);
                    crescent(out, cap, 9, r*.85f,.028f, .88, 1.32*lock, p.body(),p.light(),alpha*(1-loose));
                }
            }
            var latch = new Matrix4f(rib).translate(0,0,r).rotateZ(.7854f);
            gem(out,latch,0,0,.132f,.132f,p.bank(),p.body(),alpha*lock);
            glint(out,latch,0,0,.158f,alpha*lock,p);
        }
    }

    static void mark(VertexConsumer out, Matrix4f pose, float r, float alpha, int ink) {
        var p = Paint.from(ink);
        for (int i = 0; i < 4; i++) {
            pose.rotateZ(1.5708f);
            curve(out, pose, 8, p.bank(), p.silk(), alpha, r*.159,
                    r*.52,-r*.51, r*.83,-r*.14, r*1.42,r*.18, r*.58,r*.58);
            gem(out, pose, r*1.26f,0,r*.22f,r*.071f,p.body(),p.light(),alpha);
        }
        glint(out, pose,0,0,r*.62f,alpha,p);
    }
}
