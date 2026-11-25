package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.LowerNetherDecoration;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.HugeFungusConfiguration;
import net.minecraft.world.level.levelgen.feature.HugeFungusFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Natural lower fungi also consult generator depth directly, outside PlacementContext. */
@Mixin(HugeFungusFeature.class)
public abstract class LowerNetherFungusMixin {
    @Redirect(method = "place", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/chunk/ChunkGenerator;getGenDepth()I"), require = 1, expect = 1)
    private int forbiddenHex$naturalLowerCeiling(ChunkGenerator generator,
            FeaturePlaceContext<HugeFungusConfiguration> context) {
        return LowerNetherDecoration.enabled(generator) && !context.config().planted
                && context.origin().getY() < 128 ? Math.min(128, generator.getGenDepth()) : generator.getGenDepth();
    }
}
