package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 通用大型结构外围自然护坡与地形混合引擎（Terrain Skirt，Common 双端安全）。
 *
 * <p>解决大型人工平台垂直切柱与起伏天然地形之间的生硬断层：
 * <ul>
 *   <li>在结构核心边界外侧 {@code skirtWidth} 格环带内，基于欧氏-切比雪夫混合距离 + 确定性双频 2D 值噪声，
 *       从台基缘 {@code originY - 1} 平滑倾斜过渡至天然地表；</li>
 *   <li>坡面分层铺设黑曜碎石（{@code obsidian_scree}）、焦壳玄武岩（{@code scorched_crust}）、
 *       烬石（{@code cinderstone}）与边缘深烬砖残砌，避免单调几何斜坡；</li>
 *   <li>同步沿倒斜切包络清除压在护坡正上方的半崖/浮石，并遵守 {@code foundationFloorLimit} 不封堵深层洞穴。</li>
 * </ul>
 */
public final class BlueprintTerrainSkirt {
    private static final long NOISE_SALT = 0x517CC1B727220A95L;

    private BlueprintTerrainSkirt() {
    }

    /** 计算 (x, z) 距半开核心矩形 [minX, maxX) × [minZ, maxZ) 外缘的欧氏距离；在核心内部返回 0。 */
    public static double distanceOutsideRect(int x, int z, int minX, int minZ, int maxX, int maxZ) {
        int dx = x < minX ? (minX - x) : (x >= maxX ? (x - maxX + 1) : 0);
        int dz = z < minZ ? (minZ - z) : (z >= maxZ ? (z - maxZ + 1) : 0);
        if (dx == 0 && dz == 0) return 0.0;
        return Math.sqrt((double) dx * dx + (double) dz * dz);
    }

    /** 确定性双频 2D 值噪声，返回 [-1, 1]。 */
    public static double noise2D(long seed, double x, double z) {
        double n1 = valueNoise(seed ^ NOISE_SALT, x * 0.14, z * 0.14);
        double n2 = valueNoise(seed ^ (NOISE_SALT * 3L), x * 0.37 + 19.3, z * 0.37 - 7.1);
        return Mth.clamp(n1 * 0.72 + n2 * 0.28, -1.0, 1.0);
    }

    private static double valueNoise(long seed, double x, double z) {
        int ix = Mth.floor(x);
        int iz = Mth.floor(z);
        double fx = x - ix;
        double fz = z - iz;
        double ux = fx * fx * (3.0 - 2.0 * fx);
        double uz = fz * fz * (3.0 - 2.0 * fz);
        double a = hashUnit(seed, ix, iz);
        double b = hashUnit(seed, ix + 1, iz);
        double c = hashUnit(seed, ix, iz + 1);
        double d = hashUnit(seed, ix + 1, iz + 1);
        return Mth.lerp(uz, Mth.lerp(ux, a, b), Mth.lerp(ux, c, d));
    }

