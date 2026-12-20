package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;
import static com.example.akaishi.forbidden.visual.api.math.VisualMath.mixRgb;

/** Folded air fronts in the existing strike, screen and traversal hosts. */
final class AncientZephyr {
    private static final int SHADE = 0x195477, BODY = 0x52D5E6, EDGE = 0xE9FFFF;
    private AncientZephyr() { }

    private static Vec3 polar(Vec3 x, Vec3 y, double angle) {
        return x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
    }

    /** Three hollow scallops roll outwards, with their heels behind the displaced chest. */
    static void repulse(AncientInlay v, Vec3 axis, float radius, double bend, float age, float alpha, int ink) {
        Vec3 x = side(axis), y = x.cross(axis);
        float peel = smooth((age - 1.1f) / 4.9f);
        int count = v.detail > .5f ? 7 : 4;
        for (int j = 0; j < 3; j++) {
            double spin = j * TURN / 3 + .64 * peel;
            Vec3 old = Vec3.ZERO, w = Vec3.ZERO, ridge = Vec3.ZERO;
            for (int i = 0; i <= count; i++) {
                double t = 2d * i / count - 1, weight = (1 - t * t) * (1 - .38 * t);
                Vec3 radial = polar(x, y, spin + t * .94);
                Vec3 at = radial.scale(radius * (.79 + .19 * peel + .08 * t))
                        .subtract(axis.scale(bend * (.1 + .93 * t * t + .24 * t)));
                Vec3 nextW = radial.scale(radius * .19).add(axis.scale(bend * .27)).scale(weight);
                Vec3 nextR = axis.scale(bend * .2 * weight);
                if (i > 0) v.solid().fold(old, w, ridge, at, nextW, nextR, SHADE, ink, EDGE, alpha, alpha);
                old = at;
                w = nextW;
                ridge = nextR;
            }
            if (v.detail > .5f) {
                Vec3 r = polar(x, y, spin);
                Vec3 mid = r.scale(radius * (.5 + .34 * peel)).subtract(axis.scale(bend * .47));
                Vec3 span = r.cross(axis).scale(.38 * radius);
                v.leaf(mid.subtract(span), mid.add(axis.scale(bend * .55)), mid.add(span),
                        r.scale(.065 * radius), axis.scale(.036), SHADE, BODY, EDGE, .84f * alpha);
            }
        }
    }

