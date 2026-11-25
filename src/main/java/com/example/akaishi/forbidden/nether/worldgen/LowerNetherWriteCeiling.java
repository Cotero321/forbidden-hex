package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

/**
 * While a lower vanilla top-level feature (and every inline feature nested in it) is placing,
 * world-generation writes at or above the upper floor are refused. Placement anchors are already
 * clamped below 128; this closes the y_spread / growth overshoot across the bedrock divider.
 * Uses the same opt-in gate as the anchor clamp, so profiles without the flag are unchanged.
 */
public final class LowerNetherWriteCeiling {
    /** [0] current placeWithContext depth, [1] depth that opened the lower scope (0 = none). */
    private static final ThreadLocal<int[]> STATE = ThreadLocal.withInitial(() -> new int[2]);
    private LowerNetherWriteCeiling() { }

    public static void enter(PlacementContext context) {
        int[] s = STATE.get();
        s[0]++;
        if (s[1] == 0 && LowerNetherDecoration.usesWriteCeiling(context.getLevel(), context.generator(), context.topFeature())) {
            s[1] = s[0];
        }
    }

    public static void exit() {
        int[] s = STATE.get();
        if (s[1] == s[0]) s[1] = 0;
        if (s[0] > 0) s[0]--;
    }

    /** Called at the start of each chunk's decoration so an aborted placement cannot leak scope. */
    public static void reset() {
        int[] s = STATE.get();
        s[0] = 0;
        s[1] = 0;
    }

    public static boolean active() {
        return STATE.get()[1] > 0;
    }

    public static boolean blocks(BlockPos pos) {
        return active() && pos.getY() >= LayeredNetherBiomeSource.UPPER_MIN_Y;
    }
}
