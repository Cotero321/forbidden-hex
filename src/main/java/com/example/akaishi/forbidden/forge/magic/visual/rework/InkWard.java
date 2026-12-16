package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.visual.WardVisualEvent;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** The four open shields belong to the ward owner. Only an absorption receipt lights a face. */
public final class InkWard {
    private static final Paint JADE = new Paint(0x102E43, 0x278F89, 0x9DECDC, 0xFFE8A8);
    private static final float QUARTER = (float)(Math.PI * .5);

    private InkWard() {}

    /** The caller has already applied the interpolated body anchor and the world view. */
    public static void guard(VertexConsumer out, Matrix4f base, float width, float height, float age,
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
        for (int i = 0; i < 4; i++) {
            float sway = (i % 2 == 0 ? 1 : -1) * beat;
            var shield = new Matrix4f(axis).rotateY(i * QUARTER)
                    .translate(0, h * (sway * .12f - .57f * (1 - enter) - .45f * (1 - leave)), radius)
                    .rotateX(-.19f + open * .31f).scale(w, h, w);
            for (int side = -1; side <= 1; side += 2) {
                var half = new Matrix4f(shield).scale(side, 1, 1);
                curve(out, half, fine ? 9 : 5, JADE.bank(), JADE.body(), alpha * .90f, .116,
                        0, -1, .81, -.47, .67, -.16, .96, .55);
                curve(out, half, fine ? 7 : 4, JADE.silk(), JADE.light(), alpha, .047,
                        0, -.96, .82, -.32, .62, .03, .96, .55);
                curve(out, half, fine ? 6 : 3, JADE.bank(), JADE.silk(), alpha, .067,
                        .94, .56, .38, .24, .34, .55, 0, .83);
                if (fine) {
                    curve(out, half, 5, JADE.body(), JADE.silk(), alpha * .77f, .043,
                            0, -.54, .19, -.24, .33, -.06, .39, .16);
                }
            }
            gem(out, shield, 0, .43f, .103f, .278f, JADE.body(), JADE.light(), alpha);
            if (fine) {
                float flash = Math.max(0, (float)Math.cos(.22f * age - i * QUARTER));
                glint(out, shield, 0, .49f, .32f, alpha * (open + (1 - open) * flash * flash), JADE);
            }
        }
        var seam = new Matrix4f(axis).rotateZ(.16f + .08f * beat).rotateX(-QUARTER);
        for (int i = 0; i < 4; i++) {
            double start = i * QUARTER + .24;
            crescent(out, seam, fine ? 10 : 5, radius, .019f, start, 1.09, JADE.bank(), JADE.silk(), alpha * .79f);
            if (fine)
                crescent(out, seam, 8, radius - .036f, .008f, start + .08, .82, JADE.body(), JADE.light(), alpha * .74f);
        }
    }

    /** Tangent to the reported surface. The shallow folds stay legible when viewed edge-on. */
    public static void absorb(VertexConsumer out, Matrix4f face, float age, float absorbed, float detail) {
        float release = FxEnvelope.smooth(age / 4);
        float fade = 1 - FxEnvelope.smooth((age - 2) / (WardVisualEvent.HIT_TICKS - 2));
        float radius = (.17f + release * .25f + age * .009f) * (.8f + .35f * absorbed);
        var plane = new Matrix4f(face).translate(0, 0, .018f).rotateZ(.15f + release * .39f).scale(radius);
        boolean fine = detail > .5f;
        for (int i = 0; i < 6; i++) {
            var petal = new Matrix4f(plane).rotateZ(i * (float)(Math.PI / 3));
            crescent(out, petal, fine ? 8 : 4, 1, .066f, -.47, .94, JADE.bank(), JADE.silk(), fade);
            if (fine) {
                crescent(out, petal, 6, .86f, .028f, -.33, .71, JADE.body(), JADE.light(), fade * (1 - .7f * release));
                gem(out, petal, .96f, 0, .144f, .058f, JADE.body(), JADE.light(), fade);
            }
            var ridge = petal.rotateY(-.64f + .55f * release);
            curve(out, ridge, fine ? 7 : 4, JADE.body(), JADE.light(), fade * (1 - .76f * release), .063,
                    .16, 0, .64, -.21, .8, .27, 1.3, 0);
        }
        glint(out, plane, 0, 0, .81f * (1 - release), fade, JADE);
    }

    /** No incoming direction was supplied. Do not fabricate a point of contact. */
    public static void ripple(VertexConsumer out, Matrix4f horizontal, float width, float age) {
        float t = age / WardVisualEvent.HIT_TICKS;
        float fade = 1 - FxEnvelope.smooth(t);
        float radius = width * .5f + .21f + .39f * (1 - (1 - t) * (1 - t));
        for (int i = 0; i < 4; i++) {
            double a = i * QUARTER + t;
            crescent(out, horizontal, 9, radius, .024f, a, 1.52, JADE.bank(), JADE.silk(), fade);
            crescent(out, horizontal, 8, radius - .06f, .013f, a - .43, 1.34, JADE.body(), JADE.light(), fade * .72f);
        }
    }
}
