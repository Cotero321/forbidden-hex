package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.Paint;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** Two nibs fold at the outlet, split during release and meet again at the leading edge. */
final class InkNib {
    private InkNib() {}

    /** Two counter-written borders. They close on the current cue, never on a predicted expiry. */
    static void sustain(BufferSource buffers, Matrix4f face, ReworkFxDirector.Style style,
                        float radius, float t, float opacity, float detail) {
        var d = style.descriptor();
        if (t >= 1 || opacity <= 0 || !style.sustained()) return;
        var paint = Paint.from(InkFlight.accent(d, WordKey.SUSTAIN, style.ink()));
        var out = paper(buffers);
        float fade = opacity * (1 - FxEnvelope.smooth((t - .56f) / .44f));
        boolean fine = detail > .5f;
        for (int i = 0; i < 2; i++) {
            float dir = i == 0 ? 1 : -1;
            float close = FxEnvelope.smooth((t + .08f - i * .19f) / .47f);
            if (close <= 0) continue;
            float r = radius * (1 - .22f * i + .23f * (1 - close));
            var ring = new Matrix4f(face).rotateZ(dir * (.53f * close - .28f));
            for (int j = 0; j < 2; j++) {
                ring.rotateZ((float)Math.PI);
                float span = dir * (1.04f + close * 2.03f);
                crescent(out, ring, fine ? 15 : 9, r, radius * .063f, 0, span,
                        paint.bank(), i == 0 ? paint.silk() : paint.light(), fade);
                var tip = new Matrix4f(ring).rotateZ(span);
                gem(out, tip, r, 0, radius * .095f, radius * .066f, paint.body(), paint.light(), fade);
                if (fine) {
                    crescent(out, ring, 9, r + .053f * radius, radius * .022f, span * .35, span * .64,
                            paint.silk(), paint.light(), fade);
                    glint(out, tip, r, 0, radius * .21f, fade * close, paint);
                }
            }
        }
    }

    /** A fan unfolds outwards. A fork keeps its parallel tines. Neither creates a flight. */
    static void split(BufferSource buffers, Matrix4f face, ReworkFxDirector.Style style,
                      float t, float alpha, float detail) {
        var d = style.descriptor();
        if (d.effects().get(0).space().branches() != 3) return;
        boolean fan = d.inks().containsKey(WordKey.SCATTER.word().id());
        if (!fan && !d.inks().containsKey(WordKey.FORK.word().id())) return;
        var p = Paint.from(InkFlight.accent(d, fan ? WordKey.SCATTER : WordKey.FORK, style.ink()));
        var out = paper(buffers);
        float lift = FxEnvelope.smooth(t * 1.75f);
        var seal = new Matrix4f(face).rotateZ(1.57f).translate(-.055f, 0, 0);
        if (fan)
            crescent(out, seal, detail > .5f ? 20 : 11, .235f + .112f * lift, .023f,
                    -1.16, 2.32, p.bank(), p.silk(), alpha);
        for (int i = -1; i <= 1; i++) {
            var tine = new Matrix4f(seal);
            if (fan) {
                tine.rotateZ(i * (.41f + .55f * lift)).translate(.132f + .062f * lift, 0, 0);
                leaf(out, tine, .18f, .052f, alpha, p);
            } else {
                float spread = i * (.092f + .074f * lift);
                float end = (i == 0 ? .41f : .31f) + .053f * lift;
                curve(out, tine, 8, p.bank(), p.silk(), alpha, .028,
                        0, 0, .14, 0, .065, spread, end, spread);
                gem(out, tine, end, spread, .085f, .026f, p.body(), p.light(), alpha);
            }
        }
    }

