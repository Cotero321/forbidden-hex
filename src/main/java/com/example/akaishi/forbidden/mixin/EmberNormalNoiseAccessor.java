package com.example.akaishi.forbidden.mixin;

import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Zero-reflection access to NormalNoise inner PerlinNoise pair and valueFactor. */
@Mixin(NormalNoise.class)
public interface EmberNormalNoiseAccessor {
    @Accessor("valueFactor")
    double forbiddenHex$valueFactor();

    @Accessor("first")
    PerlinNoise forbiddenHex$first();

    @Accessor("second")
    PerlinNoise forbiddenHex$second();
}
