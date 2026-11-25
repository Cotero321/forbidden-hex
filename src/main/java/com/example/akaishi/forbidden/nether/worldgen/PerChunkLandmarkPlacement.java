package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

/** One seeded draw per chunk, with random-spread's locate traversal at spacing one. */
public final class PerChunkLandmarkPlacement extends RandomSpreadStructurePlacement {
    public static final Codec<PerChunkLandmarkPlacement> CODEC = Codec.intRange(0, Integer.MAX_VALUE)
            .fieldOf("salt").xmap(PerChunkLandmarkPlacement::new, PerChunkLandmarkPlacement::salt).codec();
    static final ResourceLocation PASSAGE_SET = new ResourceLocation("forbidden_hex", "t1_passage_g14");
    static final ResourceLocation PASSAGE_F_SET = new ResourceLocation("forbidden_hex", "t1_passage_g11f");

    private PerChunkLandmarkPlacement(int salt) {
        super(1, 0, RandomSpreadType.LINEAR, salt);
    }

    static PerChunkLandmarkPlacement find(RegistryAccess registry, ResourceLocation id) {
        var set = registry.registryOrThrow(Registries.STRUCTURE_SET).get(id);
        return set != null && set.placement() instanceof PerChunkLandmarkPlacement placement ? placement : null;
    }

    boolean rolls(long seed, int x, int z) {
        var random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureWithSalt(seed, x, z, salt());
        return random.nextInt(1000) == 0;
    }

    @Override protected boolean isPlacementChunk(ChunkGeneratorStructureState state, int x, int z) {
        return rolls(state.getLevelSeed(), x, z);
    }

    @Override public ChunkPos getPotentialStructureChunk(long seed, int x, int z) {
        return new ChunkPos(x, z);
    }

    @Override public StructurePlacementType<?> type() { return NetherWorldgen.PER_CHUNK_LANDMARK.get(); }
}
