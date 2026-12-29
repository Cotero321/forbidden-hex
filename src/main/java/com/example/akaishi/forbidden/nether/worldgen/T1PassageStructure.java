package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/**
 * Retained structure type for existing saves carrying {@link T1PassagePiece} or {@link NetherSettlementPiece}.
 * Legacy dual-layer Nether worldgen placement is retired.
 */
public final class T1PassageStructure extends Structure {
    public static final Codec<T1PassageStructure> CODEC = RecordCodecBuilder.create(i -> i.group(
            settingsCodec(i),
            Codec.intRange(9, 16).optionalFieldOf("generation_version", 9).forGetter(s -> s.generationVersion)
    ).apply(i, T1PassageStructure::new));
    private final int generationVersion;

    public T1PassageStructure(StructureSettings settings) {
        this(settings, 9);
    }

    public T1PassageStructure(StructureSettings settings, int generationVersion) {
        super(settings);
        this.generationVersion = generationVersion;
    }

    @Override
    public StructureType<?> type() {
        return NetherWorldgen.T1_STRUCTURE.get();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        return Optional.empty();
    }
}
