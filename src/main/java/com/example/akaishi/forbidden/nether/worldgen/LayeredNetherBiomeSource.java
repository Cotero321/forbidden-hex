package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;

import java.util.stream.Stream;

/** P0 vertical split. All seeded fields come from the supplied RandomState sampler. */
public final class LayeredNetherBiomeSource extends BiomeSource {
    public static final int UPPER_MIN_Y = 128;
    public static final Codec<LayeredNetherBiomeSource> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            MultiNoiseBiomeSource.CODEC.fieldOf("lower_source").forGetter(source -> source.lower),
            Biome.CODEC.fieldOf("upper_plain").forGetter(source -> source.upperPlain),
            Biome.CODEC.fieldOf("upper_hills").forGetter(source -> source.upperHills)
    ).apply(instance, LayeredNetherBiomeSource::new));

    private final MultiNoiseBiomeSource lower;
    private final Holder<Biome> upperPlain;
    private final Holder<Biome> upperHills;

    public LayeredNetherBiomeSource(MultiNoiseBiomeSource lower, Holder<Biome> upperPlain, Holder<Biome> upperHills) {
        this.lower = lower;
        this.upperPlain = upperPlain;
        this.upperHills = upperHills;
    }

    @Override
    protected Codec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(lower.possibleBiomes().stream(), Stream.of(upperPlain, upperHills)).distinct();
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
        Climate.TargetPoint point = sampler.sample(quartX, quartY, quartZ);
        if (quartY >= (UPPER_MIN_Y >> 2)) {
            return point.continentalness() > 0 ? upperHills : upperPlain;
        }
        // Vanilla Nether uses temperature/humidity. New upper channels must not move its five biomes.
        return lower.getNoiseBiome(new Climate.TargetPoint(point.temperature(), point.humidity(), 0, 0, 0, 0));
    }
}
