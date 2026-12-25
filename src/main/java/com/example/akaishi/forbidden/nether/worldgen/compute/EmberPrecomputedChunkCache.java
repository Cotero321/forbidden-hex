package com.example.akaishi.forbidden.nether.worldgen.compute;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Short-lived bounded cache bridging {@code BIOMES -> NOISE -> SURFACE} stages per {@link RandomState}.
 *
 * <p>Uses weak {@link RandomState} keys so switching saves or dimensions can never leak or cross-contaminate
 * precomputed chunks. Tracks surface-baked chunks so {@code EmberSurfaceMixin} can skip redundant surface scans
 * in O(1).
 */
public final class EmberPrecomputedChunkCache {
    private static final Cache<RandomState, Cache<Long, CompletableFuture<EmberChunkData>>> IN_FLIGHT =
            CacheBuilder.newBuilder().weakKeys().maximumSize(8).build();

    private static final Cache<RandomState, Cache<Long, Boolean>> SURFACE_BAKED =
            CacheBuilder.newBuilder().weakKeys().maximumSize(8).build();

    private EmberPrecomputedChunkCache() {
    }

    private static Cache<Long, CompletableFuture<EmberChunkData>> flightMap(RandomState rs) {
        return IN_FLIGHT.asMap().computeIfAbsent(rs, ignored ->
                CacheBuilder.newBuilder()
                        .maximumSize(C2MECompatBridge.recommendedPrecomputeCacheSize())
                        .build());
    }

    private static Cache<Long, Boolean> bakedMap(RandomState rs) {
        return SURFACE_BAKED.asMap().computeIfAbsent(rs, ignored ->
                CacheBuilder.newBuilder()
                        .maximumSize(C2MECompatBridge.recommendedPrecomputeCacheSize() * 2L)
                        .build());
    }

    public static void putFuture(RandomState rs, ChunkPos pos, CompletableFuture<EmberChunkData> future) {
        flightMap(rs).put(pos.toLong(), future);
    }

    public static boolean hasFuture(RandomState rs, ChunkPos pos) {
        Cache<Long, CompletableFuture<EmberChunkData>> map = IN_FLIGHT.getIfPresent(rs);
        return map != null && map.getIfPresent(pos.toLong()) != null;
    }

    /**
     * Atomically returns an existing in-flight future (e.g. from Phase 2 speculative prefetch)
     * or schedules a new one without removing it so {@code NOISE} can later consume it.
     */
    public static CompletableFuture<EmberChunkData> getOrCreateFuture(RandomState rs,
                                                                      ChunkPos pos,
                                                                      Supplier<CompletableFuture<EmberChunkData>> creator) {
        return flightMap(rs).asMap().computeIfAbsent(pos.toLong(), ignored -> creator.get());
    }

    /** Atomically removes and returns the precomputed chunk future if it was scheduled during BIOMES or prefetch. */
    public static CompletableFuture<EmberChunkData> takeFuture(RandomState rs, ChunkPos pos) {
        Cache<Long, CompletableFuture<EmberChunkData>> map = IN_FLIGHT.getIfPresent(rs);
        return map == null ? null : map.asMap().remove(pos.toLong());
    }

    public static void markSurfaceBaked(RandomState rs, ChunkPos pos) {
        bakedMap(rs).put(pos.toLong(), Boolean.TRUE);
    }

    /** Atomically consumes the surface-baked flag so {@code EmberSurfaceMixin} skips the redundant pass. */
    public static boolean consumeSurfaceBaked(RandomState rs, ChunkPos pos) {
        Cache<Long, Boolean> map = SURFACE_BAKED.getIfPresent(rs);
        return map != null && Boolean.TRUE.equals(map.asMap().remove(pos.toLong()));
    }

    public static void clearAll() {
        IN_FLIGHT.invalidateAll();
        SURFACE_BAKED.invalidateAll();
    }
}
