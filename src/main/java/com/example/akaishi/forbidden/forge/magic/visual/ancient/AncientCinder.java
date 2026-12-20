package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import net.minecraft.world.phys.Vec3;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** Fire sheets and their cooler slag. Coordinates follow the host, with no retained particle history. */
final class AncientCinder {
    private AncientCinder() {}

    static AncientInlay local(AncientFieldBrush brush) {
        return AncientInlay.local(brush.sink(), brush.matrix(), brush.detail);
    }

    /** An asymmetric lick: rounded heel, pinched waist, swept crest and a hot interior. */
    private static void flame(AncientInlay g, Vec3 root, Vec3 rise, Vec3 span, Vec3 bend,
                              double phase, float a) {
        if (a < .015f || rise.lengthSqr() < .001) return;
        AncientFacets f = g.solid();
        Vec3 depth = rise.normalize().cross(span).scale(.56);
        Vec3 p = root, w = span.scale(.27), r = depth.scale(.27);
        int n = g.detail > .5f ? 6 : 4;
        for (int j = 1; j <= n; j++) {
            double t = (double) j / n, q = t * t;
            double bulge = (1 - t) * (.4 + 4.1 * t) * (1 + .16 * Math.sin(phase - t * 9));
            Vec3 next = root.add(rise.scale(t)).add(bend.scale(q))
                    .add(span.scale(t * Math.sin(phase - t * 7.7)));
            Vec3 edge = span.scale(bulge), keel = depth.scale(bulge);
            f.fold(p, w, r, next, edge, keel, 0xD33210, t < .6 ? 0xFFAC28 : 0xFF6513,
                    t < .6 ? 0xFFF5B0 : 0xFFD354, a, a * (float) (1 - .66 * q));
            p = next;
            w = edge;
            r = keel;
        }
    }

    static void kindle(AncientInlay g, Vec3 toward, float t, double h, int seed) {
        float heat = pulse(t, .19f, .54f, 1);
        Vec3 across = side(toward);
        Vec3 root = UP.scale((t * t * .69 - .08) * h);
        double phase = seed * .33 + 8 * t;
        for (int i = -1; i <= 1; i++) {
            double spread = .11 * i * h;
            double length = h * heat * (i == 0 ? 1.13 : .63 + .16 * Math.sin(i + phase));
            Vec3 width = across.add(toward.scale(i * .54)).scale(h * (i == 0 ? .23 : .16));
            flame(g, root.add(across.scale(spread)), UP.scale(length), width,
                    across.scale(2.7 * spread).add(toward.scale(.17 * length)), phase + i, heat);
        }
    }

    /** The thrust is bounded by a lane already clipped at the host. Don't emit new packets on STOP. */
    static void jet(AncientInlay g, Vec3 axis, Vec3 side, Vec3 up, double length,
                    float age, float lastBirth, float strength) {
        if (length <= .15 || strength < .02f) return;
        int first = (int) Math.floor(lastBirth / 1.55);
        for (int k = first; k >= 0 && k > first - (g.detail > .5f ? 8 : 5); --k) {
            double life = age - k * 1.55, x = life * .71;
            double reach = Math.min(length - x, 1.53 + x * .17);
            if (reach <= .06) continue;
            double angle = k * 2.4 + life * .29, s = Math.min(.48, .07 + .072 * x);
            Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 root = axis.scale(x).add(radial.scale(s * .57));
            float fade = strength * smooth((float) (life * 2)) * smooth((float) (reach * 2))
                    * smooth((float) ((10.3 - life) * .38));
            flame(g, root, axis.scale(reach), axis.cross(radial).scale(s * .84),
                    radial.scale(s * 1.34).add(up.scale(.31 * s)), angle + age * .39, fade * .85f);
        }
        // Draw all foil in a single pass. The lower strand overlaps the next packet by half a crest.
        for (int k = first; k >= 0 && k > first - (g.detail > .5f ? 8 : 5); --k) {
            double life = age - k * 1.55, x = Math.max(0, life * .71 - .45);
            double h = Math.min(length - x, 2.22 + .17 * x);
            if (h < .09) continue;
            Vec3 center = axis.scale(x + .5 * h);
            Vec3 transverse = axis.cross(g.eye.subtract(center)).normalize();
            if (transverse.lengthSqr() < .01) transverse = up;
            double s = .21 + .065 * x;
            float fade = smooth((float) (life * 2 + .25)) * smooth((float) (h * 1.4))
                    * smooth((float) ((10.3 - life) * .38)) * strength;
            Vec3 lean = transverse.scale(s * .27 * Math.sin(age * .58 + k * 3.63));
            g.tile(AncientPrism.FLAME, center.add(lean), axis.scale(h * .5).add(lean),
                    transverse.scale((k % 2 == 0 ? 1 : -1) * s * 1.51), 0xFFE599, fade * .82f);
        }
    }

