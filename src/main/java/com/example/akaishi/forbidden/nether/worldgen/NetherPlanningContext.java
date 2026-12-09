package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** World-scoped binding, with no static seed, world or planner cache. G06 terrain remains frozen. */
public final class NetherPlanningContext {
    public static final ResourceKey<NormalNoise.NoiseParameters> PALACE_X = key("palace_x");
    public static final ResourceKey<NormalNoise.NoiseParameters> PALACE_Z = key("palace_z");
    public static final ResourceKey<NormalNoise.NoiseParameters> PALACE_ROTATION = key("palace_rotation");
    public static final ResourceKey<NormalNoise.NoiseParameters> PASSAGE_LAYOUT = key("passage_layout");

    private NetherPlanningContext() { }

    /** Caller supplies the RandomState paired with this generator; no world seed is recreated here. */
    public static NetherLandmarkPlanner forG06(NoiseBasedChunkGenerator generator, RandomState state) {
        if (!generator.stable(NetherWorldgen.G06_SETTINGS)
                || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof EcologicalNetherBiomeSource)) {
            throw new IllegalArgumentException("G07 raw-terrain binding requires the frozen G06 source/settings pair");
        }
        return bind(state);
    }

    public static NetherLandmarkPlanner forG08(NoiseBasedChunkGenerator generator, RandomState state) {
        if (!generator.stable(NetherWorldgen.G08_SETTINGS)
                || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource)) {
            throw new IllegalArgumentException("G08 planning requires its own source/settings pair");
        }
        // G08 keeps router.depth as frozen raw H, not the basin output, preventing a planning cycle.
        return bind(state);
    }

    public static NetherLandmarkPlanner forG09(NoiseBasedChunkGenerator generator, RandomState state) {
        if (!generator.stable(NetherWorldgen.G09_SETTINGS) || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource))
            throw new IllegalArgumentException("G09 planning requires the G09 settings/planned source pair");
        return bind(state);
    }

    static NetherLandmarkPlanner forPlacement(RandomState state) { return bind(state); }

    public static NetherLandmarkPlanner forG10(NoiseBasedChunkGenerator generator, RandomState state) {
        if (!generator.stable(NetherWorldgen.G10_SETTINGS) || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource))
            throw new IllegalArgumentException("G10 planning requires its own settings/planned source pair");
        return bind(state);
    }

    public static NetherLandmarkPlanner forG11(NoiseBasedChunkGenerator generator, RandomState state) {
        if (!LayeredNetherPatchFeature.supports(generator))
            throw new IllegalArgumentException("G11 planning requires its own settings/planned source pair");
        return bind(state);
    }

    private static NetherLandmarkPlanner bind(RandomState state) {
        var x = state.getOrCreateNoise(PALACE_X);
        var z = state.getOrCreateNoise(PALACE_Z);
        var rotation = state.getOrCreateNoise(PALACE_ROTATION);
        var passage = state.getOrCreateNoise(PASSAGE_LAYOUT);
        return new NetherLandmarkPlanner((bx, bz) -> x.getValue(bx, 0, bz),
                (bx, bz) -> z.getValue(bx, 0, bz), (bx, bz) -> rotation.getValue(bx, 0, bz),
                (bx, bz) -> passage.getValue(bx, 0, bz),
                (bx, bz) -> state.router().depth().compute(new DensityFunction.SinglePointContext(bx, 160, bz)));
    }

    private static ResourceKey<NormalNoise.NoiseParameters> key(String name) {
        return ResourceKey.create(Registries.NOISE, new ResourceLocation("forbidden_hex", "nether/g07_v1/" + name));
    }
}
