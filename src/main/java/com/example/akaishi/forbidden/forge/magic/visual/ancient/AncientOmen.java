package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import net.minecraft.world.phys.Vec3;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** Carved sockets, clasps and seals. Local origin is the reported anchor, never a prediction of the result. */
final class AncientOmen {
    private static final int PATINA = 0x18595C, GLASS = 0x48CDBB, FOAM = 0xD4FFF4;
    private static final int WINE = 0x561D48, IRIS = 0xB172D7, PEARL = 0xFFDDF9;
    private static final int COPPER = 0x9C4521, GOLD = 0xFFD477, IVORY = 0xFFF8DA;

    private AncientOmen() {}

    /** A four-pronged socket closes onto the first or last link as that link settles. */
    static void coupler(AncientInlay v, Vec3 axis, float age, float alpha) {
        float close = smooth(age / 2.3f);
        if (close <= 0 || alpha <= .005f) return;
        Vec3 x = side(axis), y = axis.cross(x);
        float a = close * alpha;
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI * .5 + .54 - .42 * close;
            Vec3 d = x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
            Vec3 root = d.scale(.065), wing = axis.cross(d);
            Vec3 top = axis.scale(.21).add(d.scale(.105 + .11 * (1 - close)));
            v.leaf(root, axis.scale(.06).add(d.scale(.34)), top, wing.scale(.084),
                    d.scale(.033), PATINA, GLASS, FOAM, a);
            if (v.detail > .5f)
                v.cut(root, d.scale(.237).add(axis.scale(.065)), wing.scale(.037), .52, COPPER, GOLD, a);
        }
    }

    /** A moving shuttle rides the actual pulse, with a short tail that drops away at the receiving end. */
    static void relay(AncientInlay v, Vec3 axis, float age, float alpha) {
        float a = pulse(age, .6f, 3.35f, 5) * alpha;
        Vec3 x = side(axis), y = axis.cross(x);
        double reach = .44 * smooth(age / 1.2f) * (1 - smooth((age - 3) / 2));
        for (int i = 0; i < 3; i++) {
            double angle = i * TURN / 3 + age * .77;
            Vec3 d = x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
            v.leaf(Vec3.ZERO, d.scale(.32).subtract(axis.scale(reach * .48)),
                    d.scale(.066).subtract(axis.scale(reach)), axis.cross(d).scale(.084),
                    d.scale(.041), PATINA, GLASS, FOAM, a);
        }
    }

    /** Four fixed flukes bite down and a separate three-jaw clasp follows the moving waist. */
    static void anchor(AncientInlay v, Vec3 seal, float radius, float age, float alpha) {
        float land = smooth(age / 4), latch = smooth((age - 1.5f) / 4.5f);
        double rise = .32 * (1 - land);
        for (int i = 0; i < 4; i++) {
            Vec3 d = radial((i + .5) * TURN / 4), w = d.cross(UP);
            Vec3 heel = d.scale(.10).add(0, .025 + rise, 0);
            Vec3 point = d.scale(.64).add(0, .019, 0);
            v.leaf(heel, d.scale(.29).add(0, .49 + rise, 0), point,
                    w.scale(.151), UP.scale(.072), WINE, IRIS, PEARL, alpha);
            Vec3 joint = d.scale(.50).add(0, .13, 0);
            v.cut(point, joint.add(0, .043, 0), w.scale(.083), .58, COPPER, GOLD, alpha);
            if (v.detail > .5f) for (int k = -1; k <= 1; k += 2)
                v.cut(joint, point.add(w.scale(k * .15)), w.scale(.052), .27, WINE, PEARL, alpha * land);
        }
        for (int i = 0; i < 3; i++) {
            double turn = Math.toRadians(12 + i * 120 + 46 * (1 - smooth(age / 6)));
            Vec3 d = radial(turn), w = d.cross(UP);
            Vec3 foot = seal.add(d.scale(radius)).add(0, -.23, 0);
            Vec3 tip = seal.add(d.scale(radius)).add(w.scale(.15)).add(0, .16 + .21 * (1 - latch), 0);
            v.leaf(foot, seal.add(d.scale(radius + .21)), tip, w.scale(.125),
                    d.scale(.059), WINE, IRIS, PEARL, latch * alpha);
        }
        v.tile(AncientPrism.GATE, UP.scale(.006), X.scale(.57), Z.scale(.57), 0xDF94FF, .79f * alpha * land);
    }

    /** Anti-healing: serrated bracts at the actual advancing edge, never outside its radius. */
    static void thorns(AncientInlay v, double radius, float age, float alpha) {
        if (radius < .01) return;
        int count = v.detail > .5f ? 9 : 6;
        for (int i = 0; i < count; i++) {
            float open = smooth((age - i % 3 * .62f) / 4);
            Vec3 d = radial(TURN * i / count), w = d.cross(UP);
            Vec3 root = d.scale(radius * .55).add(0, .068, 0);
            Vec3 hook = d.scale(radius * .94).add(0, .10 + open * (.32 + .17 * (i % 2)), 0);
            Vec3 elbow = d.scale(radius * .97).add(w.scale(.22)).add(0, .135, 0);
            v.leaf(root, elbow, hook, w.scale(.192 * open), d.scale(.056), 0x472D32, 0xB56C3C, 0xFFE386, alpha * open);
            v.cut(hook, hook.subtract(d.scale(.23 * open)).add(0, -.103, 0), w.scale(.066 * open),
                    .19, 0x59392D, 0xD4DA61, alpha * open);
        }
    }

    /** The clasp pinches an intact cross; only a reported denied heal opens it into two wilted halves. */
    static void blighter(AncientInlay v, float age, float alpha, boolean denied) {
        Vec3 x = side(v.eye.normalize()), front = x.cross(UP);
        float peel = denied ? smooth((age - 2) / 5) : 0;
        float close = denied ? 1 : smooth(age / 5);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 w = x.scale(sign);
            Vec3 root = w.scale(.042 + .35 * peel).add(0, -.24 - .35 * peel * peel, 0);
            Vec3 hinge = root.add(w.scale(.43 + .14 * (1 - close))).add(0, .135, 0);
            Vec3 tip = root.add(w.scale(.13 + .16 * (1 - close) + .16 * peel)).add(0, .50 - .45 * peel, 0);
            v.leaf(root, hinge, tip, w.scale(.073), front.scale(.058),
                    0x4C3325, 0xBE813E, 0xF5E180, alpha);
            v.cut(tip, tip.subtract(w.scale(.14)).add(0, -.069, 0), UP.scale(.05), .24, WINE, GOLD, alpha);
            if (v.detail > .5f)
                v.cut(root.add(w.scale(.20)).add(0, .16, 0), root.add(w.scale(.35)).add(0, .088, 0),
                        UP.scale(.044), .16, 0x673120, 0xD3CD61, alpha);
        }
    }

    /** A two-chamber hourglass flanks the server-driven countdown. The sand is proportional to remaining time. */
    static void hourglass(AncientInlay v, float age, float left, float beat, float alpha, boolean broken) {
        Vec3 normal = v.eye.normalize(), x = side(normal), y = normal.cross(x);
        float crack = broken ? smooth(age / 6) : 0;
        float a = alpha * (broken ? 1 : smooth(age / 3));
        double span = .205 + beat * .014;
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 up = y.scale(sign), slide = x.scale(sign * .47 * crack).subtract(y.scale(.29 * crack * crack));
            Vec3 base = slide.add(up.scale(span + .13 * crack));
            Vec3 waist = slide.add(up.scale(.026 + .13 * crack));
            v.cut(base.subtract(x.scale(.187)), base.add(x.scale(.187)), up.scale(.049), .5, COPPER, GOLD, a);
            v.solid().gem(base, waist, x.scale(.137), normal.scale(.081), .14, WINE, IRIS, a * .92f);
            if (!broken) {
                double fill = sign > 0 ? left : 1 - left;
                Vec3 bed = base.add(normal.scale(.084));
                if (fill > .005)
                    v.cut(bed, bed.subtract(up.scale(.16 * fill)), x.scale(.106 * Math.sqrt(fill)),
                            .015, COPPER, IVORY, a);
            }
            Vec3 joint = slide.add(x.scale(sign * (.39 + .02 * beat)));
            v.leaf(joint.subtract(y.scale(.16)), joint.add(x.scale(sign * .133)),
                    joint.add(y.scale(.32)), x.scale(.058), normal.scale(.052), WINE, IRIS, PEARL, a);
        }
        if (!broken)
            v.tile(AncientPrism.STAR, normal.scale(.08), x.scale(.073), y.scale(.116), IVORY, a);
    }
}
