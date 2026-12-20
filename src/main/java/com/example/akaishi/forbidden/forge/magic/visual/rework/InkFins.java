package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** Details cut into one moving nib. X=0 is the confirmed tip, negative X runs back along its path. */
final class InkFins {
    private InkFins() {}

    /** A leaf opens to the side of a fan; the fork has narrow, parallel barbs. */
    static void branch(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f spine, boolean fan, Paint p, float phase, float alpha) {
        float lift = .30f + .046f * (float)Math.sin(phase);
        for (int i = -1; i <= 1; i += 2) {
            var side = new Matrix4f(spine).scale(1, i, 1);
            if (fan) {
                cut(out, side, alpha, p.bank(), p.body(), p.silk(), p.light(),
                        -.17, .07, -.53, lift * .91, -.88, lift, .078);
            } else {
                curve(out, side, 8, p.bank(), p.silk(), alpha, .038,
                        -1.06, .025, -.65, .048, -.72, .204, -.32, .204);
                gem(out, side, -.32f, .204f, .183f, .036f, p.body(), p.light(), alpha);
            }
        }
    }

    static void rush(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f spine, Paint p, float alpha) {
        for (int i = -1; i <= 1; i += 2) {
            var side = new Matrix4f(spine).scale(1, i, 1);
            cut(out, side, alpha, p.bank(), p.body(), p.silk(), p.light(),
                    -1.58, .19, -.62, .158, -.04, .013, .063);
        }
    }

    static void eddy(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f spine, Paint p, float phase, float alpha) {
        float swell = .235f + .035f * (float)Math.sin(phase * .5f);
        var curl = new Matrix4f(spine).translate(-.61f, 0, 0).scale(.81f, 1, 1);
        for (int i = 0; i < 2; i++) {
            curl.rotateZ((float)Math.PI);
            crescent(out, curl, 13, swell, .079f, -.62, 2.76, p.bank(), p.silk(), alpha);
            glint(out, curl, -swell * .52f, swell * .89f, .086f, alpha, p);
        }
    }

    /** Lower facet and a swept heel. The host supplies the downward component in this view. */
    static void keel(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f spine, Paint p, float down, float alpha) {
        if (Math.abs(down) < .04f) return;
        var lower = new Matrix4f(spine).scale(1, down, 1);
        cut(out, lower, alpha, p.bank(), p.body(), p.silk(), p.light(),
                -.8, .39, -.41, .236, -.064, .02, .128);
    }

    /** Local pilot's brackets. Never accepts a target, world position, or the next segment. */
    static void guide(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f spine, Matrix4f face, Paint p, float phase,
                      float endOn, float alpha) {
        float gap = .32f + .03f * (float)Math.sin(phase);
        for (int i = -1; i <= 1; i += 2) {
            var wing = new Matrix4f(spine).scale(1, i, 1);
            float side = (1 - endOn) * alpha;
            cut(out, wing, side, p.bank(), p.body(), p.silk(), p.light(),
                    -.674, gap, -.28, gap + .008, -.085, .135, .068);
            if (endOn <= 0) continue;
            var arc = new Matrix4f(face).scale(i, 1, 1);
            crescent(out, arc, 10, gap, .035f, -.85, 1.7, p.bank(), p.silk(), alpha * endOn);
            gem(out, arc, gap, 0, .071f, .034f, p.body(), p.light(), alpha * endOn);
        }
    }
}
