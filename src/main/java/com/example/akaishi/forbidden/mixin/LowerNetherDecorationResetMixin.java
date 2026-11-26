package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.FossilCinderstoneDecoration;
import com.example.akaishi.forbidden.nether.worldgen.LowerNetherWriteCeiling;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A placement that threw before RETURN must not leave the write ceiling open for the next chunk. */
@Mixin(ChunkGenerator.class)
public abstract class LowerNetherDecorationResetMixin {
    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"), require = 1, expect = 1)
    private void forbiddenHex$resetLowerScope(WorldGenLevel level, ChunkAccess chunk, StructureManager structures,
                                              CallbackInfo info) {
        LowerNetherWriteCeiling.reset();
    }

    /** Batch 2b: after every step (incl. vanilla nether_fossil) decorated this chunk; no biome/feature registry change. */
    @Inject(method = "applyBiomeDecoration", at = @At("TAIL"), require = 1)
    private void forbiddenHex$fossilCinderstone(WorldGenLevel level, ChunkAccess chunk, StructureManager structures,
                                                CallbackInfo info) {
        FossilCinderstoneDecoration.afterDecoration(level, chunk, (ChunkGenerator) (Object) this);
    }
}
