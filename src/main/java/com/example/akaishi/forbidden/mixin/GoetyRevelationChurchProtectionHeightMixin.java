package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Let the original predictor inspect upper pieces; its generated/saved boxes remain authoritative. */
@Pseudo
@Mixin(targets = "com.mega.revelationfix.common.structures.church.ChurchStructureProtection", remap = false)
abstract class GoetyRevelationChurchProtectionHeightMixin {
    @ModifyConstant(method = "boxesNear", constant = @Constant(intValue = 201), require = 1, expect = 1)
    private static int forbiddenHex$predictionCeiling(int original, @Local(argsOnly = true) ChunkGenerator generator) {
        return generator instanceof NoiseBasedChunkGenerator noise && NetherWorldgen.isLayered(noise) ? 256 : original;
    }
}
