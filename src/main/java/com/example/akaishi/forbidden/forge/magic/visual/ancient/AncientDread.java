package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import net.minecraft.world.phys.Vec3;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;
import static com.example.akaishi.forbidden.visual.api.math.VisualMath.mixRgb;

/** Shape language for the four curses. All timing and anchors come from their individual hosts. */
final class AncientDread {
    private static final int VIOLET = 0x7654BC, PALE = 0xDED7FF, GOLD = 0xFFC570;
    private AncientDread() {}

    /** A reliquary folds open along the trajectory. The six locks continue into the ground claws. */
    static void prison(AncientInlay g, Vec3 p, Vec3 axis, float scale, float open, double roll, float alpha) {
        if (axis.lengthSqr() < .01) axis = UP;
        Vec3 x = side(axis), y = axis.cross(x);
        int count = g.detail > .5f ? 6 : 3;
        for (int i = 0; i < count; i++) {
            double a = roll + TURN * i / count;
            Vec3 out = x.scale(Math.cos(a)).add(y.scale(Math.sin(a))).scale(scale);
            Vec3 tangent = out.cross(axis);
            Vec3 root = p.add(axis.scale(.18 * scale)).add(out.scale(.08 + open * .25));
            Vec3 knuckle = p.add(out.scale(.25 + .23 * open)).subtract(axis.scale(.11 * scale));
            Vec3 tip = p.add(out.scale(.1 + open * .68)).subtract(axis.scale(.32 * (1 - open) * scale));
            g.cut(root, knuckle, tangent.scale(.078), .68, 0x432150, 0xAE68F0, alpha);
            g.leaf(knuckle, knuckle.lerp(tip, .3).add(out.scale(.092)), tip,
                    tangent.scale(.073), out.scale(.049), 0x2D163B, VIOLET, GOLD, alpha);
        }
    }

    /** Four broken thorn hedges contract inward on each field beat. No victim is assumed. */
    static void bramble(AncientInlay g, float radius, float grow, float beat, float fade, int ink) {
        if (grow < .01f || radius < .05f) return;
        int n = g.detail > .5f ? 9 : 5;
        for (int i = 0; i < 4; i++) {
            double a = Math.PI * (.25 + .5 * i);
            Vec3 last = null, edge = Vec3.ZERO, ridge = Vec3.ZERO;
            float alpha = fade * grow;
            for (int j = 0; j <= n; j++) {
                double t = j / (double) n, k = Math.sin(Math.PI * t);
                Vec3 out = radial(a + (t - .5) * 1.18 * grow);
                Vec3 across = out.cross(UP);
                double reach = radius * (.82 - (.17 + .054 * beat) * k);
                double height = (.045 + (.53 + .24 * beat) * k + .11 * Math.sin(t * 14) * k) * grow;
                Vec3 at = out.scale(reach).add(0, height, 0);
                Vec3 lip = UP.scale(k * grow * .114), nextR = out.scale(-k * .142 * grow);
                if (last != null) {
                    g.solid().fold(last, edge, ridge, at, lip, nextR,
                            0x2B1A41, mixRgb(ink, 0x781D63, .55f), 0xFFA7D8, alpha, alpha);
                }
                if (j > 0 && j < n && j % 2 == 1) {
                    double l = grow * (.4 + k * (.34 + .43 * beat));
                    Vec3 joint = at.add(out.scale(.12 * l)).add(0, l * .60, 0);
                    Vec3 tip = at.subtract(out.scale(.36 * l)).add(0, l * .92, 0);
                    g.cut(at, joint, across.scale(.148 * grow), .33, 0x421D4C, 0xB95587, alpha);
                    g.cut(joint.subtract(UP.scale(.07 * l)), tip, across.scale(.1 * grow), .22,
                            0xB13774, 0xFFC9D8, alpha);
                    if (g.detail > .72f)
                        g.cut(at, at.subtract(out.scale(.38)).add(0, .13 * grow, 0),
                                across.scale(.074 * grow), .18, 0x61225B, PALE, alpha);
                }
                last = at;
                edge = lip;
                ridge = nextR;
            }
        }
    }

