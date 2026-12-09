package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.world.level.biome.BiomeSource;

/** Optional adapters expose a wrapper's source for identity checks, without replacing biome sampling. */
public interface DelegatingBiomeSource {
    BiomeSource forbiddenHex$originalSource();
}
