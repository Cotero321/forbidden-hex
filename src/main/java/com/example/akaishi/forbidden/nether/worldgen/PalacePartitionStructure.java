package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/**
 * Retained structure type for existing Agaitolos palace saves and {@link PalaceProtection}.
 * Legacy dual-layer Nether worldgen placement is retired.
 */
public final class PalacePartitionStructure extends Structure {
    public static final Codec<PalacePartitionStructure> CODEC = RecordCodecBuilder.create(i -> i.group(
            settingsCodec(i),
            Codec.intRange(10, 16).optionalFieldOf("generation_version", 10).forGetter(s -> s.generationVersion)
    ).apply(i, PalacePartitionStructure::new));
    private final int generationVersion;

    public PalacePartitionStructure(StructureSettings settings) {
        this(settings, 10);
    }

    public PalacePartitionStructure(StructureSettings settings, int generationVersion) {
        super(settings);
        this.generationVersion = generationVersion;
    }

    @Override
    public StructureType<?> type() {
        return NetherWorldgen.PALACE_STRUCTURE.get();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        return Optional.empty();
    }
}
