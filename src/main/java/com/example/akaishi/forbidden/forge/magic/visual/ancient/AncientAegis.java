package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;
import static com.example.akaishi.forbidden.visual.api.math.VisualMath.mixRgb;

/** Faceted crests and sockets. Shapes are local to the frame supplied by the owning effect. */
final class AncientAegis {
    private static final int INDIGO = 0x333873, SILVER = 0xAAB7F7, PEARL = 0xFFF8EB;
    private static final int BRONZE = 0x97522C, GOLD = 0xFFD477;
    private AncientAegis() { }

    /** A hinged pair of engraved bracers settles beside the wearer. */
    static void enchant(AncientInlay v, Vec3 look, float height, float age, float alpha) {
        Vec3 x = side(look), z = UP.cross(x);
        float engage = smooth(age / 5f);
        float a = (.57f + .18f * engage) * alpha;
        double scale = Math.min(1.5, height / 1.8);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 lateral = x.scale(sign);
            Vec3 at = lateral.scale(scale * (.53 + .23 * (1 - engage))).add(z.scale(.135))
                    .add(0, height * (.495 + .015 * Math.cos(age * .12) + .15 * (1 - engage)), 0);
            int layers = v.detail > .5f ? 3 : 2;
            for (int i = 0; i < layers; i++) {
                float close = smooth((age - i * .8f) / 4);
                Vec3 root = at.add(0, scale * (.21 - .14 * i), 0);
                Vec3 tip = root.add(z.scale(scale * (.08 + .34 * (1 - close)))).add(0, -.228 * scale, 0);
                Vec3 face = root.add(z.scale(.135 * scale));
                Vec3 center = face.subtract(lateral.scale(.103 * scale));
                Vec3 point = tip.add(z.scale(.078 * scale)).subtract(lateral.scale(.098 * scale));
                v.solid().fold(center, lateral.scale(.103 * scale), z.scale(.067 * scale),
                        point, Vec3.ZERO, Vec3.ZERO, INDIGO, SILVER, PEARL, a * close, a * close);
                v.solid().fold(root, z.scale(.135 * scale), lateral.scale(.062 * scale),
                        tip, Vec3.ZERO, Vec3.ZERO, INDIGO, SILVER, PEARL, a * close, a * close);
            }
            if (v.detail > .5f) {
                Vec3 upper = at.add(z.scale(.15 * scale)).add(0, .2 * scale, 0);
                v.cut(upper.add(lateral.scale(.019 * scale)), upper.subtract(lateral.scale(.212 * scale)),
                        UP.scale(.032 * scale), .48, BRONZE, GOLD, a * engage);
                Vec3 clasp = at.subtract(lateral.scale(.089 * scale)).add(z.scale(.19 * scale));
                v.cut(clasp.add(0, -.11 * scale, 0), clasp.add(0, .13 * scale, 0),
                        lateral.scale(.064 * scale), .58, BRONZE, GOLD, a * engage);
            }
        }
    }

    static void enchantHit(AncientInlay v, float age, float alpha) {
        float strike = smooth(age / 2), peel = smooth((age - 1.4f) / 4.6f);
        Vec3 x = side(v.eye.normalize()), y = x.cross(v.eye.normalize());
        Vec3 along = x.scale(.69).add(y.scale(.725)), across = x.scale(-.725).add(y.scale(.69));
        float a = alpha * pulse(age, .52f, 2.2f, 6);
        Vec3 from = along.scale(-.54 + .95 * peel), to = along.scale(.22 + .57 * strike);
        v.leaf(from, across.scale(.18), to, across.scale(.126 * (1 - peel)), v.eye.normalize().scale(.066),
                INDIGO, SILVER, PEARL, a);
        if (v.detail > .5f) for (int s = -1; s <= 1; s += 2) {
            Vec3 at = across.scale(s * (.11 + .29 * peel));
            v.cut(at, at.add(across.scale(.14 * s)).add(along.scale(.16)), along.scale(.047),
                    .29, BRONZE, GOLD, a);
        }
    }

    /** The existing seal closes on consumption. This spindle belongs only to the armed state. */
    static void counter(AncientInlay v, Vec3 left, Vec3 up, float size, float age, float fade) {
        Vec3 facing = v.eye.normalize();
        Vec3 hub = facing.scale(.42 * size);
        float open = smooth(age / 3), a = fade * open;
        Vec3 equator = left.scale(Math.cos(age * .107)).add(facing.scale(Math.sin(age * .107)));
        v.solid().gem(hub.subtract(up.scale(.52 * size)), hub.add(up.scale(.72 * size)),
                equator.scale(.29 * size), up.cross(equator).scale(.29 * size), .44, 0x19417B, 0x79FDFF, a);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 hinge = left.scale(s * size * .83 * open);
            v.leaf(hinge.subtract(up.scale(.69 * size)), hinge.scale(1.66).add(facing.scale(.17 * size)),
                    hinge.add(up.scale(.72 * size)), left.scale(.145 * size), facing.scale(.09 * size),
                    BRONZE, GOLD, PEARL, .94f * a);
        }
    }

    /** Fold the corners over the silvered edge and seat three lenses in the actual charge bezels. */
    static void mirror(AncientInlay v, int charges, float age, float fade) {
        float engage = smooth(age / 4);
        float a = fade * engage;
        for (int i = 0; i < 4; i++) {
            double angle = TURN * i / 4;
            Vec3 x = new Vec3(Math.cos(angle), Math.sin(angle), 0), y = Z.cross(x);
            Vec3 at = x.add(y).scale(1.404);
            Vec3 clasp = x.add(y).scale(1.204);
            Vec3 lip = Z.scale(.1 * engage);
            v.cut(clasp, at, x.subtract(y).scale(.096), .64, INDIGO, 0xB7F4FC, a);
            for (int sign = 0; sign < 2; sign++) {
                Vec3 u = sign == 0 ? x : y, width = sign == 0 ? y : x;
                Vec3 heel = at.subtract(u.scale(.08));
                Vec3 tail = at.subtract(u.scale(.81 + .24 * engage)).add(width.scale(.032));
                v.leaf(heel, heel.subtract(u.scale(.36)).subtract(width.scale(.18)), tail,
                        width.scale(.09), lip, 0x244469, 0x74B9D9, PEARL, a);
                if (v.detail > .5f) {
                    v.leaf(clasp, clasp.subtract(u.scale(.2)), tail.add(u.scale(.32)),
                            width.scale(.045), lip.scale(.6), BRONZE, GOLD, PEARL, a * .81f);
                }
            }
        }
        for (int slot = 0; slot < charges && slot < 3; slot++) {
            Vec3 at = new Vec3((slot - 1) * .32, .94, 0);
            v.solid().gem(at.add(0, -.091, 0), at.add(0, .091, 0), X.scale(.064), Z.scale(.063),
                    .53, 0x22578B, 0xB2F7FF, a);
        }
        if (v.detail > .5f) for (int s = -1; s <= 1; s += 2) {
            v.tile(AncientPrism.LATCH, UP.scale(1.32 * s), X.scale(.33), UP.scale(.18 * s), PEARL, a);
        }
    }

    /** Set one boss into each existing cell. No strut crosses a missing block. */
    static void wall(AncientInlay v, Vec3 across, Vec3 forward, int mask, float age, float remaining, float integrity) {
        int gold = mixRgb(0xFFDF99, 0xFF7443, 1 - integrity);
        for (int i = 0; i < 15; i++) {
            if ((mask & (1 << i)) == 0) continue;
            int x = i / 3 - 2, y = i % 3;
            float lift = smooth((age - Math.abs(x) * 1.1f - y * 1.55f) / 2.5f);
            float a = lift * (.12f + .88f * smooth((remaining - y * 3f) / 10f));
            if (a < .01f) continue;
            Vec3 cell = across.scale(x).add(0, y, 0);
            boolean key = x == 0 && y == 1;
            for (int s = -1; s <= 1; s += 2) {
                Vec3 n = forward.scale(s), at = cell.add(n.scale(.535));
                if (y != 1) {
                    Vec3 outward = UP.scale(y - 1);
                    Vec3 brace = at.add(outward.scale(.405));
                    v.solid().fold(brace, across.scale(.421), n.scale(.066),
                            at.add(outward.scale(.19)), across.scale(.075), n.scale(.091),
                            BRONZE, gold, PEARL, .65f * a, .94f * a);
                    if (v.detail > .5f) v.cut(at.add(outward.scale(.22)), at.subtract(outward.scale(.114)),
                            across.scale(.086), .39, INDIGO, 0xDC9FFF, a);
                } else {
                    double size = key ? .362 : .219;
                    v.solid().gem(at.add(0, -size, 0), at.add(0, size, 0),
                            across.scale(.58 * size), n.scale(.42 * size), .61, INDIGO, 0xD28AFF, a);
                    if (key || v.detail > .5f) for (int wing = -1; wing <= 1; wing += 2) {
                        Vec3 edge = across.scale(wing * size);
                        v.leaf(at.add(0, -size, 0), at.add(edge.scale(1.54)), at.add(0, size, 0),
                                edge.scale(.195), n.scale(.084), BRONZE, gold, PEARL, a);
                    }
                }
            }
        }
    }

    /** Raised runner and twin cheek pieces ride on the original orbiting plate. */
    static void ward(AncientInlay v, Vec3 x, Vec3 normal, float strength) {
        Vec3 at = normal.scale(.094);
        v.solid().gem(at.add(0, -.228, 0), at.add(0, .281, 0), x.scale(.074), normal.scale(.067),
                .59, INDIGO, 0xD5F1FF, strength);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 wing = x.scale(s);
            Vec3 heel = at.add(0, -.184, 0);
            Vec3 point = wing.scale(.249).add(normal.scale(.041)).add(0, .264, 0);
            v.leaf(heel, point.add(0, -.219, 0), point, wing.scale(.049),
                    normal.scale(.049), 0x334B63, SILVER, PEARL, strength);
            if (v.detail > .5f)
                v.cut(point, at.add(0, .155, 0), UP.scale(.036), .31, BRONZE, GOLD, strength);
        }
    }

    /** A crown closes over the shell. Inverted hourglass fittings keep clear of the face. */
    static void stasis(AncientInlay v, float spread, float height, float age, float close) {
        int steps = v.detail > .5f ? 1 : 2;
        for (int i = 0; i < 8; i += steps) {
            Vec3 r = radial(i * TURN / 8), x = r.cross(UP);
            Vec3 shoulder = r.scale(spread * .83).add(0, height * .875, 0);
            Vec3 crown = r.scale(spread * (.49 + .59 * (1 - close))).add(0, height, 0);
            double lift = height * ((i & 1) == 0 ? .094 : .044);
            float light = close * (.79f + .18f * (float) Math.cos(age * .16 - i * TURN / 8));
            v.leaf(shoulder, crown.add(r.scale(.24 * spread)), crown.add(0, lift, 0),
                    x.scale(spread * .203), r.scale(spread * .105), BRONZE, GOLD, PEARL, light);
            Vec3 waist = r.scale(.993 * spread).add(0, height * .49, 0);
            Vec3 inset = r.scale(.824 * spread).add(0, height * .16, 0);
            v.solid().fold(inset, x.scale(spread * .19), r.scale(spread * .062),
                    waist, x.scale(.024), r.scale(.048), BRONZE, GOLD, PEARL, .44f * light, light);
            v.solid().fold(waist, x.scale(.024), r.scale(.048), shoulder, x.scale(spread * .18),
                    r.scale(.043), BRONZE, GOLD, PEARL, light, .34f * light);
            if (v.detail > .5f) v.cut(waist.add(0, -.109, 0), waist.add(0, .109, 0),
                    x.scale(spread * .125), .54, 0x9E4220, PEARL, light);
        }
    }

    /** Local wand coordinates. Use the caller's existing surface layer without world near-fade. */
    static void clasp(VertexConsumer out, Matrix4f pose, float radius, float size, float alpha, float pulse) {
        for (int i = 0; i < 4; i++) {
            Vec3 r = radial(i * TURN / 4), x = r.cross(UP);
            Vec3 socket = r.scale(radius);
            Vec3 top = socket.add(0, .066 * size, 0);
            Vec3 bottom = socket.add(0, -.062 * size, 0);
            Vec3 ridge = socket.add(r.scale(.032 * size)).add(0, .012 * size, 0);
            for (int s = -1; s <= 1; s += 2) {
                Vec3 edge = socket.add(x.scale(s * .048 * size)).add(0, .009 * size, 0);
                Vec3 tip = socket.add(x.scale(s * .09 * size)).add(0, .046 * size, 0)
                        .subtract(r.scale(.027 * size));
                facet(out, pose, top, edge, bottom, ridge, 0x497583, s < 0 ? PEARL : 0x9DF1EF, alpha);
                facet(out, pose, bottom, edge, tip, edge.add(0, -.028 * size, 0),
                        BRONZE, GOLD, alpha * pulse);
            }
            Vec3 gem = socket.add(r.scale(.034 * size));
            facet(out, pose, gem.add(0, -.031 * size, 0), gem.add(x.scale(.018 * size)),
                    gem.add(0, .038 * size, 0), gem.subtract(x.scale(.018 * size)),
                    0xB1E2E8, PEARL, alpha * pulse);
        }
    }

    private static void facet(VertexConsumer out, Matrix4f pose, Vec3 p, Vec3 q, Vec3 r, Vec3 s,
                              int shade, int light, float alpha) {
        point(out, pose, p, 0, 0, shade, alpha);
        point(out, pose, q, 1, 0, shade, alpha);
        point(out, pose, r, 1, 1, light, alpha);
        point(out, pose, s, 0, 1, light, alpha);
    }

    private static void point(VertexConsumer out, Matrix4f pose, Vec3 p, float u, float v, int color, float alpha) {
        EnergyGeometry.vertex(out, pose, (float) p.x, (float) p.y, (float) p.z, u, v,
                (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, alpha);
    }
}
