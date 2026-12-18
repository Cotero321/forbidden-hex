package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Fixed 5x7 pearl runes shared by the self-owned detached blade pass. */
final class AncientBladeRuneGeometry {
    private static final int PEARL = 0xffebff;
    private static final float[][] RUNE_STROKES = {
            {2, 6, 4, 4}, {2, 6, 0, 4}, {2, 3, 4, 5}, {2, 3, 0, 5},
            {2, 3, 4, 1}, {2, 3, 0, 1}, {4, 0, 4, 6}, {0, 4, 4, 2}};

    private AncientBladeRuneGeometry() { }

    static void stampRune(EnergyGeometry.Sink buffer, Matrix4f pose, Vec3 origin, Vec3 across, Vec3 up, double pixel,
                          long cell, float alpha) {
        long hash = cell * 0x9E3779B97F4A7C15L;
        hash ^= hash >>> 29;
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= hash >>> 32;
        stroke(buffer, pose, origin, across, up, pixel, 2, 0, 2, 6, alpha);
        boolean branched = false;
        for (int k = 0; k < RUNE_STROKES.length; k++) {
            if ((hash >>> (k * 3) & 7) < 3) {
                float[] s = RUNE_STROKES[k];
                stroke(buffer, pose, origin, across, up, pixel, s[0], s[1], s[2], s[3], alpha);
                branched = true;
            }
        }
        if (!branched) {
            float[] s = RUNE_STROKES[(int) (hash >>> 40 & 7)];
            stroke(buffer, pose, origin, across, up, pixel, s[0], s[1], s[2], s[3], alpha);
        }
    }

    private static void stroke(EnergyGeometry.Sink buffer, Matrix4f pose, Vec3 origin, Vec3 across, Vec3 up, double pixel,
                               float x0, float y0, float x1, float y1, float alpha) {
        double dx = x1 - x0, dy = y1 - y0, length = Math.sqrt(dx * dx + dy * dy);
        double ux = dx / length, uy = dy / length, half = .5;
        // Square caps of half a glyph pixel let crossing strokes meet without gaps.
        Vec3 a = grid(origin, across, up, pixel, x0 - ux * half, y0 - uy * half);
        Vec3 b = grid(origin, across, up, pixel, x1 + ux * half, y1 + uy * half);
        Vec3 side = across.scale(-uy * half * pixel).add(up.scale(ux * half * pixel));
        corner(buffer, pose, a.subtract(side), 0, 0, alpha);
        corner(buffer, pose, a.add(side), 0, 1, alpha);
        corner(buffer, pose, b.add(side), 1, 1, alpha);
        corner(buffer, pose, b.subtract(side), 1, 0, alpha);
    }

    private static Vec3 grid(Vec3 origin, Vec3 across, Vec3 up, double pixel, double x, double y) {
        return origin.add(across.scale(x * pixel)).add(up.scale(y * pixel));
    }

    private static void corner(EnergyGeometry.Sink buffer, Matrix4f pose, Vec3 p, float u, float v, float alpha) {
        EnergyGeometry.vertex(buffer, pose, (float) p.x, (float) p.y, (float) p.z, u, v,
                (PEARL >> 16 & 255) / 255f, (PEARL >> 8 & 255) / 255f, (PEARL & 255) / 255f, alpha);
    }
}