    static void constrict(AncientInlay g, float drive, float fade, double spin) {
        for (int i = 0; i < 3; i++) {
            Vec3 out = radial(spin + TURN * i / 3);
            Vec3 flank = out.cross(UP);
            Vec3 end = out.scale(.08 + .39 * (1 - drive)).add(0, .04, 0);
            Vec3 base = end.add(out.scale(.48)).add(0, .11, 0);
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 apex = base.add(flank.scale(sign * .30)).add(0, .22 * sign, 0);
                g.leaf(base, apex, end, UP.scale(.075), flank.scale(.053 * sign),
                        0x61204D, 0xBD407F, 0xFFDEED, fade);
            }
        }
    }

    /** The puppet bar has four independent pivots. The existing strings terminate at these centres. */
    static void puppet(AncientInlay g, Vec3 right, Vec3 forward, double scale, float alpha, float beat,
                       boolean warning) {
        if (alpha < .01f) return;
        int jewel = warning ? 0xFF9478 : 0x8DDAF3;
        Vec3 top = UP.scale(scale * (.31 + .047 * Math.sin(TURN * beat)));
        g.solid().gem(UP.scale(-.17 * scale), top, right.scale(.14 * scale), forward.scale(.14 * scale),
                .38, 0x422367, jewel, alpha);
        for (int i = 0; i < 4; i++) {
            Vec3 dir = ((i & 1) == 0 ? forward : right).scale(i < 2 ? 1 : -1);
            Vec3 side = dir.cross(UP);
            Vec3 end = dir.scale(scale * (i % 2 == 0 ? .38 : .30));
            Vec3 pivot = end.add(UP.scale(.06 * scale));
            g.leaf(Vec3.ZERO, end.scale(.58).add(UP.scale(.22 * scale)), pivot, side.scale(.086 * scale),
                    UP.scale(.045 * scale), 0x543464, VIOLET, GOLD, alpha);
            g.cut(pivot.add(UP.scale(.075 * scale)), end.subtract(UP.scale(.086 * scale)),
                    side.scale(.058 * scale), .62, 0x673066, GOLD, alpha);
            if (g.detail > .5f) {
                Vec3 point = end.scale(1.31).add(UP.scale(.22 * scale));
                g.cut(pivot, point, side.scale(.044 * scale), .26, 0x593175, jewel, alpha);
            }
        }
        if (g.detail > .5f) g.tile(AncientPrism.CROWN, top.scale(.74), right.scale(.39 * scale),
                UP.scale(.29 * scale), 0xFFD998, .84f * alpha);
    }

    /** A split blade of starlight travels on the existing beam. The second half requires confirmed contact. */
    static void curse(AncientFieldBrush brush, AncientSpellFx event, float age, Vec3 outlet, Vec3 end) {
        if (age < 0 || age >= 16) return;
        Vec3 span = outlet == null ? end : end.subtract(outlet);
        double length = span.length();
        if (length < .01) return;
        Vec3 axis = span.scale(1 / length), side = side(axis), up = axis.cross(side);
        AncientInlay g = AncientInlay.local(brush.sink(), brush.matrix(), brush.detail);
        if (outlet != null && age < 9) {
            float advance = Math.min(1, (age + 1) / 3), close = smooth((age - 5) / 4);
            double depth = length * advance * (1 - close);
            Vec3 head = outlet.lerp(end, advance), tail = head.subtract(axis.scale(depth));
            for (int i = 0; i < (brush.detail > .5f ? 3 : 2); i++) {
                double a = age * .49 + i * TURN / (brush.detail > .5f ? 3 : 2);
                Vec3 out = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                Vec3 across = out.cross(axis);
                Vec3 bend = tail.lerp(head, .66).add(out.scale(.54 * (1 - close)));
                g.leaf(tail, bend, head, across.scale(.111), out.scale(.046),
                        0x3F2887, brush.ink, 0xE8FFFF, .76f * (1 - close));
            }
            double l = Math.min(1.26, depth * .42);
            Vec3 p = head.subtract(axis.scale(l));
            Vec3 cross = axis.cross(g.eye.subtract(p)).normalize();
            if (cross.lengthSqr() < .01) cross = side;
            g.tile(AncientPrism.LANCE, p, axis.scale(l), cross.scale(.57), PALE, .95f * (1 - close));
        }
        if ((event.flags() & 1) == 0 || age < 3) return;
        float t = (age - 3) / 13;
        float active = pulse(t + .04f, .15f, .44f, 1);
        Vec3 p = end.subtract(axis.scale(.14 + .12 * t));
        int n = brush.detail > .5f ? 8 : 5;
        for (int i = 0; i < n; i++) {
            double a = i * TURN / n + .67 * t + event.instance() * .11;
            Vec3 out = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 flank = out.cross(axis);
            double h = (.55 + .4 * Math.sin(Math.PI * t)) * (i % 2 == 0 ? 1 : .66);
            Vec3 root = p.add(out.scale(.16 + .41 * t));
            Vec3 joint = p.add(out.scale(h)).subtract(axis.scale(.24 * h));
            Vec3 tip = p.add(out.scale(.42 * h)).subtract(axis.scale(.68 * h));
            g.leaf(root, joint.add(flank.scale(.46)), tip, flank.scale(.133), axis.scale(.054),
                    0x382067, 0x8762D7, 0xE0FFFF, active);
            if (i % 2 == 0)
                g.cut(joint, joint.add(out.scale(.32 * active)), flank.scale(.061), .25,
                        VIOLET, 0xF4F4FF, active);
        }
        Vec3 x = side.scale(Math.cos(t)).add(up.scale(Math.sin(t))).scale(.74 + .23 * t);
        g.tile(AncientPrism.LID, p, x, axis.cross(x), 0xC8CCFF, active);
    }
}
