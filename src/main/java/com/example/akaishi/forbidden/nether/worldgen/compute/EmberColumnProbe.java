package com.example.akaishi.forbidden.nether.worldgen.compute;

import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.Arrays;
import java.util.function.Predicate;

/**
 * Zero-allocation lazy single-column probe for {@code getBaseHeight} and {@code getBaseColumn}
 * (heavily invoked during {@code STRUCTURE_STARTS} by {@code IncinerationRuinStructure} and
 * {@code RuinFootprintSurvey}).
 *
 * <p>Jumps directly to the exact active top cell using {@code maxRelief + 7 * cliffMaxAbs}
 * instead of scanning downward from {@code Y = 255} and allocating a full {@code NoiseChunk}.
 */
public final class EmberColumnProbe {
    private static final int MIN_Y = EmberTerrainProfile.MIN_Y;
    private static final int HEIGHT = EmberTerrainProfile.HEIGHT;

    private EmberColumnProbe() {
    }

    public static Integer tryGetBaseHeight(NoiseBasedChunkGenerator generator, int x, int z,
                                           Heightmap.Types type, LevelHeightAccessor heightAccessor,
                                           RandomState randomState) {
        if (!EmberComputeService.isFastPathActive()) {
            return null;
        }
        EmberTerrainProfile profile = EmberNoiseExtractor.getOrExtract(generator, randomState);
        if (!profile.valid || !EmberComputeService.ensureCanaryVerified(profile, randomState)) {
            return null;
        }
        Predicate<BlockState> predicate = type.isOpaque();
        if (predicate.test(Blocks.AIR.defaultBlockState())) {
            return null;
        }

        long startNs = System.nanoTime();
        int height = computeBaseHeight(profile, x, z, predicate, heightAccessor);
        EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.BASE_HEIGHT, System.nanoTime() - startNs, true);
        return height;
    }

    public static NoiseColumn tryGetBaseColumn(NoiseBasedChunkGenerator generator, int x, int z,
                                               LevelHeightAccessor heightAccessor, RandomState randomState) {
        if (!EmberComputeService.isFastPathActive()) {
            return null;
        }
        EmberTerrainProfile profile = EmberNoiseExtractor.getOrExtract(generator, randomState);
        if (!profile.valid || !EmberComputeService.ensureCanaryVerified(profile, randomState)) {
            return null;
        }

        long startNs = System.nanoTime();
        NoiseColumn col = computeBaseColumn(profile, x, z, heightAccessor);
        EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.BASE_COLUMN, System.nanoTime() - startNs, true);
        return col;
    }

    /** Pure computational entry point shared by runtime and standalone self-tests. */
    public static int computeBaseHeight(EmberTerrainProfile profile, int x, int z,
                                        Predicate<BlockState> predicate, LevelHeightAccessor heightAccessor) {
        int minY = Math.max(MIN_Y, heightAccessor.getMinBuildHeight());
        int maxY = Math.min(MIN_Y + HEIGHT, heightAccessor.getMaxBuildHeight());
        int minCellY = Mth.floorDiv(minY, 8);
        int cellCount = Mth.floorDiv(maxY - minY, 8);
        if (cellCount <= 0) {
            return heightAccessor.getMinBuildHeight();
        }

        int cellX = Math.floorDiv(x, 4);
        int cellZ = Math.floorDiv(z, 4);
        double tx = Math.floorMod(x, 4) * 0.25D;
        double tz = Math.floorMod(z, 4) * 0.25D;

        EmberNoiseSnapshots.EmberNoiseBundle noises = profile.noises;
        int x0 = cellX << 2;
        int x1 = (cellX + 1) << 2;
        int z0 = cellZ << 2;
        int z1 = (cellZ + 1) << 2;

        double[] rel = new double[4];
        double[] fold = new double[4];
        double[] fault = new double[4];
        double[] moist = new double[4];
        double[] shaft = new double[4];
        double[] sink = new double[4];
        double[] chan = new double[4];
        int[] xs = {x0, x1, x0, x1};
        int[] zs = {z0, z0, z1, z1};
        double maxRel = Double.NEGATIVE_INFINITY;
        for (int c = 0; c < 4; c++) {
            double r = noises.ridge().eval2D(xs[c], zs[c]);
            double h = noises.habitat().eval2D(xs[c], zs[c]);
            double fo = noises.fold().eval2D(xs[c], zs[c]);
            double fa = noises.fault().eval2D(xs[c], zs[c]);
            double sh = noises.shaft().eval2D(xs[c], zs[c]);
            double ch = Math.abs(noises.chamber().eval2D(xs[c] * 1.65D, zs[c] * 1.65D));
            double rl = EmberCpuFastPath.computeRelief(r, fo, fa);
            rel[c] = rl;
            fold[c] = fo;
            fault[c] = fa;
            moist[c] = h;
            shaft[c] = sh;
            sink[c] = 0.91D + (-1.0D * sh);
            chan[c] = ch;
            if (rl > maxRel) maxRel = rl;
        }

        int maxCellY = minCellY + cellCount - 1;
        int ceilY = Mth.ceil(maxRel + 7.0D * profile.cliffMaxAbs + 1.0D);
        int topActiveCy = Math.min(maxCellY, Math.min(27, Math.max(minCellY, Math.floorDiv(ceilY, 8))));

        BlockState rock = profile.palette[EmberTerrainProfile.PALETTE_DEFAULT_ROCK];
        BlockState air = profile.palette[EmberTerrainProfile.PALETTE_AIR];
        BlockState fluid = profile.palette[EmberTerrainProfile.PALETTE_DEFAULT_FLUID];
        int seaLevel = profile.seaLevel;

        double top00 = EmberCpuFastPath.evaluateDensity(noises, x0, (topActiveCy + 1) << 3, z0,
                rel[0], fold[0], fault[0], moist[0], shaft[0], sink[0], chan[0]);
        double top10 = EmberCpuFastPath.evaluateDensity(noises, x1, (topActiveCy + 1) << 3, z0,
                rel[1], fold[1], fault[1], moist[1], shaft[1], sink[1], chan[1]);
        double top01 = EmberCpuFastPath.evaluateDensity(noises, x0, (topActiveCy + 1) << 3, z1,
                rel[2], fold[2], fault[2], moist[2], shaft[2], sink[2], chan[2]);
        double top11 = EmberCpuFastPath.evaluateDensity(noises, x1, (topActiveCy + 1) << 3, z1,
                rel[3], fold[3], fault[3], moist[3], shaft[3], sink[3], chan[3]);

        for (int cy = topActiveCy; cy >= minCellY; cy--) {
            int cellBaseY = cy << 3;
            double bot00 = EmberCpuFastPath.evaluateDensity(noises, x0, cellBaseY, z0,
                    rel[0], fold[0], fault[0], moist[0], shaft[0], sink[0], chan[0]);
            double bot10 = EmberCpuFastPath.evaluateDensity(noises, x1, cellBaseY, z0,
                    rel[1], fold[1], fault[1], moist[1], shaft[1], sink[1], chan[1]);
            double bot01 = EmberCpuFastPath.evaluateDensity(noises, x0, cellBaseY, z1,
                    rel[2], fold[2], fault[2], moist[2], shaft[2], sink[2], chan[2]);
            double bot11 = EmberCpuFastPath.evaluateDensity(noises, x1, cellBaseY, z1,
                    rel[3], fold[3], fault[3], moist[3], shaft[3], sink[3], chan[3]);

            for (int dy = 7; dy >= 0; dy--) {
                double ty = dy * 0.125D;
                double v00 = Mth.lerp(ty, bot00, top00);
                double v10 = Mth.lerp(ty, bot10, top10);
                double v01 = Mth.lerp(ty, bot01, top01);
                double v11 = Mth.lerp(ty, bot11, top11);
                double vz0 = Mth.lerp(tx, v00, v10);
                double vz1 = Mth.lerp(tx, v01, v11);
                double density = Mth.lerp(tz, vz0, vz1);
                int y = cellBaseY + dy;
                BlockState state = density > 0.0D ? rock : (y >= seaLevel ? air : fluid);
                if (predicate.test(state)) {
                    return y + 1;
                }
            }

            top00 = bot00;
            top10 = bot10;
            top01 = bot01;
            top11 = bot11;
        }
        return heightAccessor.getMinBuildHeight();
    }

    /** Pure column builder matching {@link NoiseBasedChunkGenerator#getBaseColumn}. */
    public static NoiseColumn computeBaseColumn(EmberTerrainProfile profile, int x, int z,
                                                LevelHeightAccessor heightAccessor) {
        int minY = Math.max(MIN_Y, heightAccessor.getMinBuildHeight());
        int maxY = Math.min(MIN_Y + HEIGHT, heightAccessor.getMaxBuildHeight());
        int minCellY = Mth.floorDiv(minY, 8);
        int cellCount = Mth.floorDiv(maxY - minY, 8);
        if (cellCount <= 0) {
            return new NoiseColumn(minY, new BlockState[0]);
        }

        BlockState[] states = new BlockState[cellCount * 8];
        BlockState rock = profile.palette[EmberTerrainProfile.PALETTE_DEFAULT_ROCK];
        BlockState air = profile.palette[EmberTerrainProfile.PALETTE_AIR];
        BlockState fluid = profile.palette[EmberTerrainProfile.PALETTE_DEFAULT_FLUID];
        int seaLevel = profile.seaLevel;

        int cellX = Math.floorDiv(x, 4);
        int cellZ = Math.floorDiv(z, 4);
        double tx = Math.floorMod(x, 4) * 0.25D;
        double tz = Math.floorMod(z, 4) * 0.25D;

        EmberNoiseSnapshots.EmberNoiseBundle noises = profile.noises;
        int x0 = cellX << 2;
        int x1 = (cellX + 1) << 2;
        int z0 = cellZ << 2;
        int z1 = (cellZ + 1) << 2;

        double[] rel = new double[4];
        double[] fold = new double[4];
        double[] fault = new double[4];
        double[] moist = new double[4];
        double[] shaft = new double[4];
        double[] sink = new double[4];
        double[] chan = new double[4];
        int[] xs = {x0, x1, x0, x1};
        int[] zs = {z0, z0, z1, z1};
        double maxRel = Double.NEGATIVE_INFINITY;
        for (int c = 0; c < 4; c++) {
            double r = noises.ridge().eval2D(xs[c], zs[c]);
            double h = noises.habitat().eval2D(xs[c], zs[c]);
            double fo = noises.fold().eval2D(xs[c], zs[c]);
            double fa = noises.fault().eval2D(xs[c], zs[c]);
            double sh = noises.shaft().eval2D(xs[c], zs[c]);
            double ch = Math.abs(noises.chamber().eval2D(xs[c] * 1.65D, zs[c] * 1.65D));
            double rl = EmberCpuFastPath.computeRelief(r, fo, fa);
            rel[c] = rl;
            fold[c] = fo;
            fault[c] = fa;
            moist[c] = h;
            shaft[c] = sh;
            sink[c] = 0.91D + (-1.0D * sh);
            chan[c] = ch;
            if (rl > maxRel) maxRel = rl;
        }

        int maxCellY = minCellY + cellCount - 1;
        int ceilY = Mth.ceil(maxRel + 7.0D * profile.cliffMaxAbs + 1.0D);
        int topActiveCy = Math.min(maxCellY, Math.min(27, Math.max(minCellY, Math.floorDiv(ceilY, 8))));

        int airStartIdx = (topActiveCy + 1 - minCellY) * 8;
        if (airStartIdx < states.length) {
            Arrays.fill(states, Math.max(0, airStartIdx), states.length, air);
        }

        double top00 = EmberCpuFastPath.evaluateDensity(noises, x0, (topActiveCy + 1) << 3, z0,
                rel[0], fold[0], fault[0], moist[0], shaft[0], sink[0], chan[0]);
        double top10 = EmberCpuFastPath.evaluateDensity(noises, x1, (topActiveCy + 1) << 3, z0,
                rel[1], fold[1], fault[1], moist[1], shaft[1], sink[1], chan[1]);
        double top01 = EmberCpuFastPath.evaluateDensity(noises, x0, (topActiveCy + 1) << 3, z1,
                rel[2], fold[2], fault[2], moist[2], shaft[2], sink[2], chan[2]);
        double top11 = EmberCpuFastPath.evaluateDensity(noises, x1, (topActiveCy + 1) << 3, z1,
                rel[3], fold[3], fault[3], moist[3], shaft[3], sink[3], chan[3]);

        for (int cy = topActiveCy; cy >= minCellY; cy--) {
            int cellBaseY = cy << 3;
            double bot00 = EmberCpuFastPath.evaluateDensity(noises, x0, cellBaseY, z0,
                    rel[0], fold[0], fault[0], moist[0], shaft[0], sink[0], chan[0]);
            double bot10 = EmberCpuFastPath.evaluateDensity(noises, x1, cellBaseY, z0,
                    rel[1], fold[1], fault[1], moist[1], shaft[1], sink[1], chan[1]);
            double bot01 = EmberCpuFastPath.evaluateDensity(noises, x0, cellBaseY, z1,
                    rel[2], fold[2], fault[2], moist[2], shaft[2], sink[2], chan[2]);
            double bot11 = EmberCpuFastPath.evaluateDensity(noises, x1, cellBaseY, z1,
                    rel[3], fold[3], fault[3], moist[3], shaft[3], sink[3], chan[3]);

            int baseIdx = (cy - minCellY) << 3;
            for (int dy = 7; dy >= 0; dy--) {
                double ty = dy * 0.125D;
                double v00 = Mth.lerp(ty, bot00, top00);
                double v10 = Mth.lerp(ty, bot10, top10);
                double v01 = Mth.lerp(ty, bot01, top01);
                double v11 = Mth.lerp(ty, bot11, top11);
                double vz0 = Mth.lerp(tx, v00, v10);
                double vz1 = Mth.lerp(tx, v01, v11);
                double density = Mth.lerp(tz, vz0, vz1);
                int y = cellBaseY + dy;
                states[baseIdx + dy] = density > 0.0D ? rock : (y >= seaLevel ? air : fluid);
            }

            top00 = bot00;
            top10 = bot10;
            top01 = bot01;
            top11 = bot11;
        }
        return new NoiseColumn(minY, states);
    }
}
