package com.example.akaishi.forbidden.nether.worldgen;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/** G11b opt-in is serialized in the new-world preset; older saved sources default to false. */
public final class LowerNetherDecoration {
    private static final List<ResourceKey<Biome>> VANILLA_LOWER = List.of(Biomes.NETHER_WASTES,
            Biomes.SOUL_SAND_VALLEY, Biomes.CRIMSON_FOREST, Biomes.WARPED_FOREST, Biomes.BASALT_DELTAS);
    private LowerNetherDecoration() { }

    public static boolean enabled(ChunkGenerator generator) {
        return generator instanceof NoiseBasedChunkGenerator noise && (noise.stable(NetherWorldgen.G11_SETTINGS)||noise.stable(NetherWorldgen.G11C_SETTINGS)||noise.stable(NetherWorldgen.G11D_SETTINGS)||noise.stable(NetherWorldgen.G11E_SETTINGS)||NetherWorldgen.isG11F(noise)||NetherWorldgen.isG14(noise))
                && NetherWorldgen.originalBiomeSource(noise.getBiomeSource()) instanceof PlannedNetherBiomeSource source && source.lowerFeatureHeight128();
    }

    /** Only registered vanilla top-level features actually present in the five lower biomes. */
    public static boolean usesLowerHeight(WorldGenLevel world, ChunkGenerator generator,
                                          Optional<PlacedFeature> topFeature) {
        return enabled(generator) && isLowerVanillaTop(world, topFeature);
    }

    /** Separate opt-in (G10..G14 layered profiles); independent of the anchor clamp flag. */
    public static boolean writeCeilingEnabled(ChunkGenerator generator) {
        return generator instanceof NoiseBasedChunkGenerator noise && NetherWorldgen.isLayered(noise)
                && NetherWorldgen.originalBiomeSource(noise.getBiomeSource()) instanceof PlannedNetherBiomeSource source && source.lowerWriteCeiling128();
    }

    public static boolean usesWriteCeiling(WorldGenLevel world, ChunkGenerator generator,
                                           Optional<PlacedFeature> topFeature) {
        return writeCeilingEnabled(generator) && isLowerVanillaTop(world, topFeature);
    }

    private static boolean isLowerVanillaTop(WorldGenLevel world, Optional<PlacedFeature> topFeature) {
        if (topFeature.isEmpty()) return false;
        var features = world.registryAccess().registryOrThrow(Registries.PLACED_FEATURE);
        var key = features.getResourceKey(topFeature.get());
        if (key.isEmpty() || !key.get().location().getNamespace().equals("minecraft")) return false;
        var biomes = world.registryAccess().registryOrThrow(Registries.BIOME);
        for (var biome : VANILLA_LOWER) {
            if (biomes.getOrThrow(biome).getGenerationSettings().hasFeature(topFeature.get())) {
                return true;
            }
        }
        return false;
    }
}
