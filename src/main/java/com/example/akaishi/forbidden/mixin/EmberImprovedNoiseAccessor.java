package com.example.akaishi.forbidden.mixin;

import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Zero-reflection access to ImprovedNoise permutation table for Ember terrain acceleration. */
@Mixin(ImprovedNoise.class)
public interface EmberImprovedNoiseAccessor {
    @Accessor("p")
    byte[] forbiddenHex$p();
}
