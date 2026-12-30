package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberGate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Optional;

/**
 * 烬源王庭的<b>全王庭保护判据与【余烬】地物避让边界</b>。
 * <p>
 * 判据分两级，均只读、不加载区块：
 * <ol>
 *   <li><b>矩形预筛</b>：【余烬】维度唯一一座 256×104×256 王庭固定于
 *       x/z ∈ [1920, 2176)（中心 2048, 2048）、y ∈ [96, 199]；
 *       预筛外的坐标直接放行，破坏/放置事件的常态开销只有几次整数比较；</li>
 *   <li><b>实际结构</b>：命中预筛后，再确认该位置确有 {@link PalacePartitionStructure} 的分块。</li>
 * </ol>
 */
public final class PalaceProtection {

    public static final int CORE_MIN_X = NetherLandmarkPlanner.SINGLE_PALACE_REGION * NetherLandmarkPlanner.PALACE_REGION
            + NetherLandmarkPlanner.SINGLE_PALACE_CORE_X;
    public static final int CORE_MIN_Z = NetherLandmarkPlanner.SINGLE_PALACE_REGION * NetherLandmarkPlanner.PALACE_REGION
            + NetherLandmarkPlanner.SINGLE_PALACE_CORE_Z;
    public static final int CORE_MAX_X = CORE_MIN_X + NetherLandmarkPlanner.PALACE_SIZE;
    public static final int CORE_MAX_Z = CORE_MIN_Z + NetherLandmarkPlanner.PALACE_SIZE;
    public static final int MIN_Y = PalacePrototypeLayout.ORIGIN_Y;
    public static final int MAX_Y = PalacePrototypeLayout.MAX_Y;
    public static final int RESERVATION_MARGIN = NetherLandmarkPlanner.PALACE_TRANSITION;

    private PalaceProtection() {
    }

    /** 水平坐标是否落在王庭 256×256 核心投影内。 */
    public static boolean inCoreXZ(int x, int z) {
        return x >= CORE_MIN_X && x < CORE_MAX_X && z >= CORE_MIN_Z && z < CORE_MAX_Z;
    }

    /** 水平坐标是否落在王庭核心及其外围 margin 格避让区内（供【余烬】火山/聚落/地标避让）。 */
    public static boolean inReservedXZ(int x, int z, int margin) {
        return x >= CORE_MIN_X - margin && x < CORE_MAX_X + margin
                && z >= CORE_MIN_Z - margin && z < CORE_MAX_Z + margin;
    }

    /** 区块是否与王庭 256×256 核心投影重叠。 */
    public static boolean chunkInCore(ChunkPos chunk) {
        return chunkReserved(chunk, 0);
    }

    /** 区块是否与王庭核心及其外围 blockMargin 格避让区重叠。 */
    public static boolean chunkReserved(ChunkPos chunk, int blockMargin) {
        return chunk.getMaxBlockX() >= CORE_MIN_X - blockMargin
                && chunk.getMinBlockX() < CORE_MAX_X + blockMargin
                && chunk.getMaxBlockZ() >= CORE_MIN_Z - blockMargin
                && chunk.getMinBlockZ() < CORE_MAX_Z + blockMargin;
    }

    /** 纯几何预筛：是否落在唯一宫城核心的包围盒内（不代表宫城已生成）。 */
    public static boolean inCoreEnvelope(int x, int y, int z) {
        return inCoreXZ(x, z) && y >= MIN_Y && y <= MAX_Y;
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

    /** 同 {@link #partitionAt}，但返回分块本身。 */
    public static Optional<PalacePartitionPiece> pieceAt(ServerLevel level, BlockPos pos) {
        if (level.dimension() != EmberGate.EMBER || !inCoreEnvelope(pos.getX(), pos.getY(), pos.getZ())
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
