package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** Details cut into one moving nib. X=0 is the confirmed tip, negative X runs back along its path. */
final class InkFins {
    private InkFins() {}

    /** A leaf opens to the side of a fan; the fork has narrow, parallel barbs. */
    static void branch(VertexConsumer out, Matrix4f spine, boolean fan, Paint p, float phase, float alpha) {
        float lift = .30f + .046f * (float)Math.sin(phase);
        for (int i = -1; i <= 1; i += 2) {
            var side = new Matrix4f(spine).scale(1, i, 1);
            if (fan) {
                curve(out, side, 9, p.bank(), p.body(), alpha, .041,
                        -.17, .07, -.54, .22, -.46, lift * 1.34, -.83, lift);
                curve(out, side, 8, p.silk(), p.light(), alpha, .027,
                        -.24, .1, -.58, .04, -.57, lift, -.83, lift);
                gem(out, side, -.87f, lift, .061f, .019f, p.body(), p.light(), alpha);
            } else {
                curve(out, side, 8, p.bank(), p.silk(), alpha, .038,
                        -1.06, .025, -.65, .048, -.72, .204, -.32, .204);
                gem(out, side, -.32f, .204f, .183f, .036f, p.body(), p.light(), alpha);
            }
        }
    }

    static void rush(VertexConsumer out, Matrix4f spine, Paint p, float alpha) {
        for (int i = -1; i <= 1; i += 2) {
            var side = new Matrix4f(spine).scale(1, i, 1);
            curve(out, side, 9, p.bank(), p.silk(), alpha, .027,
                    -.04, .013, -.39, .24, -.91, .14, -1.58, .19);
            gem(out, side, -.96f, .137f, .47f, .013f, p.silk(), p.light(), alpha);
        }
    }

    static void eddy(VertexConsumer out, Matrix4f spine, Paint p, float phase, float alpha) {
        float swell = .235f + .035f * (float)Math.sin(phase * .5f);
        var curl = new Matrix4f(spine).translate(-.61f, 0, 0).scale(.81f, 1, 1);
        for (int i = 0; i < 2; i++) {
            curl.rotateZ((float)Math.PI);
            crescent(out, curl, 13, swell, .054f, -.62, 2.76, p.bank(), p.silk(), alpha);
            crescent(out, curl, 10, swell * 1.24f, .019f, -.32, 2.15, p.body(), p.light(), alpha);
            glint(out, curl, -swell * .52f, swell * .89f, .086f, alpha, p);
        }
    }

    /** Lower facet and a swept heel. The host supplies the downward component in this view. */
    static void keel(VertexConsumer out, Matrix4f spine, Paint p, float down, float alpha) {
        if (Math.abs(down) < .04f) return;
        var lower = new Matrix4f(spine).scale(1, down, 1);
        curve(out, lower, 8, p.bank(), p.body(), alpha, .092,
                -.064, .02, -.23, .24, -.53, .21, -.8, .39);
        curve(out, lower, 8, p.silk(), p.light(), alpha, .029,
                -.06, .04, -.23, .25, -.53, .32, -.8, .39);
        gem(out, lower, -.48f, .285f, .122f, .091f, p.bank(), p.light(), alpha);
    }

    /** Local pilot's brackets. Never accepts a target, world position, or the next segment. */
    static void guide(VertexConsumer out, Matrix4f spine, Matrix4f face, Paint p, float phase,
                      float endOn, float alpha) {
        float gap = .32f + .03f * (float)Math.sin(phase);
        for (int i = -1; i <= 1; i += 2) {
            var wing = new Matrix4f(spine).scale(1, i, 1);
            float side = (1 - endOn) * alpha;
            curve(out, wing, 9, p.bank(), p.silk(), side, .037,
                    -.59, gap, -.37, gap + .065, -.16, gap, -.085, .135);
            curve(out, wing, 6, p.body(), p.light(), side, .022,
                    -.39, gap + .105, -.22, gap + .107, -.11, .34, -.085, .135);
            gem(out, wing, -.605f, gap, .075f, .038f, p.body(), p.light(), side);
            if (endOn <= 0) continue;
            var arc = new Matrix4f(face).scale(i, 1, 1);
            crescent(out, arc, 10, gap, .035f, -.85, 1.7, p.bank(), p.silk(), alpha * endOn);
            gem(out, arc, gap, 0, .071f, .034f, p.body(), p.light(), alpha * endOn);
        }
    }
}