    /** The pressure front tears into broad, out-turned vanes. Leave spaces for the caster. */
    static void rupture(AncientInlay g, double reach, float t, int seed, float self) {
        float a = self * pulse(t + .05f, .17f, .42f, 1);
        if (a < .012f) return;
        int n = g.detail > .5f ? 12 : 7;
        for (int i = 0; i < n; i++) {
            double drift = jitter(seed, i + 87);
            Vec3 dir = radial(seed * .11 + TURN * (i + .17 * drift) / n), tangent = dir.cross(UP);
            double radius = reach * (.74 + .19 * drift);
            double height = (1.1 + .49 * jitter(seed, i + 79)) * Math.sin(Math.PI * (.15 + .78 * t));
            Vec3 foot = dir.scale(radius * (.21 + .37 * t)).add(0, .07 + .33 * t, 0);
            Vec3 lip = dir.scale(radius).add(0, height, 0);
            Vec3 bend = foot.lerp(lip, .37).add(0, height * .92, 0);
            g.leaf(foot, bend, lip, tangent.scale(radius * .26), dir.scale(-.13),
                    0xAB2818, 0xF9601A, 0xFFD989, .65f * a);
            if ((i & 1) == 0)
                flame(g, bend.lerp(foot, .36), UP.scale(height * .94), tangent.scale(.28),
                        dir.scale(.5 * radius), t * 9 + i, .89f * a);
        }
        // Hot annular interior, tilted out with the moving pressure front.
        for (int i = 0; i < n; i++) {
            double angle = seed * .33 + TURN * (i + .19 * jitter(seed, 66 + i)) / n;
            Vec3 out = radial(angle);
            double h = (.84 + .49 * jitter(seed, i + 74)) * (1.23 - .92 * t);
            Vec3 rise = out.scale(reach * .31).add(0, h, 0);
            Vec3 root = out.scale(reach * (.21 + .16 * t)).add(0, .13, 0);
            g.tile(AncientPrism.FLAME, root.add(rise.scale(.72)), rise,
                    out.cross(UP).scale(reach * .31), i % 3 == 0 ? 0xFFAC4A : 0xFFE39A, .97f * a);
        }
    }

