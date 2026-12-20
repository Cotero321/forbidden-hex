package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import net.minecraft.world.phys.Vec3;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;

/** Life magic. Purification sheds the outer husk, healing gathers the inner leaves. */
final class AncientBloom {
    private static final int OCHRE = 0xA85A2F, GOLD = 0xFFCF70, IVORY = 0xFFFFDE;

    private AncientBloom() { }

    static void purge(AncientInlay v, float reach, float age, float alpha) {
        float roll = smooth(age / 8);
        float lift = pulse(age, 3, 7, 12);
        int n = v.detail > .5f ? 12 : 8;
        double span = Math.min(.79, reach * .38);
        for (int i = 0; i < n; i++) {
            Vec3 x = radial(TURN * i / n + (1 - roll) * .56), t = x.cross(UP);
            Vec3 toe = x.scale(reach - span).add(0, .02, 0);
            Vec3 tip = x.scale(reach * .996).add(0, span * lift * (i % 2 == 0 ? .92 : .46), 0);
            Vec3 bend = x.scale(reach).add(t.scale(span * .29)).add(0, .055, 0);
            v.leaf(toe, bend, tip, t.scale(span * .28), UP.scale(span * .098), OCHRE, GOLD, IVORY, alpha * .89f);
        }
    }

    static void purgeFoil(AncientInlay v, float reach, float alpha) {
        double span = Math.min(.79, reach * .38);
        for (int i = 0; i < 6; i++) {
            Vec3 x = radial(TURN * (i + .23) / 6);
            v.tile(AncientPrism.SUN, x.scale(reach * .7).add(0, .036, 0), x.scale(span * .67),
                    x.cross(UP).scale(span * .41), 0xFFE587, alpha * .79f);
        }
    }

    /** Blossom at the actual tips of the six curling stems. A pulse travels from the root first. */
    static void grove(AncientInlay v, float radius, float opening, float age, float pulseAge, float alpha) {
        int n = v.detail > .5f ? 6 : 3;
        float beat = pulse(pulseAge - 6, 2.8f, 4, 9);
        float show = smooth((age - 4) / 7) * alpha;
        if (show <= .005f) return;
        for (int i = 0; i < n; i++) {
            double a = i * TURN / n + .3 * opening * opening;
            Vec3 base = radial(a).scale(radius * (.105 + .76 * opening)).add(0, .06, 0);
            double size = Math.min(.39, radius * .137) * (.7 + .3 * show);
            Vec3 stem = base.add(0, size * (.44 + .81 * beat), 0);
            int petals = v.detail > .5f ? 5 : 3;
            for (int j = 0; j < petals; j++) {
                Vec3 x = radial(a + j * TURN / petals);
                Vec3 tip = base.add(x.scale(size * (.49 + .4 * beat))).add(0, size * (.64 + .15 * beat), 0);
                v.leaf(base, base.add(x.scale(size)).add(0, .008, 0), tip, x.cross(UP).scale(size * .37),
                        UP.scale(.041), 0x297C63, 0x98ECAE, IVORY, show * .92f);
            }
            v.cut(base, stem, radial(a).scale(.068 + .026 * beat), .59, OCHRE, GOLD, show);
        }
    }

    static void lotus(AncientInlay v, float radius, float charge, float alpha, float spread) {
        int n = v.detail > .5f ? 10 : 6;
        for (int i = 0; i < n; i++) {
            float draw = smooth(charge * 2.5f - (i % 2) * .8f);
            if (draw <= 0) continue;
            double angle = i * TURN / n + charge * .28;
            Vec3 x = radial(angle), t = x.cross(UP);
            double length = radius * (.62 + .33 * draw) * (i % 2 == 0 ? 1 : .8);
            Vec3 root = x.scale(length * .37).add(0, .05, 0);
            double h = (.28 + charge * .39) * draw * (1 - spread);
            Vec3 tip = x.scale(length).add(0, .07 + h, 0);
            v.leaf(root, x.scale(length * .82).add(t.scale(.12)).add(0, .06, 0), tip,
                    t.scale(.205 * draw), x.scale(.07).add(0, .063, 0), 0x9E6438, 0xFFD28C, IVORY, alpha * draw * .81f);
        }
    }

