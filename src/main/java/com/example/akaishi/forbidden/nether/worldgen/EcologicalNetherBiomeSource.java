package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;

import java.util.stream.Stream;

/** G06 codec is separate so saved P0/G05 sources keep their original selection rules. */
public final class EcologicalNetherBiomeSource extends BiomeSource {
    public static final Codec<EcologicalNetherBiomeSource> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            MultiNoiseBiomeSource.CODEC.fieldOf("lower_source").forGetter(source -> source.lower),
            Biome.CODEC.fieldOf("ashen_meadow").forGetter(source -> source.meadow),
            Biome.CODEC.fieldOf("duskroot_woodland").forGetter(source -> source.woodland),
            Biome.CODEC.fieldOf("cinder_hills").forGetter(source -> source.hills),
            Biome.CODEC.fieldOf("soullight_hollows").forGetter(source -> source.hollows),
            Biome.CODEC.fieldOf("obsidian_tables").forGetter(source -> source.tables)
    ).apply(instance, EcologicalNetherBiomeSource::new));

    private final MultiNoiseBiomeSource lower;
    private final Holder<Biome> meadow, woodland, hills, hollows, tables;

    public EcologicalNetherBiomeSource(MultiNoiseBiomeSource lower, Holder<Biome> meadow, Holder<Biome> woodland,
                                       Holder<Biome> hills, Holder<Biome> hollows, Holder<Biome> tables) {
        this.lower = lower;
        this.meadow = meadow;
        this.woodland = woodland;
        this.hills = hills;
        this.hollows = hollows;
        this.tables = tables;
    }

    @Override
    protected Codec<? extends BiomeSource> codec() { return CODEC; }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(lower.possibleBiomes().stream(), Stream.of(meadow, woodland, hills, hollows, tables)).distinct();
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
        return select(quartY, sampler.sample(quartX, quartY, quartZ));
    }

    /** Public pure entry also permits boundary tests without constructing a seeded noise sampler. */
    public Holder<Biome> select(int quartY, Climate.TargetPoint point) {
        if (quartY < (LayeredNetherBiomeSource.UPPER_MIN_Y >> 2)) {
            // New upper channels must not affect the lower nearest-climate table.
            return lower.getNoiseBiome(new Climate.TargetPoint(point.temperature(), point.humidity(), 0, 0, 0, 0));
        }
        // These channels are the same bounded fields used by G05's height blend.
        if (point.erosion() >= Climate.quantizeCoord(.55F)) return tables;
        if (point.continentalness() >= Climate.quantizeCoord(.20F)) return hills;
        if (point.depth() <= Climate.quantizeCoord(150F) && point.humidity() >= Climate.quantizeCoord(.10F)) return hollows;
        if (point.humidity() >= Climate.quantizeCoord(.05F)) return woodland;
        return meadow;
    }
}
