package com.example.akaishi.forbidden.nether.worldgen;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;

import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

/** Only immutable, seed-derived choices go here. Never retain a level, chunk or generation context. */
final class EmberSiteCache<T> {
    private record Cell(long seed, int x, int z, ChunkGenerator generator) {}

    // Weak keys use identity, so a new RandomState cannot inherit another world's climate results.
    private final Cache<Climate.Sampler, Cache<Cell, Optional<T>>> samplers =
            CacheBuilder.newBuilder().weakKeys().maximumSize(8).build();

    T get(long seed, Climate.Sampler sampler, ChunkGenerator generator, int x, int z, Supplier<T> select) {
        var cells = samplers.asMap().computeIfAbsent(sampler,
                ignored -> CacheBuilder.newBuilder().maximumSize(512).build());
        var cell = new Cell(seed, x, z, generator);
        try {
            // Guava per-segment loading coalesces concurrent C2ME misses on the same cell
            // without a coarse global lock.
            return cells.get(cell, () -> Optional.ofNullable(select.get())).orElse(null);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("EmberSiteCache load failed", e.getCause());
        }
    }

    void clearAll() {
        samplers.invalidateAll();
    }
}
