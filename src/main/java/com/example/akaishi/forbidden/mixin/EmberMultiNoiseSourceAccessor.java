package com.example.akaishi.forbidden.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Zero-reflection access to MultiNoiseBiomeSource parameter list for Ember 21-box biome extraction. */
@Mixin(MultiNoiseBiomeSource.class)
public interface EmberMultiNoiseSourceAccessor {
    @Invoker("parameters")
    Climate.ParameterList<Holder<Biome>> forbiddenHex$parameters();
}
