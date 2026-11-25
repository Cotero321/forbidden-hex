package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.LowerNetherWriteCeiling;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** setBlock and OreFeature's bulk section writes both consult ensureCanWrite first. */
@Mixin(WorldGenRegion.class)
public abstract class LowerNetherWriteRegionMixin {
    @Inject(method = "ensureCanWrite", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
    private void forbiddenHex$lowerWriteCeiling(BlockPos pos, CallbackInfoReturnable<Boolean> result) {
        if (LowerNetherWriteCeiling.blocks(pos)) result.setReturnValue(false);
    }
}
