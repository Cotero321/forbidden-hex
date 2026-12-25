package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.EmberStrataRule;
import com.example.akaishi.forbidden.nether.worldgen.EmberSurfaceBuilder;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberComputeService;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberWorldgenProfiler;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.SurfaceSystem;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Other surface rules, including wrapped Ember rules, retain the vanilla implementation. */
@Mixin(SurfaceSystem.class)
public abstract class EmberSurfaceMixin {
    @Shadow @Final private BlockState defaultBlock;

    @Inject(method = "buildSurface", at = @At("HEAD"), cancellable = true, require = 1)
    private void forbiddenHex$emberSurface(RandomState randomState, BiomeManager biomes,
                                           Registry<Biome> biomeRegistry, boolean legacyBiomeHeight,
                                           WorldGenerationContext context, ChunkAccess chunk,
                                           NoiseChunk noiseChunk, SurfaceRules.RuleSource source,
                                           CallbackInfo ci) {
        if (source instanceof EmberStrataRule rule && chunk.getClass() == ProtoChunk.class) {
            if (EmberComputeService.consumeSurfaceBaked(randomState, chunk)) {
                ci.cancel();
                return;
            }
            long startNs = System.nanoTime();
            if (EmberSurfaceBuilder.build(rule, biomes, legacyBiomeHeight, (ProtoChunk) chunk, defaultBlock)) {
                EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.SURFACE, System.nanoTime() - startNs, false);
                ci.cancel();
            }
        }
    }
}