    /** Broken basalt overhang and an occasional bead boiling out of the exposed seam. */
    static void bank(AncientInlay g, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int i, float age, float alpha) {
        if (alpha <= .02f) return;
        Vec3 root = a.lerp(b, .53), melt = c.lerp(d, .53);
        double h = (.07 + .12 * (.5 + .5 * Math.cos(i * 2.17))) * alpha;
        Vec3 crest = root.lerp(melt, .22).add(0, h, 0);
        AncientFacets f = g.solid();
        Vec3 x = a.lerp(c, .51), y = b.lerp(d, .47);
        f.face(a, b, crest, crest, 0x271725, 0x411D17, 0x97432B, 0x97432B, alpha, alpha);
        f.face(a, crest, y, x, 0x612818, 0xA74319, 0xFFB84E, 0xF96613, alpha, .92f * alpha);
        f.face(crest, b, y, y, 0x8D3820, 0x371D26, 0xEA591D, 0xEA591D, alpha, alpha);
        if (i % (g.detail > .5f ? 4 : 8) != 1) return;
        double phase = age / 15.0 + i * .684, t = phase - Math.floor(phase);
        float wave = alpha * pulse((float) t, .21f, .39f, .93f);
        Vec3 drift = melt.subtract(root);
        Vec3 width = b.subtract(a).scale(.46);
        flame(g, melt, UP.scale((.36 + .25 * Math.sin(i * 1.74)) * wave),
                width, drift.scale(.44), age * .39 + i, wave);
        Vec3 bead = melt.add(drift.scale(t * .5)).add(0, 2.24 * t * (1 - t), 0);
        g.cut(bead, bead.add(0, .136 * wave, 0), width.scale(.45), .41, 0xE13C0A, 0xFFF38E, wave);
    }

    /** Air shears hot material away from the rotating body at different speeds. */
    static void wake(AncientInlay g, Vec3 center, Vec3 axis, Vec3 side, Vec3 up, float size,
                     float progress, float show, int seed) {
        int n = g.detail > .5f ? 9 : 5;
        for (int i = 0; i < n; i++) {
            double angle = TURN * i / n + seed * .72 + progress * 2.35;
            Vec3 out = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 span = axis.cross(out);
            double heat = .5 + .5 * Math.sin(28 * progress + i * 4.63);
            Vec3 root = center.add(out.scale(size * .67)).subtract(axis.scale(size * .23));
            double length = size * (.93 + .68 * heat + .56 * (i % 3));
            flame(g, root, axis.scale(length), span.scale(size * .29),
                    out.scale(size * (.38 - .52 * heat)), i * 2.57 + progress * 23, show * .85f);
            if ((i & 1) == 0) {
                double age = progress * 3.8 + .33 * i;
                double t = age - Math.floor(age);
                Vec3 chip = root.add(axis.scale(4.32 * t)).add(out.scale(.28 + .62 * t));
                g.cut(chip.add(axis.scale(.36)), chip, span.scale(.11), .69, 0x852817, 0xFFD867,
                        show * pulse((float) t, .14f, .56f, 1f));
            }
        }
    }

    static void seam(AncientInlay g, Vec3 foot, double strike, float width, float height, float heat, int i) {
        if (heat < .025f) return;
        Vec3 out = radial(strike), side = out.cross(UP);
        Vec3 root = foot.add(out.scale(-.5 * width)).add(0, .045, 0);
        double lift = height * heat;
        Vec3 rim = root.add(out.scale(width * .87)).add(0, lift, 0);
        Vec3 fold = root.lerp(rim, .45).add(out.scale(-.25 * width));
        g.leaf(root, fold, rim, side.scale(width * .38), out.scale(-.13 * width),
                0xA03114, 0xEE6A13, 0xFFDD78, .83f * heat);
        Vec3 split = rim.add(side.scale(width * .24)).add(out.scale(width * .19));
        g.cut(split, split.add(out.scale(.21)).add(0, lift * (.47 + .16 * Math.sin(i)), 0),
                side.scale(width * .15), .29, 0x672B1C, 0xFFAD43, heat * .91f);
    }

    static void blight(AncientInlay g, Vec3 base, Vec3 end, Vec3 normal, float t, float a) {
        Vec3 shaft = end.subtract(base), hook = normal.cross(shaft);
        Vec3 hinge = base.lerp(end, .59).add(hook.scale(.48)).add(normal.scale(.24 * t));
        g.leaf(base, hinge, end, hook.scale(.17), normal.scale(.048),
                0x301932, 0x65782C, 0xE1FF87, .93f * a);
        Vec3 fork = base.lerp(hinge, .77);
        g.cut(fork, end.subtract(hook.scale(.31)), normal.scale(.041), .46, 0x492342, 0xB7C946, a);
    }
}
