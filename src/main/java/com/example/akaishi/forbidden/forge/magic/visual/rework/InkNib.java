package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.Paint;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** Two nibs fold at the outlet, split during release and meet again at the leading edge. */
final class InkNib {
    private InkNib() {}

    /** Two opposing solid cuts. They close on the current cue, never on a predicted expiry. */
    static void sustain(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f face, ReworkFxDirector.Style style,
                        float radius, float t, float opacity, float detail) {
        var d = style.descriptor();
        if (t >= 1 || opacity <= 0 || !style.sustained()) return;
        var paint = Paint.from(InkFlight.accent(d, WordKey.SUSTAIN, style.ink()));
        var out = paper(buffers);
        float fade = opacity * (1 - FxEnvelope.smooth((t - .56f) / .44f));
        boolean fine = detail > .5f;
        for (int i = 0; i < 2; i++) {
            float close = FxEnvelope.smooth((t + .08f - i * .13f) / .47f);
            if (close <= 0) continue;
            float r = radius * (.89f + .18f * (1 - close));
            var ring = new Matrix4f(face).rotateZ(i * (float)Math.PI + .49f * close - .28f);
            float span = .86f + 1.68f * close;
            crescent(out, ring, fine ? 14 : 8, r, radius * .152f, 0, span,
                    paint.bank(), i == 0 ? paint.silk() : paint.light(), fade);
            var tip = new Matrix4f(ring).rotateZ(span);
            gem(out, tip, r, 0, radius * .14f, radius * .096f, paint.body(), paint.light(), fade);
        }
    }