    static void outlet(BufferSource buffers, Matrix4f facing, Paint paint, int source, int tip,
                       float progress, float alpha, boolean release, float detail) {
        float open = release ? FxEnvelope.smooth(progress * 1.55f) : 1 - progress;
        float radius = release ? .089f + .145f * open : .089f + .083f * open;
        float tilt = release ? -.56f - open * .44f : -.56f + open * 1.62f;
        Matrix4f local = new Matrix4f(facing).rotateZ(tilt).scale(radius);
        int edge = VisualMath.mixRgb(tip, paint.light(), .45f);
        var out = paper(buffers);
        boolean fine = detail > .5f;
        for (int i = 0; i < 2; i++) {
            Matrix4f wing = new Matrix4f(local).rotateZ(i * (float)Math.PI)
                    .translate(0, open * .42f, 0).rotateZ(.24f * open);
            curve(out, wing, fine ? 13 : 7, paint.bank(), paint.body(), alpha, .154,
                    -1.42, -.42, -.86, .67, .57, 1.06, 1.13, -.11);
            curve(out, wing, fine ? 12 : 6, paint.silk(), edge, alpha, .044,
                    -1.18, -.07, -.55, .82, .72, .77, 1.13, -.11);
            gem(out, wing, .86f, .43f, .23f, .09f, tip, paint.light(), alpha);
            if (fine) {
                curve(out, wing, 11, source, paint.silk(), alpha*.82f, .038,
                        -.98, .52, -.54, 1.25, .98, .98, 1.59, -.29);
                for (int mark = 0; mark < 3; mark++) {
                    float offset = mark * .105f;
                    var hand = new Matrix4f(wing).rotateZ(.85f + mark*.25f);
                    gem(out, hand, 1.11f + offset + open*.31f, 0, mark == 1 ? .21f : .10f,
                            .047f, source, edge, alpha * (1 - .5f * open));
                }
            }
        }
        float pressure = release ? 1 - progress : 1 - .8f * open;
        gem(out, local, 0, 0, .6f * pressure, .176f * pressure, paint.body(), paint.silk(), alpha);
        glint(out, local, 0, 0, (release ? 1.62f : .68f) * pressure, alpha, paint);
        light(buffers, facing, radius * (release ? 2.64f : 1.9f), alpha * pressure, paint.body());
    }

    static void head(BufferSource buffers, Matrix4f at, Matrix4f face, Vec3 dir, Vec3 relative, Paint p,
                     String motif, float scale, float stretch, float phase, float alpha, float detail) {
        if (dir.lengthSqr() < 1e-8 || scale < .005f) return;
        Vec3 axis = dir.normalize();
        Vec3 side = across(axis, relative);
        float aligned = Math.abs((float)axis.dot(relative.normalize()));
        float endOn = FxEnvelope.smooth((aligned - .81f) / .18f);
        boolean impact = motif.equals("contact_cone");
        boolean shell = motif.equals("collapse_then_shell");
        boolean inward = motif.equals("return_motes") || motif.equals("inward_motes");
        float depth = shell ? 1.27f : impact ? .78f : 1;
        float extent = stretch * (shell ? .78f : impact ? 1.18f : 1);
        var spine = plane(at, axis, side).scale(scale * extent, scale * depth, scale);
        var out = paper(buffers);
        boolean fine = detail > .5f;
        for (int i = 0; i < 2; i++) {
            float s = i == 0 ? 1 : -1;
            float flap = .84f + (float)Math.sin(phase + i * 1.9f) * .16f;
            var nib = new Matrix4f(spine).scale(1, s, 1);
            curve(out, nib, fine ? 12 : 6, p.bank(), p.body(), alpha, .058,
                    -.74, -.079, -.39, .20, -.26, .166, 0, 0);
            curve(out, nib, fine ? 10 : 6, p.silk(), p.light(), alpha, .019,
                    -.6, .028, -.35, .205, -.22, .147, 0, 0);
            if (fine) {
                curve(out, nib, 12, p.body(), p.silk(), .92f * alpha, .018,
                        -.92, -.09 * flap, -.66, .03, -.44, .38 * flap, -.14, .11);
                gem(out, nib, -.42f, .213f * flap, .064f, .018f, p.silk(), p.light(), alpha);
                if (inward) glint(out, nib, -.55f + flap * .34f, .27f * flap, .053f, alpha, p);
            }
        }
        gem(out, spine, -.092f, 0, .092f, .032f, p.silk(), p.light(), alpha);
        glint(out, spine, -.137f, 0, .18f, alpha, p);
        if (impact) gem(out, spine, -.365f, 0, .284f, .022f, p.body(), p.light(), alpha);
        // When looking down the path the local XY plane collapses. Show the open throat in section.
        if (endOn > 0 || shell) {
            float weight = shell ? alpha : alpha * endOn;
            var throat = new Matrix4f(face).rotateZ(phase * .54f).scale(scale * depth);
            for (int i = 0; i < (shell ? 3 : 2); i++) {
                throat.rotateZ(shell ? 2.0944f : 3.14159f);
                curve(out, throat, 9, p.bank(), p.silk(), weight, .033,
                        -.196, -.067, -.118, .203, .104, .16, .158, .008);
                gem(out, throat, .093f, .126f, .049f, .013f, p.body(), p.light(), weight);
            }
            glint(out, throat, 0, 0, .11f, weight, p);
        }
        if (fine) {
            light(buffers, new Matrix4f(spine).translate(-.31f, 0, 0).scale(1.55f, 1, 1),
                    .49f, .62f * alpha, p.body());
            light(buffers, face, scale * .148f, alpha * .56f, p.silk());
        }
    }
}