    /** The hook seats coincide with the two returning ribbon tips. */
    static void pull(AncientInlay v, Vec3 axis, Vec3 radial, float half, float front, float alpha, int ink) {
        double spread = half * (1 - front) * .69;
        double size = Math.min(.53, half * 1.34) * (1 - .59 * front);
        Vec3 normal = radial.cross(axis);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 r = radial.scale(s), at = r.scale(spread), across = r.scale(size);
            Vec3 back = at.subtract(axis.scale(.88 * size)).add(across.scale(.29));
            Vec3 point = at.add(axis.scale(.36 * size)).subtract(across.scale(.37));
            Vec3 knee = at.add(across.scale(.76)).add(axis.scale(.14 * size));
            v.leaf(back, knee.add(across.scale(.64)), point, r.add(axis).scale(.22 * size),
                    normal.scale(.17 * size), SHADE, ink, EDGE, alpha);
            v.solid().gem(knee, point, axis.scale(.19 * size), normal.scale(.13 * size),
                    .31, SHADE, EDGE, alpha);
            v.cut(back, at, normal.scale(.15 * size), .72, 0xAC693A, 0xFFE599, alpha);
        }
        for (int s = -1; s <= 1; s += 2) {
            v.tile(AncientPrism.CROOK, radial.scale(s * (spread + size * .23)),
                    radial.scale(s * size * .73), axis.scale(size * .88), EDGE, .72f * alpha);
        }
    }

    /** A flared, fluted bell follows the first travelling ring, always between the two endpoints. */
    static void sonic(AncientInlay v, Vec3 axis, double distance, double length, float age, int ink) {
        if (distance <= 0 || distance >= length) return;
        float a = smooth((float) distance / .7f) * smooth((float) (length - distance) / 1.5f);
        Vec3 x = side(axis), y = x.cross(axis);
        double radius = .45 + .03 * age, depth = Math.min(distance, 1.55);
        int n = v.detail > .5f ? 8 : 5;
        for (int i = 0; i < n; i++) {
            Vec3 r = polar(x, y, i * TURN / n + .2 * age);
            Vec3 tangent = r.cross(axis).scale(Math.tan(Math.PI / n) * radius);
            Vec3 bell = r.scale(radius);
            Vec3 lip = r.scale(.8 * radius).subtract(axis.scale(depth * .23));
            Vec3 heel = r.scale(.27 * radius).subtract(axis.scale(depth * (.82 + .16 * (i & 1))));
            Vec3 ridge = r.scale(.11 * radius);
            v.solid().fold(heel, Vec3.ZERO, Vec3.ZERO, lip, tangent.scale(.67), ridge,
                    SHADE, ink, EDGE, .08f * a, .68f * a);
            v.solid().fold(lip, tangent.scale(.67), ridge, bell, tangent.scale(.92), ridge.scale(.25),
                    BODY, EDGE, ink, .68f * a, .94f * a);
        }
    }

    static void wallEcho(AncientInlay v, Vec3 normal, float size, float age, int ink) {
        Vec3 x = side(normal), y = x.cross(normal);
        float spread = smooth(age / 6), a = pulse(age, .5f, 2, 9);
        int n = v.detail > .5f ? 7 : 4;
        for (int i = 0; i < n; i++) {
            Vec3 r = polar(x, y, TURN * i / n + .3 * spread);
            Vec3 p = r.scale(size * (.18 + .83 * spread));
            Vec3 end = p.add(normal.scale(size * (.41 + .58 * spread)))
                    .add(r.scale(size * (.63 + .28 * (i & 1))));
            v.leaf(p, p.add(normal.scale(size * .64)), end, r.cross(normal).scale(.15 * size),
                    r.scale(.08 * size), SHADE, ink, EDGE, a);
        }
    }

    /** Each corner of the square is reefed around a hinged cleat. */
    static void screenFacets(AncientInlay v, Vec3 normal, Vec3 axis, Vec3 up, double half, float age,
                             float alpha, int ink) {
        for (int i = 0; i < 4; i++) {
            double angle = i * TURN / 4;
            Vec3 x = polar(axis, up, angle).scale(half), y = polar(axis, up, angle + Math.PI * .5).scale(half);
            Vec3 corner = x.add(y).scale(.96);
            double wind = .5 + .5 * Math.sin(age * .18 + i * 1.9);
            Vec3 tail = y.scale(.91).subtract(x.scale(.12 + .27 * wind));
            Vec3 fold = x.scale(.77).add(y.scale(.74)).add(normal.scale(.12 * wind));
            v.leaf(tail, x.scale(.44).add(y.scale(1.025)), fold, y.scale(.078),
                    normal.scale(.11 + .05 * wind), SHADE, ink, EDGE, alpha);
            v.leaf(corner, x.scale(.99).add(y.scale(.55)), x.scale(.78).add(y.scale(.36)),
                    x.scale(.079), normal.scale(-.096), SHADE, BODY, EDGE, alpha);
            v.cut(fold.scale(.9), corner, x.subtract(y).scale(.075), .61, 0x29607C, EDGE, alpha);
        }
    }

    static void screenFoil(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 normal,
                           Vec3 axis, Vec3 up, double half, float alpha) {
        for (int i = 0; i < 4; i++) {
            double angle = i * TURN / 4;
            Vec3 x = polar(axis, up, angle).scale(half), y = polar(axis, up, angle + Math.PI * .5).scale(half);
            Vec3 at = center.add(x.scale(.54)).add(y.scale(.67)).add(normal.scale(.03));
            AncientPrism.GALE.plane(out, view, camera, at, x.scale(.39), y.scale(.26), alpha * .82f, EDGE);
        }
    }

    /** The departing leaves tuck in. At the destination they split and curl out. */
    static void blinkFacets(AncientInlay v, Vec3 direction, boolean arrival, float age, float open, int ink) {
        if (open < .01f) return;
        Vec3 toEye = new Vec3(v.eye.x, 0, v.eye.z);
        Vec3 x = toEye.lengthSqr() < 1e-6 ? side(direction) : UP.cross(toEye).normalize();
        Vec3 z = x.cross(UP);
        float progress = smooth((age - (arrival ? 2 : 0)) / 8);
        double curl = arrival ? progress : 1 - progress;
        double height = arrival ? 1.9 : 2.1;
        Vec3 crown = UP.scale(height);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 edge = x.scale(s * (.19 + .52 * curl) * open);
            Vec3 lip = edge.add(z.scale(.48 * (curl - .5) * s));
            Vec3 mid = crown.scale(.5).add(lip);
            Vec3 heel = edge.scale(.08).add(0, .03, 0);
            Vec3 peak = crown.subtract(edge.scale(.12));
            v.leaf(heel, mid.add(edge.scale(.77)), peak, x.scale(s * .15 * open), z.scale(.12),
                    SHADE, ink, EDGE, open);
            if (v.detail > .5f) {
                Vec3 hinge = mid.add(z.scale(.07));
                for (int j = 0; j < 3; j++) {
                    Vec3 root = hinge.add(0, (.24 - .21 * j) * (arrival ? 1 : -1), 0);
                    Vec3 tip = root.add(edge.scale(.62 - .12 * j))
                            .add(0, (.65 - j * .09) * (arrival ? 1 : -1), 0);
                    v.leaf(root, root.lerp(tip, .56).add(edge.scale(.36)), tip, x.scale(s * .066),
                            z.scale(.062), SHADE, BODY, EDGE, .83f * open);
                }
            }
        }
    }

    static void blinkFoil(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 feet,
                          Vec3 direction, boolean arrival, float age, float open) {
        if (open < .01f) return;
        Vec3 toEye = camera.subtract(feet);
        Vec3 x = toEye.lengthSqr() < 1e-6 ? side(direction) : UP.cross(toEye).normalize();
        float progress = smooth((age - (arrival ? 2 : 0)) / 8);
        double curl = arrival ? progress : 1 - progress;
        Vec3 crown = UP.scale(arrival ? 1.9 : 2.1);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 at = crown.scale(.45).add(x.scale(s * (.19 + .52 * curl) * open));
            AncientPrism.FEATHER.plane(out, view, camera, feet.add(at), x.scale(.19 * s * open),
                    UP.scale(arrival ? .49 : -.49), .79f * open, EDGE);
        }
    }

    /** The two shuttles sit on their actual bow splines, banking with the derivative. */
    static void swap(AncientInlay v, Vec3 path, float bow, float age, float from, float to, int ink) {
        if (path.lengthSqr() < .01 || age >= 5) return;
        float t = smooth(age / 3f);
        float a = pulse(age, .7f, 2.85f, 5) * (from + (to - from) * t);
        Vec3 lateral = side(path.normalize()).scale(bow);
        Vec3 p = path.scale(t).add(lateral.scale(Math.sin(Math.PI * t))).add(0, .9, 0);
        Vec3 along = path.add(lateral.scale(Math.PI * Math.cos(Math.PI * t))).normalize();
        Vec3 x = side(along), up = x.cross(along);
        Vec3 heel = p.subtract(along.scale(.53)), tip = p.add(along.scale(.13));
        v.solid().gem(heel, tip, x.scale(.156), up.scale(.187), .52, 0x3C3A7B, ink, a);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 fin = up.scale(s * (.18 + .19 * smooth(age / 2)));
            Vec3 seat = p.subtract(along.scale(.17));
            v.leaf(seat, seat.add(fin), heel.add(fin).subtract(along.scale(.19)),
                    up.scale(.09 * s), x.scale(.092), 0x625193, 0xE3CAFF, EDGE, a);
            if (v.detail > .5f) v.cut(seat, heel.add(x.scale(s * .28)), up.scale(.057), .34,
                    0xA36541, 0xFFD785, a);
        }
    }

    /** A bank of rising acoustic facets follows the leading edge of the sonar. */
    static void echo(AncientInlay v, float radius, float spin, float age, float fade, int ink) {
        int n = v.detail > .5f ? 16 : 8;
        double width = Math.min(.43, radius * .16);
        for (int i = 0; i < n; i++) {
            double angle = i * TURN / n + spin;
            Vec3 r = radial(angle), tangent = r.cross(UP);
            Vec3 at = r.scale(radius), span = tangent.scale(Math.tan(Math.PI / n) * radius * .91);
            double height = (.24 + .19 * Math.sin(age * .69 - i * TURN * 4 / n)) * Math.min(1, radius);
            Vec3 ridge = UP.scale(height);
            Vec3 inner = r.scale(width);
            Vec3 crest = at.add(ridge);
            v.solid().fold(at.subtract(span), Vec3.ZERO, Vec3.ZERO, at, inner, ridge, SHADE, ink,
                    EDGE, .17f * fade, .88f * fade);
            v.solid().fold(at, inner, ridge, at.add(span), Vec3.ZERO, Vec3.ZERO, SHADE, ink,
                    EDGE, .88f * fade, .17f * fade);
            if (v.detail > .5f) {
                Vec3 seat = at.subtract(inner.scale(.66));
                Vec3 bow = span.scale(.96);
                v.leaf(seat.subtract(bow), seat.add(ridge.scale(1.34)), seat.add(bow),
                        r.scale(width * .18), ridge.scale(.34), SHADE, BODY, EDGE, .75f * fade);
            }
            if ((i & 1) == 0 && v.detail > .5f) {
                v.cut(crest, crest.add(0, height * .67, 0), tangent.scale(width * .15), .22, BODY, EDGE, fade);
            }
        }
    }

    /** A blink of the lids replaces the tracking reticle. Keep the iris planar to the observer. */
    static void mark(AncientInlay v, Vec3 feet, double radius, double turn, double now, float age, float alpha, int ink) {
        Vec3 n = v.eye.normalize(), x = side(n), y = x.cross(n);
        float lock = smooth(age / 4), a = alpha * smooth(age / 1.5f);
        double half = .34 * (1.39 - .39 * lock);
        double aperture = (.12 + .88 * lock) * (.945 + .055 * Math.sin(now * .15));
        Vec3 edge = x.scale(half);
        int light = mixRgb(ink, 0xEADFFF, .64f);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 arc = y.scale(s * half * aperture);
            v.leaf(edge.scale(-1), arc, edge, y.scale(.112 * half * s), n.scale(.026),
                    0x46315E, light, EDGE, a);
            if (v.detail > .5f) {
                Vec3 hinge = edge.scale(s * .79);
                v.cut(hinge, hinge.add(x.scale(s * .13)).add(y.scale(.09)), y.scale(.029), .27,
                        0xAA6143, 0xFFDD89, a);
            }
        }
        Vec3 lens = y.scale(half * .39 * aperture);
        v.solid().gem(lens.scale(-1), lens, edge.scale(.225), n.scale(.079), .47, 0x231544, 0xB990FF, a);
        v.cut(n.scale(.084).subtract(lens.scale(.51)), n.scale(.084).add(lens.scale(.61)),
                edge.scale(.052), .55, 0xE08B44, 0xFFFFBF, a * lock);
        for (int i = 0; i < 4; i++) {
            Vec3 r = radial(turn + i * TURN / 4);
            Vec3 t = r.cross(UP).scale(radius * .42);
            Vec3 p = feet.add(r.scale(radius * .88));
            v.leaf(p.subtract(t), feet.add(r.scale(radius * 1.14)), p.add(t), r.scale(radius * .091),
                    UP.scale(.057), 0x4C3B7C, ink, EDGE, .68f * alpha * lock);
        }
        if (v.detail > .5f) v.tile(AncientPrism.LID, n.scale(-.03), edge.scale(1.2),
                y.scale(.31 * aperture), light, a * .58f);
    }

    /** A suspended lantern, with the old optical glow left inside the cage. */
    static void lamp(AncientInlay v, float age, float scale, float warning, int ink) {
        float a = scale * warning;
        Vec3 top = UP.scale(.215 * scale), bottom = top.scale(-1);
        Vec3 r = radial(age * .039).scale(.12 * scale);
        v.solid().gem(bottom, top, r, r.cross(UP), .48, 0xF68D36, 0xFFFAC3, a);
        v.cut(top.scale(.82), top.scale(1.58), r.scale(.71), .39, 0xA75323, 0xFFDC80, a);
        v.cut(bottom.scale(1.65), bottom.scale(.82), r.scale(.84), .69, 0x8B4131, 0xFFD674, a);
        int count = v.detail > .5f ? 4 : 3;
        for (int i = 0; i < count; i++) {
            Vec3 x = radial(age * .039 + TURN * i / count);
            Vec3 y = x.cross(UP);
            Vec3 outer = x.scale(.239 * scale).add(0, -.049 * scale, 0);
            v.leaf(bottom.scale(1.19), x.scale(.24 * scale).add(0, -.16 * scale, 0), outer,
                    y.scale(.058 * scale), x.scale(.047 * scale), 0x783D35, 0xF0A84D, 0xFFF8AD, a);
            v.leaf(outer, x.scale(.206 * scale).add(0, .15 * scale, 0), top.scale(1.25),
                    y.scale(.026 * scale), x.scale(.023 * scale), 0xA35A33, 0xFFE6A1, 0xFFF8C1, a);
            if (v.detail > .5f) v.cut(outer, outer.add(0, -.14 * scale, 0), y.scale(.038 * scale),
                    .25, 0xDA6337, ink, a);
        }
    }

    /** Eight articulated legs bite the cast circle and fold inward. No wall contact is inferred. */
    static void crawl(AncientInlay v, float radius, float spin, float age, float fade, int ink) {
        float close = smooth((age - 6) / 6), a = fade * smooth(age / 1.2f);
        for (int i = 0; i < 8; i++) {
            double angle = spin + TURN * (i + .5) / 8;
            Vec3 r = radial(angle), side = r.cross(UP);
            float rise = smooth((age - .38f * (i % 4)) / 3f);
            Vec3 base = r.scale(radius * .34).add(0, .1 + .35 * close, 0);
            Vec3 knee = r.scale(radius * (.72 - .28 * close)).add(side.scale((i % 2 == 0 ? .18 : -.18) * radius))
                    .add(0, (.24 + .17 * (i % 2)) * rise + .31 * close, 0);
            Vec3 toe = r.scale(radius * (1 - .47 * close)).add(0, .025 + .38 * close, 0);
            v.cut(base, knee, side.scale(radius * .074), .67, 0x174452, ink, a);
            v.leaf(knee, toe.add(0, .21 * rise, 0), toe, side.scale(.051 * radius),
                    r.scale(.046), 0x283D68, ink, 0xDBFFB4, a);
            if (v.detail > .5f)
                v.cut(knee.add(0, -.066, 0), knee.add(0, .072, 0), side.scale(.061 * radius),
                        .65, 0x42734C, 0xE1FF9A, a * rise);
        }
    }
}
