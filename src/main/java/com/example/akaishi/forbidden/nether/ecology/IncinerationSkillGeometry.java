package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.world.phys.Vec3;

/** Blockbench anchors converted to blocks. The Z axis faces north in the model. */
public final class IncinerationSkillGeometry {
    private IncinerationSkillGeometry() { }

    public static final Vec3 BOMB_RELEASE_OFFSET = new Vec3(-0.311778, 2.033054, -1.168722);
    private static final Vec3[] SWIPE = {
            new Vec3(1.479560, 1.760527, -0.161037),
            new Vec3(1.423895, 1.748508, -0.409720),
            new Vec3(1.322039, 1.755335, -0.649204),
            new Vec3(1.072234, 1.789960, -0.960318),
            new Vec3(0.744856, 1.811162, -1.192544),
            new Vec3(0.380453, 1.808314, -1.318802),
            new Vec3(0.145931, 1.786879, -1.320717),
            new Vec3(-0.042325, 1.763235, -1.277539),
            new Vec3(-0.220777, 1.738026, -1.203582),
            new Vec3(-0.364861, 1.706673, -1.115568),
            new Vec3(-0.480493, 1.669761, -1.019502),
            new Vec3(-0.532281, 1.621123, -0.948326),
            new Vec3(-0.542082, 1.570063, -0.918987)
    };
    private static final Vec3[] CHARGE = {
            new Vec3(-0.764877, 0.956638, -0.461337),
            new Vec3(-0.806865, 1.024558, -0.510259),
            new Vec3(-0.848589, 1.099612, -0.551042),
            new Vec3(-0.878644, 1.154488, -0.566357),
            new Vec3(-0.907660, 1.211635, -0.576161),
            new Vec3(-0.935137, 1.270578, -0.580467),
            new Vec3(-0.955448, 1.329026, -0.587601),
            new Vec3(-0.973068, 1.389960, -0.592326),
            new Vec3(-0.987753, 1.451678, -0.593363),
            new Vec3(-0.999288, 1.513793, -0.590801),
            new Vec3(-0.993472, 1.530643, -0.592380),
            new Vec3(-0.987030, 1.547332, -0.593718),
            new Vec3(-0.979980, 1.563851, -0.594803),
            new Vec3(-0.972337, 1.580190, -0.595621),
            new Vec3(-0.970380, 1.591397, -0.595593),
            new Vec3(-0.970579, 1.601593, -0.594687),
            new Vec3(-0.936189, 1.637613, -0.678255),
            new Vec3(-0.896162, 1.676530, -0.758337),
            new Vec3(-0.311778, 2.033054, -1.168722)
    };

    public static int swipePointCount() { return SWIPE.length; }
    public static Vec3 swipePoint(int index) { return SWIPE[index]; }
    public static Vec3 chargePosition(float age) {
        float progress = Math.max(0, Math.min(age - 5, CHARGE.length - 1));
        int from = (int) progress;
        return CHARGE[from].lerp(CHARGE[Math.min(CHARGE.length - 1, from + 1)], progress - from);
    }
}
