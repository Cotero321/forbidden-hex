package com.example.akaishi.forbidden.nether.worldgen.compute;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Short-lived cache passing exact {@code 16 x 16} column climate {@code (moisture, ridge)}
 * and {@code basinActivityMask} from fused terrain generation to {@code EmberBasins.place(...)}.
 */
public final class EmberColumnClimateCache {
    public record ColumnClimate(double[] moisture, double[] ridge, int basinMask) {
        public double moistureAt(int lx, int lz) {
            return moisture[(lx << 4) | lz];
        }

        public double ridgeAt(int lx, int lz) {
            return ridge[(lx << 4) | lz];
        }

        public boolean hasAnyNonRiverBasin() {
            return (basinMask & (EmberChunkData.MASK_WATER_BASIN
                    | EmberChunkData.MASK_LAVA_BASIN
                    | EmberChunkData.MASK_HIGH_WATER)) != 0;
        }
    }

    private static final Cache<RandomState, Cache<Long, ColumnClimate>> CACHE =
            CacheBuilder.newBuilder().weakKeys().maximumSize(8).build();

    private EmberColumnClimateCache() {
    }

    public static void put(RandomState rs, ChunkPos pos, double[] moisture, double[] ridge, int basinMask) {
        Cache<Long, ColumnClimate> map = CACHE.asMap().computeIfAbsent(rs, ignored ->
                CacheBuilder.newBuilder()
                        .maximumSize(C2MECompatBridge.recommendedClimateCacheSize())
                        .build());
        map.put(pos.toLong(), new ColumnClimate(moisture, ridge, basinMask));
    }

    public static ColumnClimate get(RandomState rs, ChunkPos pos) {
        Cache<Long, ColumnClimate> map = CACHE.getIfPresent(rs);
        return map == null ? null : map.getIfPresent(pos.toLong());
    }

    public static void clearAll() {
        CACHE.invalidateAll();
    }
}
