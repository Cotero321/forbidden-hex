package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/**
 * Places the 2x2 Ember Court partitions (256x104x256, centred at (2048, 2048), Y=96..199)
 * into the Ember dimension without touching EmberTerrainDensity or the GPU terrain shader.
 */
public final class PalacePartitionStructure extends Structure {
    public static final Codec<PalacePartitionStructure> CODEC = RecordCodecBuilder.create(i -> i.group(
            settingsCodec(i),
            Codec.intRange(10, 20).optionalFieldOf("generation_version", 20).forGetter(s -> s.generationVersion)
    ).apply(i, PalacePartitionStructure::new));

    private static final ResourceKey<NoiseGeneratorSettings> EMBER =
            ResourceKey.create(Registries.NOISE_SETTINGS, new ResourceLocation("forbidden_hex", "ember"));
    private static final long ROTATION_SALT = 0x4bbd7a253c9086e1L;

    private final int generationVersion;

    public PalacePartitionStructure(StructureSettings settings) {
        this(settings, 20);
    }

    public PalacePartitionStructure(StructureSettings settings, int generationVersion) {
        super(settings);
        this.generationVersion = generationVersion;
    }

    /** Seed-deterministic whole-palace quarter-turn rotation shared across all 2x2 partitions. */
    public static int quarterTurnsForSeed(long seed) {
        return Math.floorMod((int) RandomSupport.mixStafford13(seed ^ ROTATION_SALT), 4);
    }

    @Override
    public StructureType<?> type() {
        return NetherWorldgen.PALACE_STRUCTURE.get();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        if (!(c.chunkGenerator() instanceof NoiseBasedChunkGenerator gen) || !gen.stable(EMBER)) {
            return Optional.empty();
        }
        int bx = c.chunkPos().getMinBlockX();
        int bz = c.chunkPos().getMinBlockZ();
        int dx = bx - PalaceProtection.CORE_MIN_X;
        int dz = bz - PalaceProtection.CORE_MIN_Z;
        if ((dx != 0 && dx != NetherLandmarkPlanner.PARTITION_SIZE)
                || (dz != 0 && dz != NetherLandmarkPlanner.PARTITION_SIZE)) {
            return Optional.empty();
        }
        int gridX = dx / NetherLandmarkPlanner.PARTITION_SIZE;
        int gridZ = dz / NetherLandmarkPlanner.PARTITION_SIZE;
        var plan = new PalacePrototypeLayout.Plan(
                PalaceProtection.CORE_MIN_X, PalaceProtection.CORE_MIN_Z,
                quarterTurnsForSeed(c.seed()), gridX, gridZ);
        BlockPos anchor = new BlockPos(bx + 64, PalacePrototypeLayout.ORIGIN_Y, bz + 64);
        return Optional.of(new GenerationStub(anchor, builder -> builder.addPiece(new PalacePartitionPiece(plan))));
    }
}
