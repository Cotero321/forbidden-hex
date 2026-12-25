package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.EmberStrataRule;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberColumnProbe;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberComputeService;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Priority-900 Ember terrain acceleration hooks on {@link NoiseBasedChunkGenerator}.
 *
 * <p>Only activates when {@code settings.value().surfaceRule() instanceof EmberStrataRule};
 * all other dimensions pass straight through to vanilla / C2ME with zero overhead.
 */
@Mixin(value = NoiseBasedChunkGenerator.class, priority = 900)
public abstract class EmberChunkGenMixin {
    @Shadow @Final private Holder<NoiseGeneratorSettings> settings;

    @Inject(method = "createBiomes", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$emberCreateBiomes(Executor executor, RandomState randomState, Blender blender,
                                                StructureManager structureManager, ChunkAccess chunk,
                                                CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        if (!(settings.value().surfaceRule() instanceof EmberStrataRule)) {
            return;
        }
        CompletableFuture<ChunkAccess> fast = EmberComputeService.tryCreateBiomes(
                (NoiseBasedChunkGenerator) (Object) this, executor, randomState, blender, structureManager, chunk);
        if (fast != null) {
            cir.setReturnValue(fast);
        }
    }

    @Inject(method = "fillFromNoise", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$emberFillFromNoise(Executor executor, Blender blender, RandomState randomState,
                                                 StructureManager structureManager, ChunkAccess chunk,
                                                 CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        if (!(settings.value().surfaceRule() instanceof EmberStrataRule)) {
            return;
        }
        CompletableFuture<ChunkAccess> fast = EmberComputeService.tryFillFromNoise(
                (NoiseBasedChunkGenerator) (Object) this, executor, blender, randomState, structureManager, chunk);
        if (fast != null) {
            cir.setReturnValue(fast);
        }
    }

    @Inject(method = "getBaseHeight", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$emberGetBaseHeight(int x, int z, Heightmap.Types type,
                                                 LevelHeightAccessor heightAccessor, RandomState randomState,
                                                 CallbackInfoReturnable<Integer> cir) {
        if (!(settings.value().surfaceRule() instanceof EmberStrataRule)) {
            return;
        }
        Integer fast = EmberColumnProbe.tryGetBaseHeight(
                (NoiseBasedChunkGenerator) (Object) this, x, z, type, heightAccessor, randomState);
        if (fast != null) {
            cir.setReturnValue(fast);
        }
    }

    @Inject(method = "getBaseColumn", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$emberGetBaseColumn(int x, int z, LevelHeightAccessor heightAccessor,
                                                 RandomState randomState,
                                                 CallbackInfoReturnable<NoiseColumn> cir) {
        if (!(settings.value().surfaceRule() instanceof EmberStrataRule)) {
            return;
        }
        NoiseColumn fast = EmberColumnProbe.tryGetBaseColumn(
                (NoiseBasedChunkGenerator) (Object) this, x, z, heightAccessor, randomState);
        if (fast != null) {
            cir.setReturnValue(fast);
        }
    }
}
