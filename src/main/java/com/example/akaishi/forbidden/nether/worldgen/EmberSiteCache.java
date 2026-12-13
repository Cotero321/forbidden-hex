package com.example.akaishi.forbidden.nether.worldgen;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;

import java.util.Optional;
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
        var cached = cells.getIfPresent(cell);
        if (cached != null) return cached.orElse(null);
        // Duplicate cold misses are safe. Never hold a cache lock during terrain or biome sampling.
        T result = select.get();
        cells.put(cell, Optional.ofNullable(result));
        return result;
    }
}
