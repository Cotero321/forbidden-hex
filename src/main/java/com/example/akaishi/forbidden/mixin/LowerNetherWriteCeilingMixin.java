package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.LowerNetherWriteCeiling;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Mixin;

/** Opens the lower write-ceiling scope around each placement; nested inline features inherit it. */
@Mixin(PlacedFeature.class)
public abstract class LowerNetherWriteCeilingMixin {
    @WrapMethod(method = "placeWithContext")
    private boolean forbiddenHex$scopeLowerCeiling(PlacementContext context, RandomSource random,
                                                    BlockPos origin, Operation<Boolean> original) {
        LowerNetherWriteCeiling.enter(context);
        try {
            return original.call(context, random, origin);
        } finally {
            LowerNetherWriteCeiling.exit();
        }
    }
}
