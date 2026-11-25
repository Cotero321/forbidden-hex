package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Only the P0 layered settings retain the original 128-block lower carving context. */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class LayeredNetherCarvingMixin {
    @ModifyArg(method = "applyCarvers", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/carver/CarvingContext;<init>(Lnet/minecraft/world/level/levelgen/NoiseBasedChunkGenerator;Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/SurfaceRules$RuleSource;)V"),
            index = 2, require = 1, expect = 1)
    private LevelHeightAccessor forbiddenHex$lowerCarvingHeight(LevelHeightAccessor original) {
        return NetherWorldgen.lowerCarvingHeight((NoiseBasedChunkGenerator) (Object) this, original);
    }
}
