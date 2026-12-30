package com.example.akaishi.forbidden.sound.composer;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * 空间声学环境感知器（Common 双端安全，零客户端类引用）。
 *
 * <p>通过有界 9 射线体素探测（1 条垂直天顶射线 + 8 条水平 45° 步进射线，不触发区块加载）
 * 估算听者所在空间的遮蔽度、石材反射率与挑高，将其分类为 5 种声学环境，用于驱动
 * {@link SoundBudgetPlanner} 的音量/音高塑形与大厅/洞窟轻混响反射尾音：</p>
 * <ul>
 *   <li>{@link Environment#STONE_HALL}：如「烬源王庭」高挑大理石主殿（高挑高 + 高石材反射）→ 3 tick 轻混响回声尾音；</li>
 *   <li>{@link Environment#DEEP_CAVERN}：地下洞窟与墓廊（高封闭 + 低/中挑高）→ 2 tick 紧凑洞窟反射尾音；</li>
 *   <li>{@link Environment#HIGH_ALTITUDE}：高空/高塔风口（开阔无顶 + Y ≥ 145）→ 通透微高音、略轻衰减；</li>
 *   <li>{@link Environment#UNDERWATER}：水下/流体浸没 → 低沉闷响衰减、无回声；</li>
 *   <li>{@link Environment#OPEN_SKY}：常规露天环境 → 干声直出。</li>
 * </ul>
 */
public final class SpatialAcoustics {
    public static final int MAX_CEILING_PROBE = 24;
    public static final int MAX_WALL_PROBE = 8;
    public static final double HIGH_ALTITUDE_Y = 145.0;
    public static final float LOOP_SMOOTH_ALPHA = 0.25f;

    private static final int[][] HORIZONTAL_DIRS = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    public enum Environment {
        OPEN_SKY,
        STONE_HALL,
        DEEP_CAVERN,
        HIGH_ALTITUDE,
        UNDERWATER
    }

    /** 不可变空间声学剖面，供 {@link SoundBudgetPlanner} 零分配读取。 */
    public record Profile(
            Environment environment,
            float enclosureRatio,
            float stoneReflectivity,
            int ceilingHeight,
            float volumeGain,
            float pitchShift,
            int echoDelayTicks,
            float echoGain
    ) {
        public static final Profile OPEN_DEFAULT = new Profile(
                Environment.OPEN_SKY, 0f, 0f, MAX_CEILING_PROBE, 1.0f, 1.0f, 0, 0f);

        public boolean hasReflection() {
            return echoDelayTicks > 0 && echoGain > 0.02f;
        }

        public String summary() {
            return String.format(Locale.ROOT, "%s(enc=%.2f stone=%.2f ceil=%d echo=%dt/%.2f)",
                    environment.name(), enclosureRatio, stoneReflectivity, ceilingHeight, echoDelayTicks, echoGain);
        }
    }

    private SpatialAcoustics() {
    }

    /** 纯数学分类器（无世界对象依赖），供离线自检与单元测试精确校验 5 种声学环境。 */
    public static Profile classify(boolean underwater, float enclosureRatio, float stoneReflectivity,
                                   int ceilingHeight, double worldY) {
        float enc = clamp01(enclosureRatio);
        float stone = clamp01(stoneReflectivity);
        int ceil = Math.max(0, Math.min(MAX_CEILING_PROBE, ceilingHeight));

        if (underwater) {
            return new Profile(Environment.UNDERWATER, enc, stone, ceil, 0.78f, 0.84f, 0, 0f);
        }
        if (enc >= 0.45f && ceil >= 8 && ceil < MAX_CEILING_PROBE && stone >= 0.45f) {
            // 高挑石构殿堂（如烬源王庭主殿）：饱满略亮的声场与 3 tick 轻混响回声
            float tail = Math.min(0.28f, 0.16f + stone * 0.12f);
            return new Profile(Environment.STONE_HALL, enc, stone, ceil, 1.05f, 0.985f, 3, tail);
        }
        if (enc >= 0.55f && ceil < MAX_CEILING_PROBE) {
            // 封闭地下洞窟或墓廊：紧凑 2 tick 岩壁反射
            float tail = Math.min(0.22f, 0.12f + stone * 0.10f);
            return new Profile(Environment.DEEP_CAVERN, enc, stone, ceil, 1.02f, 0.96f, 2, tail);
        }
        if (enc < 0.20f && ceil >= MAX_CEILING_PROBE && worldY >= HIGH_ALTITUDE_Y) {
            // 高空/高塔风口：空气稀薄通透感
            return new Profile(Environment.HIGH_ALTITUDE, enc, stone, ceil, 0.92f, 1.03f, 0, 0f);
        }
        return new Profile(Environment.OPEN_SKY, enc, stone, ceil, 1.0f, 1.0f, 0, 0f);
    }

    /** 轻量有界体素探针：仅扫描听者附近 9 条短射线（最多 24 + 8×8 = 88 格），每 10 tick 采样一次零卡顿。 */
    public static Profile probe(BlockGetter level, Vec3 eyePos) {
        if (level == null || eyePos == null
                || !Double.isFinite(eyePos.x) || !Double.isFinite(eyePos.y) || !Double.isFinite(eyePos.z)) {
            return Profile.OPEN_DEFAULT;
        }
        BlockPos origin = BlockPos.containing(eyePos.x, eyePos.y, eyePos.z);
        BlockState atEye = level.getBlockState(origin);
        boolean underwater = !atEye.getFluidState().isEmpty();
        if (underwater) {
            return classify(true, 1.0f, 0f, 0, eyePos.y);
        }

        var cursor = new BlockPos.MutableBlockPos();
        int ceiling = MAX_CEILING_PROBE;
        int totalHits = 0;
        int reflectiveHits = 0;

        // 1) 垂直天顶探测
        for (int dy = 1; dy <= MAX_CEILING_PROBE; dy++) {
            cursor.set(origin.getX(), origin.getY() + dy, origin.getZ());
            BlockState state = level.getBlockState(cursor);
            if (isAcousticBlocker(state, level, cursor)) {
                ceiling = dy;
                totalHits++;
                if (isReflectiveSurface(state)) reflectiveHits++;
                break;
            }
        }

        // 2) 8 向水平探测
        int wallHits = 0;
        for (int[] dir : HORIZONTAL_DIRS) {
            for (int step = 1; step <= MAX_WALL_PROBE; step++) {
                cursor.set(origin.getX() + dir[0] * step, origin.getY(), origin.getZ() + dir[1] * step);
                BlockState state = level.getBlockState(cursor);
                if (isAcousticBlocker(state, level, cursor)) {
                    wallHits++;
                    totalHits++;
                    if (isReflectiveSurface(state)) reflectiveHits++;
                    break;
                }
            }
        }

        float ceilingScore = ceiling < MAX_CEILING_PROBE ? 1.0f : 0.0f;
        float enclosure = (ceilingScore * 0.42f) + (wallHits / (float) HORIZONTAL_DIRS.length) * 0.58f;
        float reflectivity = totalHits == 0 ? 0f : (reflectiveHits / (float) totalHits);
        return classify(false, enclosure, reflectivity, ceiling, eyePos.y);
    }

    private static boolean isAcousticBlocker(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.isAir() && state.getFluidState().isEmpty() && !state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isReflectiveSurface(BlockState state) {
        SoundType st = state.getSoundType();
        return st == SoundType.STONE
                || st == SoundType.DEEPSLATE
                || st == SoundType.DEEPSLATE_BRICKS
                || st == SoundType.POLISHED_DEEPSLATE
                || st == SoundType.BASALT
                || st == SoundType.NETHER_BRICKS
                || st == SoundType.METAL
                || st == SoundType.GLASS
                || st == SoundType.AMETHYST
                || st == SoundType.CALCITE
                || st == SoundType.GILDED_BLACKSTONE;
    }

    /** 持续循环音效（引导/远古结界）的空间声场音量倍率（水下显著闷响，石殿/洞窟略增厚）。 */
    public static float loopVolumeGain(Profile profile) {
        if (profile == null) return 1.0f;
        return switch (profile.environment()) {
            case UNDERWATER -> 0.72f;
            case STONE_HALL -> 1.06f;
            case DEEP_CAVERN -> 1.03f;
            case HIGH_ALTITUDE -> 0.90f;
            case OPEN_SKY -> 1.0f;
        };
    }

    /** 持续循环音效（引导/远古结界）的空间声场音高倍率（水下低沉闷响，高空通透上扬）。 */
    public static float loopPitchShift(Profile profile) {
        if (profile == null) return 1.0f;
        return switch (profile.environment()) {
            case UNDERWATER -> 0.82f;
            case DEEP_CAVERN -> 0.96f;
            case STONE_HALL -> 0.985f;
            case HIGH_ALTITUDE -> 1.03f;
            case OPEN_SKY -> 1.0f;
        };
    }

    /** 循环音轨跨声场平滑插值（避免进出水面或跨入殿堂时音量/音高硬切爆音）。 */
    public static float smoothStep(float current, float target, float alpha) {
        if (!Float.isFinite(target)) return Float.isFinite(current) ? current : 1.0f;
        if (!Float.isFinite(current)) return target;
        float a = clamp01(alpha);
        float next = current + (target - current) * a;
        return Math.abs(target - next) < 1e-4f ? target : next;
    }

    private static float clamp01(float v) {
        return Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 0f;
    }
}
