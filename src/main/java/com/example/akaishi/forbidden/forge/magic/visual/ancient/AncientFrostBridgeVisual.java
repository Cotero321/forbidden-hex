package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** I14 霜桥术。顶面只覆盖仍然可见的方块，边缘先结晶，最后 40t 脉动。 */
final class AncientFrostBridgeVisual {

    private AncientFrostBridgeVisual() { }

    static void paint(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 anchor, List<BlockPos> cells,
                         int visible, float age, float remaining, float detail, int ink) {
        BlockPos origin = BlockPos.containing(anchor);
        float outline = remaining <= 40 ? .5f + .2f * (float) Math.cos(remaining * Math.PI / 5) : .5f;
        int n = cells.size();
        Vec3[] tops = new Vec3[n];
        float[] alphas = new float[n];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            if ((visible & (1 << i)) == 0) continue;
            float alpha = outline * smooth((age - Math.min(i, 6)) / 2);
            if (alpha <= .01f) continue;
            BlockPos cell = cells.get(i);
            tops[i] = anchor.add(cell.getX() - origin.getX(), cell.getY() - origin.getY() + .51, cell.getZ() - origin.getZ());
            alphas[i] = alpha;
            any = true;
        }
        if (!any) return;

        if (!pass.facets(out -> {
            AncientFacets ice = new AncientFacets(out, view, camera);
            for (int i = 0; i < n; i++) {
                Vec3 top = tops[i];
                if (top == null) continue;
                float grow = smooth((age - Math.min(i, 6) - 1) / 3);
                float alpha = alphas[i];
                int seed = cells.get(i).hashCode();
                Vec3 hub = top.add(.17 * jitter(seed, 1), .013, .14 * jitter(seed, 2));
                for (int e = 0; e < 4; e++) {
                    Vec3 a = corner(top, e), b = corner(top, (e + 1) % 4);
                    Vec3 seam = a.lerp(b, .5 + .22 * jitter(seed, e + 3)).add(0, .009, 0);
                    ice.face(hub, a, seam, seam, 0x2D538B, 0x8DDDFB, 0xDEF9FF, 0xDEF9FF, alpha * .38f, alpha);
                    ice.face(hub, seam, b, b, 0x5CACDE, 0x407AAD, 0xB7F6FF, 0xB7F6FF, alpha * .32f, alpha * .86f);
                    // Grow only on the outside edge. No doubled seams between adjacent blocks.
                    if (adjacent(cells, visible, cells.get(i), e)) continue;
                    Vec3 inner = top.subtract(a.lerp(b, .5)).scale(.19);
                    ice.fold(a.add(inner.scale(.5)), inner.scale(.5), UP.scale(.03 * grow),
                            b.add(inner.scale(.5)), inner.scale(.5), UP.scale(.025 * grow),
                            0x316394, 0x71CAEA, 0xE5FFFF, 1.45f * alpha, 1.45f * alpha);
                    Vec3 base = seam.add(inner);
                    double h = (.154 + .055 * jitter(seed, e + 13)) * grow;
                    ice.frost(base, base.add(0, h, 0).subtract(inner.scale(.82 * grow)), .072 * grow, e, ink, 1.8f * alpha);
                    if (detail > .5f) ice.frost(base, base.lerp(b, .44 * grow).add(0, h * .56, 0),
                            .047 * grow, .7, ink, 1.47f * alpha);
                }
            }
        })) return;
        pass.glass(foil -> {
            for (int i = 0; i < n; i++) {
                if (tops[i] == null) continue;
                BlockPos cell = cells.get(i);
                int seed = cell.hashCode();
                if (jitter(seed, 15) < -.32) continue;
                for (int e = 0; e < 4; e++) {
                    if (adjacent(cells, visible, cell, e)) continue;
                    Vec3 outward = corner(tops[i], e).lerp(corner(tops[i], (e + 1) % 4), .5).subtract(tops[i]).normalize();
                    Vec3 tangent = outward.cross(UP);
                    Vec3 p = tops[i].add(outward.scale(.19)).add(tangent.scale(.16 * jitter(seed, 7))).add(0, .026, 0);
                    double size = .26 + .071 * jitter(seed, 24);
                    AncientPrism.RIME.plane(foil, view, camera, p, outward.scale(-size), tangent.scale(.58 * size),
                            alphas[i] * 1.38f, 0xBDFAFF);
                    break;
                }
            }
        });
        if (detail > .5f) pass.material(ForbiddenVisualMaterials.FROST_GLINT, glints -> {
            for (int i = 0; i < n; i++) {
                if (tops[i] == null) continue;
                float wave = Math.max(0, (float) Math.cos(age * .32 - i * 1.1));
                facing(glints, view, camera, corner(tops[i], i % 4).lerp(tops[i], .12).add(0, .045, 0),
                        .145f, age * .06f, alphas[i] * wave * wave, 0xE1FBFF);
            }
        });
    }

    private static Vec3 corner(Vec3 center, int e) {
        return center.add(e == 0 || e == 3 ? -.495 : .495, 0, e < 2 ? -.495 : .495);
    }

    private static boolean adjacent(List<BlockPos> cells, int visible, BlockPos pos, int e) {
        int x = pos.getX() + (e == 1 ? 1 : e == 3 ? -1 : 0);
        int z = pos.getZ() + (e == 0 ? -1 : e == 2 ? 1 : 0);
        for (int i = 0; i < cells.size(); i++) {
            if ((visible & (1 << i)) == 0) continue;
            BlockPos cell = cells.get(i);
            if (cell.getX() == x && cell.getY() == pos.getY() && cell.getZ() == z) return true;
        }
        return false;
    }
}
