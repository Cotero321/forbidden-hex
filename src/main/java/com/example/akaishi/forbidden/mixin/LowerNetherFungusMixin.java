package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.LowerNetherDecoration;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.HugeFungusConfiguration;
import net.minecraft.world.level.levelgen.feature.HugeFungusFeature;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Natural lower fungi also consult generator depth directly, outside PlacementContext. */
@Mixin(HugeFungusFeature.class)
public abstract class LowerNetherFungusMixin {
    @WrapOperation(method = "place", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/chunk/ChunkGenerator;getGenDepth()I"), require = 1, expect = 1)
    private int forbiddenHex$naturalLowerCeiling(ChunkGenerator generator, Operation<Integer> genDepth,
            @Local(argsOnly = true) FeaturePlaceContext<HugeFungusConfiguration> context) {
        int depth = genDepth.call(generator);
        return LowerNetherDecoration.enabled(generator) && !context.config().planted
                && context.origin().getY() < 128 ? Math.min(128, depth) : depth;
    }
}