    /** A fan unfolds outwards. A fork keeps its parallel tines. Neither creates a flight. */
    static void split(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f face, ReworkFxDirector.Style style,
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

    static void outlet(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f facing, Paint paint, int source, int tip,
                       float progress, float alpha, boolean release, float detail) {
        if (alpha <= .005f) return;
        float open = release ? FxEnvelope.smooth(progress * 1.55f) : 1 - progress;
        float radius = release ? .112f + .118f * open : .112f + .064f * open;
        float tilt = release ? -.56f - open * .44f : -.56f + open * 1.62f;
        Matrix4f local = new Matrix4f(facing).rotateZ(tilt).scale(radius);
        int edge = VisualMath.mixRgb(tip, paint.light(), .45f);
        var petals = InkLeaf.motion(buffers);
        boolean fine = detail > .5f;
        float charge = release ? 1 - progress : 1 - open;
        var mouth = new Matrix4f(local).rotateZ(-2.14f * open);
        if (release) {
            float w = 2.2f + 2.67f * open;
            InkLeaf.RUPTURE.stamp(petals, mouth, w, w, paint.silk(), paint.body(), alpha * .85f);
            InkLeaf.FLARE.stamp(petals, mouth, 3.73f, 3.73f, paint.light(), tip, alpha * charge);
            if (fine) InkLeaf.SPRAY.stamp(petals, mouth, w * 1.73f, w * 1.73f, tip, edge, alpha * open);
        }
        for (int i = 0; i < 3; i++) {
            var lobe = new Matrix4f(local).rotateZ(i * 2.0944f + .26f).translate(0,.74f + .59f * open,0)
                    .rotateZ(open * .72f);
            var petal = release ? InkLeaf.PETAL : InkLeaf.TALON;
            petal.stamp(petals,lobe,.97f + .22f * open,.84f + .72f * charge,edge,source,alpha);
        }
        var out = paper(buffers);
        for (int i = 0; i < 2; i++) {
            Matrix4f wing = new Matrix4f(local).rotateZ(i * (float)Math.PI)
                    .translate(0, open * .42f, 0).rotateZ(.24f * open);
            cut(out, wing, alpha, paint.bank(), paint.body(), edge, paint.light(),
                    -1.36, -.38, -.22, .49, 1.13, -.11, .245);
            if (fine) {
                var mark = new Matrix4f(wing).rotateZ(-.49f);
                gem(out, mark, .69f, .83f + .12f * open, .28f, .112f, source, edge, alpha);
            }
        }
        float pressure = release ? 1 - progress : 1 - .8f * open;
        gem(out, local, 0, 0, .6f * pressure, .176f * pressure, paint.body(), paint.silk(), alpha);
        glint(out, local, 0, 0, (release ? 1.62f : .68f) * pressure, alpha, paint);
        light(buffers, facing, radius * (release ? 2.64f : 1.9f), alpha * pressure, paint.body());
    }

    static void head(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f at, Matrix4f face, Vec3 dir, Vec3 relative, Paint p,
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
        boolean fine = detail > .5f;
        var surface = InkLeaf.motion(buffers);
        float beat = (float)Math.cos(phase * 1.5f);
        var lance = new Matrix4f(spine).translate(-.61f, .04f * beat, 0);
        // The point is always the confirmed tip. Shoulders and exhaust trail behind it.
        if (fine) {
            var exhaust = new Matrix4f(spine).translate(-.91f,.06f * beat,0).rotateZ(.083f * beat);
            InkLeaf.DUST.stamp(surface,exhaust,1.62f, .74f + .13f * beat, p.silk(),p.body(),.8f * alpha);
        }
        if (inward) {
            var returnFlow = new Matrix4f(lance).scale(-1,1,1);
            InkLeaf.SURGE.stamp(surface,returnFlow,1.21f,.82f,p.light(),p.body(),alpha);
        } else {
            InkLeaf.LANCE.stamp(surface,lance,1.22f,.79f,p.silk(),p.body(),alpha);
        }
        // Cross the two shoulders behind the actual tip. A contact at the centre of a
        // body may already be hidden. This section stays inside the travelled stroke.
        Matrix4f cross = null;
        if (shell || endOn > .01f) {
            var center = axis.scale(-.405 * scale * extent);
            var joint = new Matrix4f(at).translate((float)center.x, (float)center.y, (float)center.z);
            cross = plane(joint, side, axis.cross(side)).scale(scale * depth);
            var rim = new Matrix4f(cross).rotateZ(phase * .42f);
            InkLeaf.RUPTURE.stamp(surface,rim,.82f,.82f,p.silk(),p.body(),alpha * (shell ? 1 : endOn));
            if (fine) InkLeaf.SPRAY.stamp(surface,rim,1.19f,1.19f,p.light(),p.body(),alpha * endOn);
        }
        // One large folded shoulder, with a shorter counterweight on its dark side.
        var keel = new Matrix4f(spine).translate(-.41f, .04f * beat, 0);
        InkLeaf.PINION.stamp(surface,keel,.82f,.49f,p.light(),p.body(),alpha);
        var out = paper(buffers);
        for (int i = 0; i < 2; i++) {
            float s = i == 0 ? 1 : -1;
            float flap = (i == 0 ? 1.29f : .69f) + (float)Math.sin(phase + i * 1.9f) * .16f;
            var nib = new Matrix4f(spine).scale(1, s, 1);
            // The outside of each shoulder is one continuous facet, even at low detail.
            cut(out, nib, alpha, p.bank(), p.body(), p.silk(), p.light(),
                    -.69, .041 * flap, -.31, .096 * flap, 0, 0, .088);
            if (fine && inward) glint(out, nib, -.55f + flap * .34f, .23f * flap, .061f, alpha, p);
        }
        gem(out, spine, -.18f, 0, .18f, .054f, p.silk(), p.light(), alpha);
        glint(out, spine, -.11f, 0, .151f, alpha, p);
        if (impact) gem(out, spine, -.365f, 0, .284f, .042f, p.body(), p.light(), alpha);
        // When looking down the path the local XY plane collapses. Show the open throat in section.
        if (cross != null) {
            float weight = shell ? alpha : alpha * endOn;
            var throat = cross.rotateZ(phase * .54f);
            for (int i = 0; i < (shell ? 3 : 2); i++) {
                throat.rotateZ(shell ? 2.0944f : 3.14159f);
                cut(out, throat, weight, p.bank(), p.body(), p.silk(), p.light(),
                        -.296, -.084, -.068, .155, .21, .008, .095);
            }
            gem(out, throat, 0, 0, .175f, .101f, p.body(), p.light(), weight);
            glint(out, throat, 0, 0, .139f, weight, p);
        }
        if (fine) {
            light(buffers, new Matrix4f(spine).translate(-.31f, 0, 0).scale(1.55f, 1, 1),
                    .49f, .62f * alpha, p.body());
            light(buffers, face, scale * .148f, alpha * .56f, p.silk());
        }
    }
}
