package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import net.minecraft.world.phys.Vec3;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;
import static com.example.akaishi.forbidden.visual.api.math.VisualMath.mixRgb;

/** Cut obsidian, guard crests and living seeds. The owning spell supplies every confirmed anchor. */
final class AncientSplinters {
    private static final int ORE = 0x472D30, COPPER = 0xD88043, HONEY = 0xFFD282, LIGHT = 0xFFF4C5;
    private static final int INK = 0x44296D, LILAC = 0xB78BFA, PEARL = 0xFFE6FF;
    private static final int STEM = 0x166348, LEAF = 0x8ADB55, LIFE = 0xF4FFA1;
    private AncientSplinters() { }

    private static Vec3 spoke(Vec3 x, Vec3 y, double angle) {
        return x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
    }

    /** The two oblique flukes of the armour piercer end behind the confirmed tip. */
    static void piercer(AncientInlay v, Vec3 span, float age, int ink) {
        double size = Math.min(1, span.length() / 1.15);
        if (size < .03) return;
        Vec3 axis = span.normalize(), x = side(axis), y = x.cross(axis);
        Vec3 heel = axis.scale(-1.11 * size), neck = axis.scale(-.42 * size);
        float a = pulse(age, .78f, 4, 6);
        v.solid().gem(heel, Vec3.ZERO, x.scale(.144 * size), y.scale(.13 * size),
                .61, ORE, mixRgb(ink, HONEY, .72f), a);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 barb = spoke(x, y, .35 + age * .28).scale(s * size);
            Vec3 edge = barb.cross(axis);
            Vec3 seat = neck.add(barb.scale(.105));
            Vec3 rear = heel.add(barb.scale(.295));
            v.leaf(seat, seat.add(barb.scale(.27)).subtract(axis.scale(.09 * size)), rear,
                    barb.scale(.072), edge.scale(.064), ORE, COPPER, HONEY, a);
            if (v.detail > .5f)
                v.cut(neck.add(edge.scale(.127)), axis.scale(-.1 * size), barb.scale(.034), .23,
                        COPPER, LIGHT, a);
        }
    }

    /** Alternating split scales peel apart on the chest, outside a clear, jagged fissure. */
    static void cuirass(AncientInlay v, float half, float open, float alpha, double now) {
        Vec3 n = v.eye.normalize(), x = side(n), y = x.cross(n);
        double glow = .5 + .5 * Math.sin(now * TURN / 24);
        double gap = (.08 + .08 * glow) * open * half;
        for (int s = -1; s <= 1; s += 2) {
            Vec3 h = x.scale(s * half);
            Vec3 rim = h.scale(.75).add(y.scale(.45 * half));
            Vec3 peak = h.scale(.47).add(y.scale(.82 * half));
            Vec3 hem = h.scale(.16).subtract(y.scale(.83 * half));
            v.leaf(peak, rim.add(h.scale(.19)), hem, h.scale(.115), n.scale(.052),
                    ORE, COPPER, HONEY, alpha);
            for (int i = 0; i < 3; i++) {
                double k = i / 2d;
                Vec3 pin = y.scale(half * (.57 - .39 * i)).add(x.scale(s * gap + (i == 1 ? -.04 : .029)));
                Vec3 outer = h.scale(.72 - .24 * k).add(y.scale(half * (.48 - .41 * i)));
                Vec3 tooth = pin.add(y.scale(-.34 * half)).add(x.scale(i == 1 ? .048 : -.037));
                Vec3 ridge = outer.lerp(pin, .38).add(n.scale(.064));
                v.solid().face(pin, outer, tooth, ridge, HONEY, 0x83553E, ORE, COPPER, alpha, alpha);
                v.solid().face(pin, ridge, tooth, pin, LIGHT, COPPER, ORE, HONEY, alpha, alpha);
            }
        }
        if (v.detail > .5f)
            v.tile(AncientPrism.FAULT, n.scale(.073), x.scale(.52 * half), y.scale(.82 * half),
                    HONEY, alpha * (float) (.47 + .38 * glow));
    }

    /** Individual pulse selects handedness and the final heavy, three-sided ram. */
    static void ram(AncientInlay v, Vec3 span, int stab, float age, float alpha) {
        double k = Math.min(1, span.length() * .7) * (stab >= 2 ? 1.25 : .89);
        if (k < .03 || alpha < .01f) return;
        Vec3 axis = span.normalize(), x = side(axis), y = x.cross(axis);
        Vec3 foot = axis.scale(-1.05 * k);
        double spin = (stab == 1 ? -1 : 1) * (.68 + age * .17);
        int count = stab >= 2 ? 3 : 2;
        for (int i = 0; i < count; i++) {
            Vec3 r = spoke(x, y, spin + TURN * i / count);
            Vec3 tangent = r.cross(axis);
            Vec3 heel = foot.add(r.scale(.14 * k));
            Vec3 ridge = r.scale(.128 * k);
            Vec3 joint = axis.scale(-.53 * k).add(r.scale(.135 * k));
            v.solid().fold(heel, tangent.scale(.042 * k), Vec3.ZERO, joint, tangent.scale(.146 * k),
                    ridge, ORE, COPPER, HONEY, .45f * alpha, alpha);
            v.solid().fold(joint, tangent.scale(.146 * k), ridge, Vec3.ZERO, Vec3.ZERO,
                    Vec3.ZERO, ORE, 0xA5694F, LIGHT, alpha, alpha);
            if (v.detail > .5f)
                v.cut(heel, joint.add(ridge), tangent.scale(.041 * k), .78, 0xA43917, LIGHT, alpha);
        }
    }

    /** Deflected stone petals fold back on the shield. A bare contact sheds small fragments instead. */
    static void contact(AncientInlay v, Vec3 normal, boolean blocked, boolean third, float age, float spin) {
        float a = pulse(age, .4f, 2, 8);
        if (a < .01f) return;
        float spread = smooth(age / 6);
        double k = (third ? 1.3 : 1) * (.54 + .46 * smooth(age / 1.7f));
        Vec3 x = side(normal), y = x.cross(normal);
        int n = v.detail > .5f ? 6 : 4;
        for (int i = 0; i < n; i++) {
            Vec3 r = spoke(x, y, i * TURN / n + spin);
            Vec3 t = r.cross(normal);
            if (blocked) {
                Vec3 rim = r.scale(k * (.31 + .21 * spread));
                Vec3 base = rim.add(normal.scale(.064 * k));
                Vec3 edge = rim.add(r.scale(k * .129)).add(normal.scale(.21 * spread));
                Vec3 width = t.scale(.135 * k);
                v.solid().fold(base, width, normal.scale(.066), edge, width.scale(.58), normal.scale(.061),
                        0x423243, 0xD59763, LIGHT, a, a);
                if (third) v.cut(edge, edge.add(r.scale(.13 * k)).add(normal.scale(.122)),
                        t.scale(.049 * k), .25, COPPER, HONEY, a);
            } else {
                Vec3 at = r.scale(k * (.096 + spread * (.34 + .16 * (i & 1))))
                        .add(normal.scale(.24 * spread)).add(0, -.197 * spread * spread, 0);
                v.solid().gem(at, at.add(r.scale(.167 * k)).add(normal.scale(.069)),
                        t.scale(.069 * k), normal.scale(.058 * k), .34, ORE, i % 2 == 0 ? HONEY : COPPER, a);
            }
        }
        if (blocked && v.detail > .5f) v.tile(AncientPrism.AEGIS, normal.scale(.093),
                x.scale(.34 * k), y.scale(.39 * k), LIGHT, .79f * a);
    }

    /** The stance host has already turned its XY plane flat. Here -Z is altitude. */
    static void stance(AncientInlay v, float radius, float age, float alpha, boolean opening) {
        Vec3 up = Z.scale(-1);
        float fan = opening ? smooth(age / 6) : 1;
        for (int i = 0; i < 4; i++) {
            Vec3 r = spoke(X, UP, i * TURN / 4 + Math.PI / 4);
            Vec3 tangent = r.cross(up);
            Vec3 at = r.scale(.91 * radius);
            Vec3 point = at.add(up.scale(radius * (.12 + .33 * (1 - fan)))).add(r.scale(radius * .15));
            Vec3 seat = at.subtract(r.scale(.26 * radius));
            v.solid().gem(seat, point, tangent.scale(radius * .125), up.scale(radius * .067),
                    .6, INK, LILAC, alpha);
            for (int s = -1; s <= 1; s += 2) {
                Vec3 h = tangent.scale(s * radius);
                Vec3 tip = at.subtract(r.scale(radius * .18)).add(h.scale(.49 * fan)).add(up.scale(.047));
                v.leaf(at, at.add(h.scale(.283)).add(up.scale(.18 * fan)), tip,
                        r.scale(radius * .067), up.scale(.061), INK, LILAC, PEARL, alpha);
            }
        }
        if (opening && v.detail > .5f) for (int i = 0; i < 4; i++) {
            Vec3 r = spoke(X, UP, i * TURN / 4 + Math.PI / 4);
            v.tile(AncientPrism.SABRE, r.scale(.91 * radius).add(up.scale(.144)),
                    r.cross(up).scale(.228 * radius), r.scale(.253 * radius), PEARL, .88f * alpha);
        }
    }

    static void commit(AncientInlay v, Vec3 axis, float age, float alpha) {
        if (axis.lengthSqr() < .5 || alpha < .01f) return;
        Vec3 x = side(axis), y = x.cross(axis);
        float split = smooth(age / 5);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 along = x.scale(.615 * sign).add(y.scale(.788));
            Vec3 wide = axis.cross(along);
            Vec3 shift = axis.scale(.126).add(wide.scale(.073 * sign * split));
            Vec3 half = along.scale(.63 + .064 * age);
            v.leaf(shift.subtract(half).add(axis.scale(.219)), shift.subtract(axis.scale(.13)),
                    shift.add(half).add(axis.scale(.219)), wide.scale(sign * .146), axis.scale(.069),
                    INK, LILAC, PEARL, alpha);
            if (v.detail > .5f) {
                Vec3 curve = wide.scale(sign * (.29 + .24 * split));
                Vec3 heel = shift.subtract(half.scale(.79));
                Vec3 tip = shift.add(half.scale(.86));
                v.leaf(heel, heel.add(curve.scale(1.41)).add(half.scale(.59)), shift.add(curve.scale(.82)),
                        along.scale(.071), axis.scale(.057), 0x542170, 0xDA78FD, PEARL, alpha * .81f);
                v.leaf(shift.add(curve.scale(.82)), tip.add(curve.scale(.47)).subtract(half.scale(.23)), tip,
                        wide.scale(.069 * sign), axis.scale(.044), INK, LILAC, PEARL, alpha * .84f);
            }
            for (int j = -1; j <= 1; j += 2) {
                Vec3 anchor = shift.add(half.scale(j * (.27 + .47 * split)));
                v.cut(anchor, anchor.add(wide.scale(.286 * j)).add(along.scale(.135 * j)),
                        along.scale(.074), .33, INK, 0xF9B5FF, alpha * split);
            }
        }
    }

    /** The tip only flowers on a confirmed increase in health. */
    static void bloom(AncientInlay v, Vec3 at, float size, float unfold, float alpha) {
        Vec3 n = v.eye.subtract(at).normalize();
        if (n.lengthSqr() < .5 || size < .006f) return;
        Vec3 x = side(n), y = x.cross(n);
        Vec3 heart = at.add(y.scale(.21 * size));
        v.solid().gem(at.subtract(y.scale(.19 * size)), heart.add(y.scale(.72 * size)),
                x.scale(.24 * size), n.scale(.21 * size), .39, 0xCD9135, LIFE, alpha);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 r = x.scale(size * sign);
            Vec3 tip = at.add(r.scale(.51 + unfold * .51)).add(y.scale(size * (.87 - .66 * unfold)));
            v.leaf(at, at.add(r.scale(.48)).add(y.scale(-.26 * size)), tip,
                    y.scale(.179 * size), n.scale(.118 * size), STEM, LEAF, LIFE, alpha);
        }
    }

    /** The dormant calyx is a tether fitting. Only a paid extraction opens it. */
    static void calyx(AncientInlay v, Vec3 axis, Vec3 side, Vec3 normal, float clock, float reach,
                      float alpha, float draw) {
        int n = v.detail > .5f ? 5 : 3;
        for (int i = 0; i < n; i++) {
            Vec3 r = spoke(side, normal, TURN * i / n + clock * .087);
            Vec3 t = r.cross(axis);
            Vec3 base = axis.scale(.12 * reach).add(r.scale(.031 * reach));
            Vec3 edge = r.scale((.164 + draw * .144) * reach);
            Vec3 tip = edge.add(axis.scale((.042 + draw * .218) * reach));
            v.leaf(base, edge.add(r.scale(.084 * reach)), tip, t.scale(.075 * reach),
                    r.scale(.044 * reach), STEM, LEAF, LIFE, .88f * alpha);
            if (draw > .02f && v.detail > .5f)
                v.cut(tip, tip.add(axis.scale(.117 * reach)), t.scale(.037 * reach),
                        .41, 0xD88445, LIFE, alpha * draw);
        }
    }

    /** Three folded husks sit behind the drained packet. Distance falloff is shared with its drop. */
    static void seed(AncientInlay v, Vec3 head, Vec3 axis, float size, float alpha, float age) {
        if (size <= .005f || axis.lengthSqr() < .5) return;
        Vec3 x = side(axis), y = x.cross(axis), length = axis.scale(size);
        Vec3 heel = head.subtract(length.scale(1.81));
        v.solid().gem(heel, head, x.scale(size * .64), y.scale(size * .64), .67, STEM, LIFE, alpha);
        int n = v.detail > .5f ? 3 : 2;
        for (int i = 0; i < n; i++) {
            Vec3 r = spoke(x, y, i * TURN / n + age * .27);
            Vec3 root = head.subtract(length.scale(.24));
            Vec3 tip = heel.add(r.scale(.8 * size)).subtract(length.scale(.27));
            v.leaf(root, root.add(r.scale(size * 1.26)).subtract(length.scale(.51)), tip,
                    r.cross(axis).scale(.31 * size), r.scale(.18 * size), STEM, LEAF, LIFE, alpha);
        }
    }
}
