package com.example.akaishi.forbidden.mixin;

import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Zero-reflection access to PerlinNoise octaves and scaling factors for Ember terrain acceleration. */
@Mixin(PerlinNoise.class)
public interface EmberPerlinNoiseAccessor {
    @Accessor("noiseLevels")
    ImprovedNoise[] forbiddenHex$noiseLevels();

    @Accessor("amplitudes")
    DoubleList forbiddenHex$amplitudes();

    @Accessor("firstOctave")
    int forbiddenHex$firstOctave();

    @Accessor("lowestFreqInputFactor")
    double forbiddenHex$lowestFreqInputFactor();

    @Accessor("lowestFreqValueFactor")
    double forbiddenHex$lowestFreqValueFactor();
}
