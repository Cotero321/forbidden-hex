package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.LowerNetherDecoration;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adjusts placement anchor context, never the dimension, noise generator, or upper patch scans. */
@Mixin(WorldGenerationContext.class)
public abstract class LowerNetherPlacementMixin {
    @Unique private byte forbiddenHex$lowerPlacementHeight; // 0 unknown; 1 lower; 2 unchanged

    @Inject(method = "getGenDepth", at = @At("RETURN"), cancellable = true, require = 1, expect = 1)
    private void forbiddenHex$lowerFeatureHeight(CallbackInfoReturnable<Integer> result) {
        if (!((Object) this instanceof PlacementContext context)) return;
        if (forbiddenHex$lowerPlacementHeight == 0) {
            forbiddenHex$lowerPlacementHeight = (byte) (LowerNetherDecoration.usesLowerHeight(
                    context.getLevel(), context.generator(), context.topFeature()) ? 1 : 2);
        }
        if (forbiddenHex$lowerPlacementHeight == 1) result.setReturnValue(Math.min(128, result.getReturnValueI()));
    }
}