    private static double hashUnit(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xBF58476D1CE4E5B9L);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h = h ^ (h >>> 31);
        return ((h >>> 40) & 0xFFFFFFL) * (2.0 / 16777216.0) - 1.0;
    }

    /**
     * 计算外围 (x, z) 处的护坡目标顶面 Y；若坐标不在护坡环带内则返回 {@link Integer#MIN_VALUE}。
     * <p>紧贴边缘（dist ≈ 1）时衔接 {@code originY - 1}，向外按平滑 Hermite 曲线叠加双频噪声自然滑落。
     */
    public static int sampleSkirtTopY(long seed, int x, int z,
                                      int minX, int minZ, int maxX, int maxZ,
                                      int originY, BlueprintMetadata.TerrainPolicy policy) {
        if (!policy.hasSkirt()) return Integer.MIN_VALUE;
        double dist = distanceOutsideRect(x, z, minX, minZ, maxX, maxZ);
        if (dist <= 0.0) return Integer.MIN_VALUE;
        double width = policy.skirtWidth();
        // 噪声轻微扰动外轮廓半径，消除方方正正的硬边
        double n = noise2D(seed, x, z);
        double effectiveWidth = Math.max(2.0, width + n * 2.2);
        if (dist > effectiveWidth) return Integer.MIN_VALUE;

        double t = Mth.clamp((dist - 1.0) / Math.max(1.0, effectiveWidth - 1.0), 0.0, 1.0);
        // 平滑陡缓结合曲线：近墙肩部稳重，中段陡降，远端缓接地形
        double smooth = t * t * (3.0 - 2.0 * t);
        double drop = smooth * policy.skirtSlopeDrop();
        // 紧贴墙根处收敛噪声，避免在城墙底部出现台阶豁口
        double noiseScale = Math.sin(t * Math.PI);
        double jitter = n * policy.skirtNoiseAmplitude() * noiseScale;
        int topY = (int) Math.round((originY - 1) - drop + jitter);
        return Math.min(originY - 1, Math.max(policy.foundationFloorLimit(), topY));
    }

    /** 计算外围护坡上方的清崖底面高度（随远离墙体呈 1.6:1 斜坡张开，防止悬崖反扣城墙）。 */
    public static int sampleOverhangClearStartY(int skirtTopY, double dist, int originY, int maxY) {
        int clearBase = Math.max(originY + 2, skirtTopY + 6 + (int) Math.round(dist * 1.4));
        return Math.min(maxY + 12, clearBase);
    }

    /** 为「烬源王庭」外围护坡环带区块执行自然护坡与清崖（仅在外围一圈区块触发，核心内零改动）。 */
    public static void placeForEmberCourt(WorldGenLevel level, ChunkPos chunk) {
        BlueprintMetadata meta = PalaceBlueprint.get().metadata();
        BlueprintMetadata.TerrainPolicy policy = meta.terrainPolicy();
        if (!policy.hasSkirt()) return;
        int margin = policy.skirtWidth() + 3;
        if (PalaceProtection.chunkInCore(chunk) || !PalaceProtection.chunkReserved(chunk, margin)) {
            return;
        }
        placeForChunk(level, chunk,
                PalaceProtection.CORE_MIN_X, PalaceProtection.CORE_MIN_Z,
                PalaceProtection.CORE_MAX_X, PalaceProtection.CORE_MAX_Z,
                meta.originY(), PalacePrototypeLayout.MAX_Y, policy);
    }

    /** 通用区块级自然护坡放置器，供任意大型结构复用。 */
    public static void placeForChunk(WorldGenLevel level, ChunkPos chunk,
                                     int coreMinX, int coreMinZ, int coreMaxX, int coreMaxZ,
                                     int originY, int structureMaxY,
                                     BlueprintMetadata.TerrainPolicy policy) {
        if (!policy.hasSkirt()) return;
        long seed = level.getSeed();
        int minX = chunk.getMinBlockX(), maxX = chunk.getMaxBlockX();
        int minZ = chunk.getMinBlockZ(), maxZ = chunk.getMaxBlockZ();
        int floorLimit = Math.max(policy.foundationFloorLimit(), level.getMinBuildHeight());
        int clearTop = Math.min(policy.cliffClearMaxY(), level.getMaxBuildHeight() - 1);

        BlockState scree = NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState();
        BlockState cinderstone = NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
        BlockState crust = EmberMasonry.CRUST.get().defaultBlockState();
        BlockState deepBricks = EmberMasonry.BRICKS.get().defaultBlockState();
        BlockState tuff = EmberMasonry.TUFF.get().defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        var cursor = new BlockPos.MutableBlockPos();
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                int skirtTop = sampleSkirtTopY(seed, x, z, coreMinX, coreMinZ, coreMaxX, coreMaxZ, originY, policy);
                if (skirtTop == Integer.MIN_VALUE) continue;
                double dist = distanceOutsideRect(x, z, coreMinX, coreMinZ, coreMaxX, coreMaxZ);
                double n = noise2D(seed ^ 0x243F6A8885A308D3L, x * 1.3, z * 1.3);

                // 1) 若开启清崖，切去压在护坡斜面上方的悬空山体，保留远端山势
                if (policy.skirtClearOverhang()) {
                    int clearStart = sampleOverhangClearStartY(skirtTop, dist, originY, structureMaxY);
                    for (int y = clearStart; y <= clearTop; y++) {
                        cursor.set(x, y, z);
                        if (!level.getBlockState(cursor).isAir()) {
                            level.setBlock(cursor, air, 2);
                        }
                    }
                }

                // 2) 自护坡顶面向下逐层填筑碎石与玄武岩基岩，遇到连续 3 格天然实地后自然收尾
                int solidRun = 0;
                for (int y = skirtTop; y >= floorLimit; y--) {
                    cursor.set(x, y, z);
                    BlockState existing = level.getBlockState(cursor);
                    boolean sturdy = existing.getFluidState().isEmpty()
                            && existing.isFaceSturdy(level, cursor, Direction.UP);
                    if (sturdy) {
                        if (++solidRun >= 3) break;
                        continue;
                    }
                    solidRun = 0;
                    int depthBelowTop = skirtTop - y;
                    BlockState fill;
                    if (dist <= 2.3 && depthBelowTop <= 2 && n > -0.15) {
                        fill = deepBricks;
                    } else if (depthBelowTop == 0) {
                        fill = n > 0.25 ? scree : (n < -0.3 ? tuff : crust);
                    } else if (depthBelowTop <= 3) {
                        fill = n > 0.0 ? crust : cinderstone;
                    } else {
                        fill = cinderstone;
                    }
                    level.setBlock(cursor, fill, 2);
                }
            }
        }
    }
}
