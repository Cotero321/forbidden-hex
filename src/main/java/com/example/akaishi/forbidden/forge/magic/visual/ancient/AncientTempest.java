package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import net.minecraft.world.phys.Vec3;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;
import static com.example.akaishi.forbidden.visual.api.math.VisualMath.mixRgb;

/** Transient volume around real discharges, fields and summons. All positions are host-relative. */
final class AncientTempest {
    private AncientTempest() {}

    /** A return stroke follows the existing branch, with extruded corners and a brief terminal spray. */
    static void discharge(AncientInlay g, Vec3[] points, int step, float age, float fade,
                          boolean thunder, boolean arrived) {
        if (fade <= .015f || points.length < 2) return;
        int end = points.length - 1;
        int dark = thunder ? 0x643FD7 : 0x136BA7, body = thunder ? 0xC296FF : 0x5BECF9;
        double width = thunder ? .106 : .065;
        double radius = width * (.65 + .35 * Math.cos((age - 2.6) * 2.4));
        Vec3 axis = points[end].subtract(points[0]).normalize();
        if (axis.lengthSqr() < .01) return;
        Vec3 x = side(axis), y = axis.cross(x);
        AncientFacets f = g.solid();
        Vec3 before = Vec3.ZERO, crest = Vec3.ZERO;
        for (int i = step; i <= end; i += step) {
            Vec3 p = points[i - step], q = points[i];
            Vec3 shoulder = i == end ? Vec3.ZERO : points[i + step].lerp(p, .5).subtract(q).scale(-.44);
            Vec3 w = x.scale(radius).add(shoulder.scale(.41)), r = y.scale(radius);
            f.fold(p, before, crest, q, w, r, dark, body, 0xF8FFFF, .71f * fade, .83f * fade);
            if (i != end && i / step % 3 == 1 && g.detail > .5f) {
                Vec3 elbow = q.subtract(shoulder.scale(.3));
                Vec3 fang = q.add(shoulder.scale(1.32)).add(axis.scale(-width * 1.56));
                g.cut(elbow, fang, y.scale(width * .59), .38, dark, body, fade);
            }
            before = w;
            crest = r;
        }
        if (!arrived) return;
        float t = (age - (thunder ? 0 : 1.5f)) / (thunder ? 6 : 4);
        if (t < 0) return;
        float alpha = pulse(t + .035f, .11f, .39f, 1);
        if (alpha < .015f) return;
        int n = g.detail > .5f ? 7 : 4;
        Vec3 target = points[end];
        for (int i = 0; i < n; i++) {
            double a = TURN * i / n + .44 + t * .61;
            Vec3 out = x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));
            Vec3 flank = axis.cross(out);
            double length = (.31 + .56 * Math.sqrt(t)) * (.81 + .24 * Math.cos(i * 7.97)) * (thunder ? 1.36 : .86);
            Vec3 base = target.add(out.scale(length * (.05 + t * .57)));
            Vec3 tip = target.add(out.scale(length)).subtract(axis.scale((.22 + .1 * (i % 3)) * length));
            Vec3 joint = base.lerp(tip, .57).add(flank.scale(length * .19));
            g.cut(base, joint, flank.scale(.073 * alpha), .71, body, 0xE5FFFF, alpha);
            g.cut(joint, tip, flank.scale(.048 * alpha), .17, dark, body, alpha);
        }
        if (!thunder && end >= 8) {
            // Pick a distinct elbow from each half. Leave the straight runs and terminal spark clear.
            for (int half = 0; half < (g.detail > .5f ? 2 : 1); half++) {
                int best = -1;
                double score = .03;
                for (int i = 2 + half * end / 2; i < (half + 1) * end / 2 - 1; i++) {
                    Vec3 incoming = points[i].subtract(points[i - 1]).normalize();
                    Vec3 outgoing = points[i + 1].subtract(points[i]).normalize();
                    double bend = 1 - incoming.dot(outgoing);
                    if (bend > score) {
                        score = bend;
                        best = i;
                    }
                }
                if (best < 0) continue;
                Vec3 corner = points[best];
                Vec3 reach = points[best + 1].subtract(points[best - 1]).scale(half == 0 ? .67 : .48);
                Vec3 kick = corner.subtract(points[best - 1].lerp(points[best + 1], .5));
                Vec3 across = reach.cross(g.eye.subtract(corner)).normalize();
                if (across.dot(kick) < 0) across = across.scale(-1);
                float sweep = (float) best / end - 1 + t * 2.4f;
                float light = (float) Math.exp(-sweep * sweep * 10);
                double h = Math.min(.29, reach.length() * .53);
                g.tile(AncientPrism.FORKED, corner, reach.add(kick.scale(.49)), across.scale(h),
                        0xA2F4FF, alpha * ((half == 0 ? .41f : .22f) + .43f * light));
            }
        }
    }

    /** A pair of notched wings opens in the summoning column, then shreds from the outer tips. */
    static void summon(AncientInlay g, float age, float fade, int seed) {
        float out = smooth((age - .32f) / 4.7f), fold = smooth((age - 6) / 5);
        float alpha = out * (1 - fold) * fade;
        if (alpha < .01f) return;
        Vec3 across = radial(seed * .29 + age * .039);
        Vec3 back = across.cross(UP);
        Vec3 root = UP.scale(.19 + out * .73 + fold * .39);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 side = across.scale(sign * out);
            Vec3 shoulder = root.add(side.scale(.46)).add(0, .38 + .15 * fold, 0);
            Vec3 tip = root.add(side.scale(.83 + .34 * fold)).add(back.scale(.31)).add(0, .66, 0);
            g.cut(root, shoulder, back.scale(.072), .57, 0x30284A, 0x8DCBD9, alpha);
            g.cut(shoulder, tip, UP.scale(.08), .29, 0x322854, 0xBCEFF2, alpha);
            int n = g.detail > .5f ? 5 : 3;
            for (int j = 0; j < n; j++) {
                double k = (double) j / n;
                Vec3 start = root.lerp(shoulder, Math.min(1, k * 1.58)).lerp(tip, Math.max(0, k * 2 - 1));
                Vec3 point = root.add(side.scale(.28 + k * .78 + fold * .37)).add(back.scale(.28 + .24 * k))
                        .add(0, -.39 + k * k * .81 + fold * (.23 + k), 0);
                g.leaf(start, start.lerp(point, .57).add(side.scale(.19)), point,
                        side.scale(.13), back.scale(-.049), 0x27213B, 0x51467A, 0xA4E3E6, alpha * .94f);
            }
        }
    }

    /** Overlapping scales on the back of the existing dragon projectile. */
    static void scales(AncientInlay g, Vec3 head, Vec3 axis, float size, float age) {
        float alpha = smooth((age - .64f) / 1.83f);
        if (alpha <= .01f) return;
        Vec3 x = side(axis), y = axis.cross(x);
        int n = g.detail > .5f ? 7 : 4;
        for (int i = 0; i < n; i++) {
            double a = TURN * i / n + age * .22;
            Vec3 out = x.scale(Math.cos(a)).add(y.scale(Math.sin(a))).scale(size);
            Vec3 side = axis.cross(out);
            Vec3 root = head.add(axis.scale(.064 * size)).add(out.scale(.17));
            double sweep = .72 + .13 * Math.cos(a * 2 + age * .57);
            Vec3 tip = head.subtract(axis.scale(sweep * size)).add(out.scale(.31 + .071 * Math.sin(3 * a)));
            Vec3 joint = root.lerp(tip, .49).add(out.scale(.237)).add(side.scale(.20));
            g.leaf(root, joint, tip, side.scale(.117), out.scale(.073), 0x481A75, 0x9735AA, 0xFFAAEB, alpha);
        }
    }

    /** Broken transverse cuts peel back from the real contact, never from an empty ray. */
    static void unmake(AncientInlay g, Vec3 axis, double time, float charge, float fade, int ink) {
        if (fade <= .01f) return;
        Vec3 x = side(axis), y = axis.cross(x);
        int n = g.detail > .5f ? 11 : 6;
        int dark = mixRgb(ink, 0x301038, .48f);
        for (int i = 0; i < n; i++) {
            double cycle = time * .146 + i * .618;
            double t = cycle - Math.floor(cycle);
            double a = i * 2.4 + t * .54;
            Vec3 out = x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));
            Vec3 sweep = out.cross(axis);
            Vec3 center = out.scale(.108 + (.46 + .21 * charge) * t)
                    .subtract(axis.scale(.07 + t * t * (.35 + .17 * (i % 4))));
            double size = .098 * (1 + .39 * charge) * (1 - t * .65);
            float opacity = fade * pulse((float) t, .13f, .59f, 1);
            Vec3 span = sweep.scale(Math.cos(a + t * 4)).add(axis.scale(Math.sin(a + t * 4))).scale(size);
            Vec3 outer = out.scale(size);
            Vec3 a0 = center.subtract(span).subtract(outer), a1 = center.add(span).subtract(outer);
            Vec3 b0 = center.subtract(span).add(outer), b1 = center.add(span).add(outer);
            g.solid().face(a0, a1, b1, b0, 0xF6E9FF, 0xF6E9FF, ink, dark, opacity, opacity);
            Vec3 bevel = axis.scale(size * .57);
            g.solid().face(b0, b1, b1.add(bevel), b0.add(bevel), ink, ink, dark, dark, opacity, opacity);
            g.solid().face(b1, a1, a1.add(bevel), b1.add(bevel), dark, ink, ink, dark, opacity, opacity);
        }
    }

    /** Cold rolling underside of the thunderhead. No ground path before a server strike. */
    static void wallCloud(AncientInlay g, Vec3 center, double size, double angle, float fade, float charge) {
        int count = g.detail > .5f ? 8 : 5;
        for (int i = 0; i < count; i++) {
            double a = angle + TURN * i / count;
            Vec3 dir = radial(a), flank = dir.cross(UP);
            Vec3 base = center.add(dir.scale(size * (.62 + .14 * Math.cos(i * 7.4)))).add(0, -.28 * size, 0);
            Vec3 sweep = base.add(flank.scale(.76 * size)).add(0, -.48 * size, 0);
            Vec3 tip = center.add(radial(a + .98).scale(size * (1.38 + .33 * Math.sin(i * 8.67))));
            g.leaf(base, sweep, tip, dir.scale(.34 * size), UP.scale(-.15 * size),
                    0x282440, 0x433A6B, mixRgb(0x7962A5, 0xECCBFF, charge), .79f * fade);
            if (charge > .01f && (i & 1) == 0)
                g.cut(sweep, base.lerp(center, .49).add(0, -.52 * size, 0),
                        dir.scale(.11 * size), .46, 0x5333A7, 0xDAD8FF, charge * fade);
        }
    }

    /** An inclined, broken accretion sheet around the same centre as the scene lens. */
    static void accretion(AncientInlay g, Vec3 center, float reach, float scale, float age, int seed) {
        if (scale < .03f) return;
        Vec3 x = radial(seed * .17), z = x.cross(UP).scale(.944).add(0, .33, 0);
        int n = g.detail > .5f ? 8 : 5, segments = g.detail > .5f ? 7 : 4;
        for (int i = 0; i < n; i++) {
            double phase = TURN * i / n - age * .086;
            Vec3 last = null, w = Vec3.ZERO, r = Vec3.ZERO;
            for (int j = 0; j <= segments; j++) {
                double t = (double) j / segments, a = phase - t * 1.39;
                Vec3 out = x.scale(Math.cos(a)).add(z.scale(Math.sin(a)));
                double d = (.64 + (1 - t) * (.49 + .21 * Math.sin(i * 5.12))) * scale;
                double k = Math.sin(Math.PI * t) * scale;
                Vec3 at = center.add(out.scale(d)), next = out.scale(.185 * k), lip = UP.scale(.061 * k);
                if (j > 0) g.solid().fold(last, w, r, at, next, lip, 0x352055, 0x9366D9,
                        i % 3 == 0 ? 0xFFE1FF : 0xACCAFF, .66f * scale, .83f * scale);
                last = at;
                w = next;
                r = lip;
            }
            double cycle = age * .026 + i * .618, t = cycle - Math.floor(cycle);
            float opacity = scale * pulse((float) t, .14f, .81f, 1);
            double radius = reach * .76 * (1 - t) + .38 * scale;
            Vec3 dir = radial(phase - 3 * t * t), tangent = dir.cross(UP);
            Vec3 chunk = dir.scale(radius).add(0, .16 + scale * Math.sin(Math.PI * t) * (.55 + .14 * (i % 4)), 0);
            Vec3 longAxis = tangent.scale(Math.cos(age * .14 + i)).add(UP.scale(Math.sin(age * .14 + i)));
            g.cut(chunk, chunk.add(longAxis.scale(.28 * scale)), dir.scale(.13 * scale), .57,
                    0x2F243C, 0xC89AEC, opacity);
        }
    }

    /** Three torn sails spiral through the hollow cyclone. A split crest marks the moving top. */
    static void cyclone(AncientInlay g, float age, float open, double spin, int ink) {
        int n = g.detail > .5f ? 3 : 2, steps = g.detail > .5f ? 14 : 8;
        Vec3 sway = new Vec3(.15 * Math.sin(age * .1), 0, .15 * Math.cos(age * .13));
        for (int i = 0; i < n; i++) {
            double phase = spin + TURN * i / n + age * .16;
            Vec3 last = null, w = Vec3.ZERO, ridge = Vec3.ZERO;
            for (int j = 0; j <= steps; j++) {
                double t = (double) j / steps;
                Vec3 out = radial(phase + 4.9 * t - .51 * t * t);
                double k = Math.sin(Math.PI * t) * (.64 + .36 * Math.sin(phase + t * 9)) * open;
                double r = (.52 + .96 * t * t) * open;
                Vec3 p = out.scale(r).add(sway.scale(t)).add(0, (.07 + 2.51 * t) * open, 0);
                Vec3 span = UP.scale(.32 * k).subtract(out.scale(.28 * k));
                Vec3 keel = out.scale(.14 * k);
                if (j > 0) g.solid().fold(last, w, ridge, p, span, keel, 0x482D99,
                        mixRgb(ink, 0x8859ED, .46f), 0xD9F7FF, .56f * open, .75f * open);
                last = p;
                w = span;
                ridge = keel;
            }
        }
        for (int i = 0; i < 2 * n; i++) {
            double a = spin + age * .16 + TURN * i / (2 * n);
            Vec3 out = radial(a), tangent = out.cross(UP);
            Vec3 at = out.scale(1.44 * open).add(sway).add(0, open * (2.3 + .19 * Math.sin(a * 3)), 0);
            g.tile(AncientPrism.GALE, at, tangent.scale(.72 * open).add(0, .23 * open, 0),
                    UP.scale(.51 * open), 0xBBD3FF, .76f * open);
        }
    }
}
