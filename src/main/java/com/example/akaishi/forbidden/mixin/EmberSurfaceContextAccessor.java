package com.example.akaishi.forbidden.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.Supplier;

@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$Context")
public interface EmberSurfaceContextAccessor {
    @Accessor("stoneDepthAbove")
    int forbiddenHex$stoneDepthAbove();

    @Accessor("biome")
    Supplier<Holder<Biome>> forbiddenHex$biome();
}
