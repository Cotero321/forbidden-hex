package com.example.akaishi.forbidden.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.example.akaishi.forbidden.nether.worldgen.LowerNetherDecoration;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Adjusts placement anchor context, never the dimension, noise generator, or upper patch scans. */
@Mixin(WorldGenerationContext.class)
public abstract class LowerNetherPlacementMixin {
    @Unique private byte forbiddenHex$lowerPlacementHeight; // 0 unknown; 1 lower; 2 unchanged

    @ModifyReturnValue(method = "getGenDepth", at = @At("RETURN"), require = 1, expect = 1)
    private int forbiddenHex$lowerFeatureHeight(int original) {
        if (!((Object) this instanceof PlacementContext context)) return original;
        if (forbiddenHex$lowerPlacementHeight == 0) {
            forbiddenHex$lowerPlacementHeight = (byte) (LowerNetherDecoration.usesLowerHeight(
                    context.getLevel(), context.generator(), context.topFeature()) ? 1 : 2);
        }
        return forbiddenHex$lowerPlacementHeight == 1 ? Math.min(128, original) : original;
    }
}
