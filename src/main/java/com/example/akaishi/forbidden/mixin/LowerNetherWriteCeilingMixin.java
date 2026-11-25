package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.LowerNetherWriteCeiling;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Opens the lower write-ceiling scope around each placement; nested inline features inherit it. */
@Mixin(PlacedFeature.class)
public abstract class LowerNetherWriteCeilingMixin {
    @Inject(method = "placeWithContext", at = @At("HEAD"), require = 1, expect = 1)
    private void forbiddenHex$enterLowerScope(PlacementContext context, RandomSource random, BlockPos origin,
                                              CallbackInfoReturnable<Boolean> result) {
        LowerNetherWriteCeiling.enter(context);
    }

    @Inject(method = "placeWithContext", at = @At("RETURN"), require = 1, expect = 1)
    private void forbiddenHex$exitLowerScope(PlacementContext context, RandomSource random, BlockPos origin,
                                             CallbackInfoReturnable<Boolean> result) {
        LowerNetherWriteCeiling.exit();
    }
}