    static void blossom(AncientInlay v, float front, float age, float alpha) {
        float opening = smooth(age / 6.5f);
        int n = v.detail > .5f ? 8 : 5;
        float lift = pulse(age, 3, 6, 12);
        float bloom = alpha * smooth(age / 2.5f);
        for (int i = 0; i < n; i++) {
            Vec3 x = radial(i * TURN / n + .28), t = x.cross(UP);
            Vec3 toe = x.scale(front * (.72 - .55 * opening)).add(0, .06, 0);
            Vec3 tip = x.scale(front * .96).add(0, .052 + .46 * lift, 0);
            Vec3 belly = x.scale(front * .68).add(0, .04, 0);
            double width = front * .143;
            v.leaf(toe, belly, tip, t.scale(width), UP.scale(.13 * lift), 0x835933, 0xEDBC79,
                    IVORY, bloom * .82f);
            Vec3 bud = x.scale(front * .61).add(0, 1.09 * lift + .05, 0);
            v.leaf(toe, x.scale(front * .53).add(0, .12 * lift, 0), bud, t.scale(width * .59),
                    x.scale(.094), 0xC67E34, GOLD, IVORY, bloom);
        }
    }

    /** Open bays in the dome leave sight lines clear. The keystones climb with the existing shell. */
    static void sanctuary(AncientInlay v, float radius, float height, float rise, float crest) {
        int n = v.detail > .5f ? 8 : 4;
        if (rise <= .01f) return;
        for (int i = 0; i < n; i++) {
            Vec3 x = radial(i * TURN / n), t = x.cross(UP);
            Vec3 base = x.scale(radius * .938).add(0, .065, 0);
            Vec3 cap = x.scale(radius * .841).add(0, height * .5, 0);
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 tip = x.scale(radius * .87).add(t.scale(sign * radius * .23)).add(0, height * .38, 0);
                Vec3 bend = x.scale(radius * .954).add(t.scale(sign * .07)).add(0, height * .33, 0);
                v.leaf(base, bend, tip, t.scale(radius * .038), x.scale(.096), OCHRE, GOLD, IVORY, rise * .75f);
            }
            v.cut(base.add(0, height * .19, 0), cap, t.scale(.14), .39, 0x886144, IVORY, .83f * rise);
        }
        for (int i = 0; i < n; i++) {
            Vec3 x = radial(i * TURN / n);
            Vec3 at = x.scale(radius * .85).add(0, height * .504, 0);
            float glint = .66f + .32f * smooth(1 - Math.abs(crest - .53f) * 5);
            v.tile(AncientPrism.AEGIS, at, x.cross(UP).scale(radius * .108),
                    UP.scale(height * .108).subtract(x.scale(.2)), 0xFFE8AC, glint * rise);
        }
    }

    /** Only the actual rebirth trigger unfolds the paired pinions. */
    static void rise(AncientInlay v, float age, float height, Vec3 side, float alpha) {
        float open = smooth(age / 6), loft = smooth((age - 7) / 17);
        int count = v.detail > .5f ? 6 : 4;
        Vec3 axis = side.cross(UP);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 out = side.scale(sign);
            Vec3 root = UP.scale(height * .49 + loft * .98).add(out.scale(.23)).add(axis.scale(.08));
            Vec3 shoulder = root.add(out.scale(.49 * open)).add(0, height * .33, 0);
            for (int i = 0; i < count; i++) {
                double f = i / (count - 1d);
                Vec3 toe = root.lerp(shoulder, .67 * f);
                Vec3 tip = root.add(out.scale(open * (.97 + .56 * f + .23 * Math.sin(f * Math.PI))))
                        .add(0, -.48 + 1.94 * f + .66 * loft, 0).add(axis.scale(.42 * (1 - f)));
                Vec3 bend = toe.lerp(tip, .59).add(0, -.26 + .34 * f, 0);
                v.leaf(toe, bend, tip, UP.scale(open * .153).subtract(out.scale(.057 * f)), axis.scale(.085),
                        0xAD713E, f < .35 ? GOLD : 0xFFF0C9, IVORY, alpha * open * .95f);
            }
            v.cut(root, shoulder, out.scale(.11 * open), .55, OCHRE, IVORY, alpha * open);
        }
    }
}
