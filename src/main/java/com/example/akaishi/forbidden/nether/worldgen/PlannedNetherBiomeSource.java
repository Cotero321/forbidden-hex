package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.stream.Stream;

/** Separate G08 identity with the unchanged G06 ecological selection contract. */
public final class PlannedNetherBiomeSource extends BiomeSource {
    public static final Codec<PlannedNetherBiomeSource> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            EcologicalNetherBiomeSource.CODEC.fieldOf("ecology").forGetter(source -> source.ecology),
            Codec.BOOL.optionalFieldOf("lower_feature_height_128", false).forGetter(source -> source.lowerFeatureHeight128),
            // New-world opt-in only: saved sources without the field keep their original output.
            Codec.BOOL.optionalFieldOf("lower_write_ceiling_128", false).forGetter(source -> source.lowerWriteCeiling128)
    ).apply(instance, PlannedNetherBiomeSource::new));
    private final EcologicalNetherBiomeSource ecology;
    private final boolean lowerFeatureHeight128;
    private final boolean lowerWriteCeiling128;

    public PlannedNetherBiomeSource(EcologicalNetherBiomeSource ecology) { this(ecology, false); }
    public PlannedNetherBiomeSource(EcologicalNetherBiomeSource ecology, boolean lowerFeatureHeight128) {
        this(ecology, lowerFeatureHeight128, false);
    }
    public PlannedNetherBiomeSource(EcologicalNetherBiomeSource ecology, boolean lowerFeatureHeight128,
                                    boolean lowerWriteCeiling128) {
        this.ecology = ecology;
        this.lowerFeatureHeight128 = lowerFeatureHeight128;
        this.lowerWriteCeiling128 = lowerWriteCeiling128;
    }
    public boolean lowerFeatureHeight128() { return lowerFeatureHeight128; }
    public boolean lowerWriteCeiling128() { return lowerWriteCeiling128; }
    @Override protected Codec<? extends BiomeSource> codec() { return CODEC; }
    @Override protected Stream<Holder<Biome>> collectPossibleBiomes() { return ecology.possibleBiomes().stream(); }
    @Override public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        return ecology.getNoiseBiome(x, y, z, sampler);
    }
}
