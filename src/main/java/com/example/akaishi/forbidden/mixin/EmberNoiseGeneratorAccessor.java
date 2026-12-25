package com.example.akaishi.forbidden.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.Supplier;

/** Zero-reflection access to NoiseBasedChunkGenerator settings and fluid picker. */
@Mixin(NoiseBasedChunkGenerator.class)
public interface EmberNoiseGeneratorAccessor {
    @Accessor("settings")
    Holder<NoiseGeneratorSettings> forbiddenHex$settings();

    @Accessor("globalFluidPicker")
    Supplier<Aquifer.FluidPicker> forbiddenHex$globalFluidPicker();
}
