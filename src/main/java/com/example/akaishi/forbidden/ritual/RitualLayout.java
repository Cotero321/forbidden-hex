package com.example.akaishi.forbidden.ritual;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 仪式结构的固定布局（9×9，核心居中，4 向对称，所有槽位与核心同一 y 层）。
 * 偏移以 {dx, dz} 表示，dx 向东、dz 向南。见 docs/ritual-altar-structure.md §2。
 */
public final class RitualLayout {
    /** 槽位离核心的最远水平距离。 */
    public static final int REACH = 4;
    public static final int STABILIZER_SLOT_COUNT = 16;

    /** 12 格粉笔：核心周围 8 格 + 四向距离 2 的 4 格。 */
    public static final List<int[]> CHALK;
    /** 8 个基座位：四向距离 3 的 4 个 + 斜角 (±2,±2) 的 4 个。 */
    public static final List<int[]> PEDESTALS;
    /** 稳固物三档：一档四角 4 个、二档四向 4 个、三档 8 个。 */
    public static final List<List<int[]>> STABILIZER_TIERS;
    /** 三档摊平后的 16 个稳固物槽位，下标即核心保存的摘要下标。 */
    public static final List<int[]> STABILIZER_SLOTS;

    private static final byte NONE = 0;
    private static final byte CHALK_SLOT = 1;
    private static final byte PEDESTAL_SLOT = 2;
    private static final byte STABILIZER_SLOT = 3;
    private static final byte[][] GRID = new byte[REACH * 2 + 1][REACH * 2 + 1];

    static {
        List<int[]> chalk = new ArrayList<>();
        chalk.addAll(orbit(1, 1));
        chalk.addAll(orbit(1, 0));
        chalk.addAll(orbit(2, 0));
        CHALK = List.copyOf(chalk);

        List<int[]> pedestals = new ArrayList<>();
        pedestals.addAll(orbit(3, 0));
        pedestals.addAll(orbit(2, 2));
        PEDESTALS = List.copyOf(pedestals);

        STABILIZER_TIERS = List.of(List.copyOf(orbit(4, 4)), List.copyOf(orbit(4, 0)), List.copyOf(orbit(4, 2)));
        List<int[]> slots = new ArrayList<>();
        STABILIZER_TIERS.forEach(slots::addAll);
        STABILIZER_SLOTS = List.copyOf(slots);

        mark(CHALK, CHALK_SLOT);
        mark(PEDESTALS, PEDESTAL_SLOT);
        mark(STABILIZER_SLOTS, STABILIZER_SLOT);
    }

    private RitualLayout() {
    }

    /** (a,b) 在 4 向旋转与镜像下的全部不重复位置。 */
    private static List<int[]> orbit(int a, int b) {
        int[][] candidates = {{a, b}, {-a, b}, {a, -b}, {-a, -b}, {b, a}, {-b, a}, {b, -a}, {-b, -a}};
        Map<Integer, int[]> unique = new LinkedHashMap<>();
        for (int[] candidate : candidates) unique.putIfAbsent(candidate[0] * 16 + candidate[1], candidate);
        return new ArrayList<>(unique.values());
    }

    private static void mark(List<int[]> offsets, byte kind) {
        for (int[] offset : offsets) GRID[offset[0] + REACH][offset[1] + REACH] = kind;
    }

    private static byte at(int dx, int dz) {
        if (Math.abs(dx) > REACH || Math.abs(dz) > REACH) return NONE;
        return GRID[dx + REACH][dz + REACH];
    }

    /** 该偏移是否是任何一种结构槽位（核心自身不算）。用于变化监听的快速过滤。 */
    public static boolean isSlot(int dx, int dz) {
        return at(dx, dz) != NONE;
    }

    public static boolean isChalkSlot(int dx, int dz) {
        return at(dx, dz) == CHALK_SLOT;
    }
}
