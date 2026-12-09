package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Optional;

/**
 * 烬源王庭的<b>全王庭保护判据</b>（v2 方案 §2 / §8-1：王庭内禁止破坏与放置，爆炸也不破坏方块）。
 * <p>
 * 判据分两级，均只读、不加载区块：
 * <ol>
 *   <li><b>矩形预筛</b>：每个世界只有区域 (0,0) 的一座宫城，核心固定为
 *       x/z ∈ [4188, 4700)，中心 (4444,4444)、y ∈ [128, 255]（与 {@link PalacePrototypeLayout.Plan#box()} 一致）。
 *       已落盘的旧中心 (992,992) 继续进入实际结构检查，保留其保护；
 *       预筛外的坐标直接放行，破坏/放置事件的常态开销只有几次整数比较；</li>
 *   <li><b>实际结构</b>：命中预筛后，再确认该位置确有 {@link PalacePartitionStructure} 的分块。
 *       规划为 PENDING 但因群系、生成器配置等原因未生成的世界，不会把一片空地锁死。</li>
 * </ol>
 * 按结构<b>类</b>而非结构 id 判断：g10/g11/g11c… 各版本共用同一结构类型，新增版本无需改这里。
 * <p>只覆盖结构范围（y128 以上），不含 y127 的基岩分隔层与下层下界。
 */
public final class PalaceProtection {

    public static final int CORE_MIN_X = NetherLandmarkPlanner.SINGLE_PALACE_REGION * NetherLandmarkPlanner.PALACE_REGION
            + NetherLandmarkPlanner.SINGLE_PALACE_CORE_X;
    public static final int CORE_MIN_Z = NetherLandmarkPlanner.SINGLE_PALACE_REGION * NetherLandmarkPlanner.PALACE_REGION
            + NetherLandmarkPlanner.SINGLE_PALACE_CORE_Z;
    public static final int MIN_Y = PalacePrototypeLayout.ORIGIN_Y;
    public static final int MAX_Y = 255;
    private static final int LEGACY_CORE_MIN = 736;

    private PalaceProtection() {
    }

    /** 纯几何预筛：是否落在唯一宫城核心的包围盒内（不代表宫城已生成）。 */
    public static boolean inCoreEnvelope(int x, int y, int z) {
        return x >= CORE_MIN_X && x < CORE_MIN_X + NetherLandmarkPlanner.PALACE_SIZE
                && z >= CORE_MIN_Z && z < CORE_MIN_Z + NetherLandmarkPlanner.PALACE_SIZE
                && y >= MIN_Y && y <= MAX_Y;
    }

    /** 该方块是否属于已实际生成的王庭（破坏、放置、爆炸、生物破坏均据此拦截）。 */
    public static boolean isProtected(ServerLevel level, BlockPos pos) {
        return partitionAt(level, pos).isPresent();
    }

    /**
     * 返回该位置所在宫城分块的已落盘计划（含整座宫城共用的 {@code quarterTurns}），不在王庭内则为空。
     * <p>区块未加载时返回空：破坏/放置/爆炸只会发生在已加载区块，这里不触发同步加载。
     */
    public static Optional<PalacePrototypeLayout.Plan> partitionAt(ServerLevel level, BlockPos pos) {
        return pieceAt(level, pos).map(PalacePartitionPiece::plan);
    }

    /** 同 {@link #partitionAt}，但返回分块本身（可读 {@link PalacePartitionPiece#layout()}：原型或精修蓝图）。 */
    public static Optional<PalacePartitionPiece> pieceAt(ServerLevel level, BlockPos pos) {
        boolean legacyCore = pos.getX() >= LEGACY_CORE_MIN && pos.getX() < LEGACY_CORE_MIN + NetherLandmarkPlanner.PALACE_SIZE
                && pos.getZ() >= LEGACY_CORE_MIN && pos.getZ() < LEGACY_CORE_MIN + NetherLandmarkPlanner.PALACE_SIZE
                && pos.getY() >= MIN_Y && pos.getY() <= MAX_Y;
        if (level.dimension() != Level.NETHER || !(inCoreEnvelope(pos.getX(), pos.getY(), pos.getZ()) || legacyCore)
                || !level.hasChunkAt(pos)) {
            return Optional.empty();
        }
        var manager = level.structureManager();
        for (Structure structure : manager.getAllStructuresAt(pos).keySet()) {
            if (!(structure instanceof PalacePartitionStructure)) {
                continue;
            }
            var start = manager.getStructureWithPieceAt(pos, structure);
            if (!start.isValid()) {
                continue;
            }
            for (var piece : start.getPieces()) {
                if (piece instanceof PalacePartitionPiece partition && piece.getBoundingBox().isInside(pos)) {
                    return Optional.of(partition);
                }
            }
        }
        return Optional.empty();
    }
}
