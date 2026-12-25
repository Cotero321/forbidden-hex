package com.example.akaishi.forbidden.nether.worldgen.compute;

import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Climate;

import java.util.Arrays;

/**
 * Pure-Java fused single-pass terrain, surface, heightmap, and biome engine for the Ember dimension.
 *
 * <p>Implements:
 * <ol>
 *   <li>Exact 5x5 2D horizontal fields + 6x6 quart halo (reusing all 25 overlapping corners);</li>
 *   <li>Dynamic per-cell ceiling pruning using {@code maxRelief + 7 * cliffMaxAbs};</li>
 *   <li>Exact {@code EmberTerrainDensity} equations with {@code rock <= roof} cavity short-circuit;</li>
 *   <li>Exact {@code NoiseInterpolator} ({@code Y -> X -> Z}) trilinear interpolation order;</li>
 *   <li>Top-down fused surface painting with exact {@code BiomeManager} 3D Voronoi zoom (zero seam error);</li>
 *   <li>Per-section homogeneity detection + {@code nonEmpty / tickingBlock / tickingFluid} counting;</li>
 *   <li>Exact 16x16 column climate extraction for {@code EmberBasins} fast dry-chunk skipping.</li>
 * </ol>
 */
public final class EmberCpuFastPath {
    private static final int MIN_Y = EmberTerrainProfile.MIN_Y;
    private static final int SECTION_COUNT = EmberTerrainProfile.SECTION_COUNT;
    private static final int QUART_MIN_Y = EmberTerrainProfile.QUART_MIN_Y;
    private static final int QUART_COUNT_Y = EmberTerrainProfile.QUART_COUNT_Y;

    private EmberCpuFastPath() {
    }

    /** Computes the exact Ember relief height at horizontal block coordinates. */
    public static double computeRelief(double ridge, double fold, double fault) {
        double base = 69.0D + (42.0D * ridge
                + (121.0D * Math.max(0.0D, -0.12D + ridge)
                + 59.0D * Math.min(0.0D, 0.22D + ridge)));
        double term1 = Mth.clamp(-0.25D + 2.8D * ridge, 0.0D, 1.0D)
                * (7.0D + Mth.clamp(41.0D + (-94.0D * Math.abs(fold)), 0.0D, 41.0D));
        double term2 = Mth.clamp(-0.63D + (-4.0D * ridge), 0.0D, 1.0D)
                * Mth.clamp(-29.0D + 155.0D * Math.abs(fault), -29.0D, 0.0D);
        return Mth.clamp(base + (term1 + term2), 27.0D, 209.0D);
    }

    /** Evaluates the exact Ember signed terrain density at a lattice point (wx, y, wz). */
    public static double evaluateDensity(EmberNoiseSnapshots.EmberNoiseBundle noises,
                                         int wx, int y, int wz,
                                         double relief, double fold, double fault,
                                         double moisture, double shaft, double sinkhole, double channel) {
        if (y <= -248) return 1.0D;
        if (y >= 222) return -1.0D;
        double yGrad = Mth.clampedMap(y, -256.0D, 256.0D, 256.0D, -256.0D);
        double cliff = noises.cliff().eval(wx, y * 0.6D, wz);
        double cover = relief + (7.0D * cliff + yGrad);
        double rock = Math.min(0.04D * cover, Mth.clampedMap(y, 214.0D, 222.0D, 1.0D, -1.0D));
        double floor = Mth.clampedMap(y, -248.0D, -224.0D, 1.0D, -1.0D);
        rock = Math.min(rock, Math.max(sinkhole, Mth.clampedMap(y, -144.0D, -80.0D, 1.0D, -1.0D)));
        double roof = 0.36D - 0.025D * cover;
        if (rock > roof) {
            double chamber = noises.chamber().eval(wx, y * 1.35D, wz);
            double upper = Math.abs(Mth.clamp((y + 2) / 128.0D, -1.0D, 1.0D) + 0.72D * fold);
            double lower = Math.abs(Mth.clamp((y + 132) / 124.0D, -1.0D, 1.0D) + 0.68D * shaft);
            double deep = 0.10D + Math.abs(Mth.clamp((y + 205) / 56.0D, -1.0D, 1.0D) + 0.70D * fold - 0.35D * fault);
            double strata = Mth.clamp(-0.095D + 0.42D * Math.min(upper, Math.min(lower, deep)), -0.052D, 0.25D);
            double vault = Math.abs(chamber) - 0.214D + 0.18D * cliff + strata
                    + Mth.clampedMap(y, -240.0D, -195.0D, 0.235D, 0.0D);

            double wall = fault + 0.21D * cliff + Mth.clampedMap(y, -184.0D, 26.0D, -0.086D, 0.086D);
            double bottom = Mth.clampedMap(y, -218.0D, -116.0D, 0.4D, -0.4D) + 0.27D * fold;
            double top = Mth.clampedMap(y, -82.0D, 50.0D, -0.4D, 0.4D) + 0.36D * shaft;
            double ravine = Math.max(Math.max(bottom, top), Math.abs(wall) - 0.044D + 0.065D * moisture);
            double tube = Mth.clamp((y + 90) / 64.0D, -1.0D, 1.0D) + Mth.clamp(0.8D * shaft, -0.5D, 0.5D);
            double throat = Math.max(channel, Math.abs(tube)) - 0.085D;
            double cav = Math.min(vault, Math.min(ravine, throat));
            rock = Math.min(rock, Math.max(roof, cav));
        }
        return Math.max(floor, rock);
    }

    /**
     * Phase 2 split Stage A (CPU reference): computes the full 25x65 density lattice, 5x5 relief,
     * 6x6 quart halo climate, and 16x16 per-block basin climate without assembly.
     */
    public static EmberLatticePayload computeLatticeCpu(EmberTerrainProfile profile, int chunkX, int chunkZ) {
        EmberNoiseSnapshots.EmberNoiseBundle noises = profile.noises;
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        int chunkQuartX = chunkX << 2;
        int chunkQuartZ = chunkZ << 2;

        double[] latRidge = new double[25];
        double[] latHabitat = new double[25];
        double[] latFold = new double[25];
        double[] latFault = new double[25];
        double[] latShaft = new double[25];
        double[] latThroat = new double[25];
        double[] latSinkhole = new double[25];
        double[] latRelief = new double[25];

        for (int lz = 0; lz < 5; lz++) {
            int wz = startZ + (lz << 2);
            for (int lx = 0; lx < 5; lx++) {
                int wx = startX + (lx << 2);
                int idx = lz * 5 + lx;
                double ridge = noises.ridge().eval2D(wx, wz);
                double habitat = noises.habitat().eval2D(wx, wz);
                double fold = noises.fold().eval2D(wx, wz);
                double fault = noises.fault().eval2D(wx, wz);
                double shaft = noises.shaft().eval2D(wx, wz);
                double throat = Math.abs(noises.chamber().eval2D(wx * 1.65D, wz * 1.65D));
                double sinkhole = 0.91D + (-1.0D * shaft);
                latRidge[idx] = ridge;
                latHabitat[idx] = habitat;
                latFold[idx] = fold;
                latFault[idx] = fault;
                latShaft[idx] = shaft;
                latThroat[idx] = throat;
                latSinkhole[idx] = sinkhole;
                latRelief[idx] = computeRelief(ridge, fold, fault);
            }
        }

        double[] haloRidge = new double[36];
        double[] haloHabitat = new double[36];
        for (int hz = 0; hz < 6; hz++) {
            int wz = (chunkQuartZ - 1 + hz) << 2;
            for (int hx = 0; hx < 6; hx++) {
                int wx = (chunkQuartX - 1 + hx) << 2;
                int hIdx = hz * 6 + hx;
                if (hx >= 1 && hz >= 1) {
                    int latIdx = (hz - 1) * 5 + (hx - 1);
                    haloRidge[hIdx] = latRidge[latIdx];
                    haloHabitat[hIdx] = latHabitat[latIdx];
                } else {
                    haloRidge[hIdx] = noises.ridge().eval2D(wx, wz);
                    haloHabitat[hIdx] = noises.habitat().eval2D(wx, wz);
                }
            }
        }

        double[] latDensity = new double[EmberLatticePayload.LATTICE_TOTAL];
        for (int lz = 0; lz < 5; lz++) {
            int wz = startZ + (lz << 2);
            for (int lx = 0; lx < 5; lx++) {
                int wx = startX + (lx << 2);
                int idx = lz * 5 + lx;
                int base = idx * 65;
                double rel = latRelief[idx];
                double fold = latFold[idx];
                double fault = latFault[idx];
                double moist = latHabitat[idx];
                double shaft = latShaft[idx];
                double sink = latSinkhole[idx];
                double chan = latThroat[idx];
                for (int cy = 0; cy < 65; cy++) {
                    int y = MIN_Y + (cy << 3);
                    latDensity[base + cy] = evaluateDensity(noises, wx, y, wz, rel, fold, fault, moist, shaft, sink, chan);
                }
            }
        }

        double[] colMoisture = new double[256];
        double[] colRidge = new double[256];
        for (int lx = 0; lx < 16; lx++) {
            int wx = startX + lx;
            int colBase = lx << 4;
            for (int lz = 0; lz < 16; lz++) {
                int wz = startZ + lz;
                int col = colBase | lz;
                colMoisture[col] = noises.habitat().eval2D(wx, wz);
                colRidge[col] = noises.ridge().eval2D(wx, wz);
            }
        }
        return new EmberLatticePayload(latDensity, latRelief, haloRidge, haloHabitat, colMoisture, colRidge);
    }

    /**
     * Phase 2 split Stage B: assembles a complete {@link EmberChunkData} (quart biome halo,
     * trilinear interpolation, 3D Voronoi surface baking, section homogeneity/counts, heightmaps,
     * and basin activity mask) from a precomputed {@link EmberLatticePayload} (CPU or GPU).
     */
    public static EmberChunkData assembleChunkFromLattice(EmberTerrainProfile profile,
                                                          int chunkX, int chunkZ,
                                                          long biomeZoomSeed,
                                                          EmberLatticePayload payload) {
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        int chunkQuartX = chunkX << 2;
        int chunkQuartZ = chunkZ << 2;

        byte[] quartBiomesHalo = new byte[6 * 6 * QUART_COUNT_Y];
        long[] depthQ = profile.depthQuantizedByQy;
        for (int hz = 0; hz < 6; hz++) {
            for (int hx = 0; hx < 6; hx++) {
                int colOffset = hz * 6 + hx;
                float rawT = (float) payload.haloRidge[colOffset];
                float rawH = (float) payload.haloHabitat[colOffset];
                long tempQ = Climate.quantizeCoord(rawT);
                long humidQ = Climate.quantizeCoord(rawH);
                for (int qyIdx = 0; qyIdx < QUART_COUNT_Y; qyIdx++) {
                    float rawD = (float) Mth.clampedMap((QUART_MIN_Y + qyIdx) << 2, -256.0D, 256.0D, -2.0D, 2.0D);
                    int biomeIdx = profile.matchBiomeIndex(tempQ, humidQ, depthQ[qyIdx], rawT, rawH, rawD);
                    quartBiomesHalo[qyIdx * 36 + colOffset] = (byte) biomeIdx;
                }
            }
        }

        double[] latRelief = payload.latRelief;
        double cliffMargin = 7.0D * profile.cliffMaxAbs + 1.0D;
        int[] cellMaxCy = new int[16];
        int chunkMaxCy = 1;
        for (int cz = 0; cz < 4; cz++) {
            for (int cx = 0; cx < 4; cx++) {
                double maxRel = Math.max(
                        Math.max(latRelief[cz * 5 + cx], latRelief[cz * 5 + cx + 1]),
                        Math.max(latRelief[(cz + 1) * 5 + cx], latRelief[(cz + 1) * 5 + cx + 1]));
                int ceilBlockY = Mth.ceil(maxRel + cliffMargin);
                int maxCy = Mth.clamp((ceilBlockY - MIN_Y) >> 3, 1, 59);
                cellMaxCy[cz * 4 + cx] = maxCy;
                if (maxCy > chunkMaxCy) chunkMaxCy = maxCy;
            }
        }

        int basinMask = computeBasinMask(payload.colMoisture, payload.colRidge);
        return assembleSectionsAndHeightmaps(
                profile, chunkX, chunkZ, biomeZoomSeed,
                startX, startZ, chunkQuartX, chunkQuartZ,
                quartBiomesHalo, payload.latDensity, cellMaxCy, chunkMaxCy,
                payload.colMoisture, payload.colRidge, basinMask);
    }

    private static int computeBasinMask(double[] colMoisture, double[] colRidge) {
        int basinMask = 0;
        for (int col = 0; col < 256; col++) {
            double m = colMoisture[col];
            double r = colRidge[col];
            if (m > 0.46D) basinMask |= EmberChunkData.MASK_WATER_BASIN;
            if (m < -0.19D) basinMask |= EmberChunkData.MASK_LAVA_BASIN;
            if (m > 0.51D && r > -0.32D && r < 0.21D) basinMask |= EmberChunkData.MASK_HIGH_WATER;
            if (m < 0.59D) basinMask |= EmberChunkData.MASK_RIVER_WET;
        }
        return basinMask;
    }

    private static EmberChunkData assembleSectionsAndHeightmaps(
            EmberTerrainProfile profile, int chunkX, int chunkZ, long biomeZoomSeed,
            int startX, int startZ, int chunkQuartX, int chunkQuartZ,
            byte[] quartBiomesHalo, double[] lattice, int[] cellMaxCy, int chunkMaxCy,
            double[] colMoisture, double[] colRidge, int basinMask) {
        byte[] sectionUniform = new byte[SECTION_COUNT];
        byte[][] sectionBlocks = new byte[SECTION_COUNT][];
        short[] sectionNonEmpty = new short[SECTION_COUNT];
        short[] sectionTickingBlock = new short[SECTION_COUNT];
        short[] sectionTickingFluid = new short[SECTION_COUNT];
        int[] worldSurfaceY = new int[256];
        byte[] worldSurfacePal = new byte[256];
        int[] oceanFloorY = new int[256];
        byte[] oceanFloorPal = new byte[256];
        Arrays.fill(worldSurfaceY, Integer.MIN_VALUE);
        Arrays.fill(oceanFloorY, Integer.MIN_VALUE);

        int[] stoneDepthAbove = new int[256];
        byte[] scratch = new byte[4096];
        boolean[] palNonEmpty = profile.paletteNonEmpty;
        boolean[] palTickBlock = profile.paletteTickingBlock;
        boolean[] palTickFluid = profile.paletteTickingFluid;
        boolean[] palWsOpaque = profile.paletteWorldSurfaceOpaque;
        boolean[] palOfOpaque = profile.paletteOceanFloorOpaque;
        int seaLevel = profile.seaLevel;
        int bottomY = profile.bottomY;
        int deepY = profile.deepY;

        int maxActiveSection = chunkMaxCy >> 1;
        for (int sec = maxActiveSection; sec >= 0; sec--) {
            int nonEmpty = 0;
            int tickBlock = 0;
            int tickFluid = 0;
            int firstPal = -1;
            boolean allSame = true;

            int secBaseY = MIN_Y + (sec << 4);
            for (int subCell = 1; subCell >= 0; subCell--) {
                int cy = (sec << 1) + subCell;
                int cellBaseY = secBaseY + (subCell << 3);

                for (int cz = 0; cz < 4; cz++) {
                    for (int cx = 0; cx < 4; cx++) {
                        int cellIdx = cz * 4 + cx;
                        if (cy > cellMaxCy[cellIdx]) {
                            for (int dy = 7; dy >= 0; dy--) {
                                int localY = (subCell << 3) + dy;
                                int yRow = localY << 8;
                                for (int dz = 0; dz < 4; dz++) {
                                    int lz = (cz << 2) + dz;
                                    int row = yRow | (lz << 4) | (cx << 2);
                                    scratch[row] = 0;
                                    scratch[row + 1] = 0;
                                    scratch[row + 2] = 0;
                                    scratch[row + 3] = 0;
                                }
                            }
                            for (int dz = 0; dz < 4; dz++) {
                                int lz = (cz << 2) + dz;
                                for (int dx = 0; dx < 4; dx++) {
                                    stoneDepthAbove[((cx << 2) + dx) << 4 | lz] = 0;
                                }
                            }
                            if (firstPal == -1) {
                                firstPal = 0;
                            } else if (firstPal != 0) {
                                allSame = false;
                            }
                            continue;
                        }

                        int b00 = (cz * 5 + cx) * 65 + cy;
                        int b10 = (cz * 5 + cx + 1) * 65 + cy;
                        int b01 = ((cz + 1) * 5 + cx) * 65 + cy;
                        int b11 = ((cz + 1) * 5 + cx + 1) * 65 + cy;

                        double n000 = lattice[b00];
                        double n100 = lattice[b10];
                        double n001 = lattice[b01];
                        double n101 = lattice[b11];
                        double n010 = lattice[b00 + 1];
                        double n110 = lattice[b10 + 1];
                        double n011 = lattice[b01 + 1];
                        double n111 = lattice[b11 + 1];

                        for (int dy = 7; dy >= 0; dy--) {
                            double ty = dy * 0.125D;
                            double v00 = Mth.lerp(ty, n000, n010);
                            double v10 = Mth.lerp(ty, n100, n110);
                            double v01 = Mth.lerp(ty, n001, n011);
                            double v11 = Mth.lerp(ty, n101, n111);

                            int y = cellBaseY + dy;
                            int localY = (subCell << 3) + dy;
                            int yRow = localY << 8;

                            for (int dx = 0; dx < 4; dx++) {
                                double tx = dx * 0.25D;
                                double vz0 = Mth.lerp(tx, v00, v10);
                                double vz1 = Mth.lerp(tx, v01, v11);
                                int lx = (cx << 2) + dx;
                                int wx = startX + lx;
                                int colBase = lx << 4;

                                for (int dz = 0; dz < 4; dz++) {
                                    double density = Mth.lerp(dz * 0.25D, vz0, vz1);
                                    int lz = (cz << 2) + dz;
                                    int col = colBase | lz;
                                    int pal;
                                    if (density > 0.0D) {
                                        int above = ++stoneDepthAbove[col];
                                        if (y < bottomY) {
                                            pal = EmberTerrainProfile.PALETTE_BOTTOM;
                                        } else if (above <= 2) {
                                            int biomeIdx = sampleZoomedBiome(
                                                    quartBiomesHalo, biomeZoomSeed, chunkQuartX, chunkQuartZ,
                                                    wx, y, startZ + lz);
                                            pal = profile.strataPaletteIndex(y, above, biomeIdx);
                                        } else {
                                            pal = y < deepY
                                                    ? EmberTerrainProfile.PALETTE_DEEP
                                                    : EmberTerrainProfile.PALETTE_DEFAULT_ROCK;
                                        }
                                    } else if (y >= seaLevel) {
                                        pal = EmberTerrainProfile.PALETTE_AIR;
                                        stoneDepthAbove[col] = 0;
                                    } else {
                                        pal = EmberTerrainProfile.PALETTE_DEFAULT_FLUID;
                                    }

                                    scratch[yRow | (lz << 4) | lx] = (byte) pal;
                                    if (firstPal == -1) {
                                        firstPal = pal;
                                    } else if (pal != firstPal) {
                                        allSame = false;
                                    }
                                    if (pal != 0) {
                                        if (palNonEmpty[pal]) nonEmpty++;
                                        if (palTickBlock[pal]) tickBlock++;
                                        if (palTickFluid[pal]) tickFluid++;
                                        if (worldSurfaceY[col] == Integer.MIN_VALUE && palWsOpaque[pal]) {
                                            worldSurfaceY[col] = y;
                                            worldSurfacePal[col] = (byte) pal;
                                        }
                                        if (oceanFloorY[col] == Integer.MIN_VALUE && palOfOpaque[pal]) {
                                            oceanFloorY[col] = y;
                                            oceanFloorPal[col] = (byte) pal;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            sectionNonEmpty[sec] = (short) nonEmpty;
            sectionTickingBlock[sec] = (short) tickBlock;
            sectionTickingFluid[sec] = (short) tickFluid;
            if (nonEmpty == 0) {
                sectionUniform[sec] = 0;
            } else if (allSame) {
                sectionUniform[sec] = (byte) firstPal;
            } else {
                sectionUniform[sec] = -1;
                sectionBlocks[sec] = Arrays.copyOf(scratch, 4096);
            }
        }

        return new EmberChunkData(
                chunkX, chunkZ, biomeZoomSeed,
                quartBiomesHalo, sectionUniform, sectionBlocks,
                sectionNonEmpty, sectionTickingBlock, sectionTickingFluid,
                worldSurfaceY, worldSurfacePal, oceanFloorY, oceanFloorPal,
                colMoisture, colRidge, basinMask, true
        );
    }

    /** Executes the full fused terrain + surface + biome + heightmap + climate computation for one chunk. */
    public static EmberChunkData computeChunk(EmberTerrainProfile profile, int chunkX, int chunkZ, long biomeZoomSeed) {
        EmberNoiseSnapshots.EmberNoiseBundle noises = profile.noises;
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        int chunkQuartX = chunkX << 2;
        int chunkQuartZ = chunkZ << 2;

        // 1. Evaluate 5x5 horizontal lattice fields (reused for both density and inner 5x5 of 6x6 biome halo).
        double[] latRidge = new double[25];
        double[] latHabitat = new double[25];
        double[] latFold = new double[25];
        double[] latFault = new double[25];
        double[] latShaft = new double[25];
        double[] latThroat = new double[25];
        double[] latSinkhole = new double[25];
        double[] latRelief = new double[25];

        for (int lz = 0; lz < 5; lz++) {
            int wz = startZ + (lz << 2);
            for (int lx = 0; lx < 5; lx++) {
                int wx = startX + (lx << 2);
                int idx = lz * 5 + lx;
                double ridge = noises.ridge().eval2D(wx, wz);
                double habitat = noises.habitat().eval2D(wx, wz);
                double fold = noises.fold().eval2D(wx, wz);
                double fault = noises.fault().eval2D(wx, wz);
                double shaft = noises.shaft().eval2D(wx, wz);
                double throat = Math.abs(noises.chamber().eval2D(wx * 1.65D, wz * 1.65D));
                double sinkhole = 0.91D + (-1.0D * shaft);
                latRidge[idx] = ridge;
                latHabitat[idx] = habitat;
                latFold[idx] = fold;
                latFault[idx] = fault;
                latShaft[idx] = shaft;
                latThroat[idx] = throat;
                latSinkhole[idx] = sinkhole;
                latRelief[idx] = computeRelief(ridge, fold, fault);
            }
        }

        // 2. Build 6x6x128 quart biome halo (qx in [chunkQuartX-1 .. chunkQuartX+4], same for qz).
        byte[] quartBiomesHalo = new byte[6 * 6 * QUART_COUNT_Y];
        long[] depthQ = profile.depthQuantizedByQy;
        for (int hz = 0; hz < 6; hz++) {
            int qz = chunkQuartZ - 1 + hz;
            int wz = qz << 2;
            for (int hx = 0; hx < 6; hx++) {
                int qx = chunkQuartX - 1 + hx;
                int wx = qx << 2;
                double ridge;
                double habitat;
                if (hx >= 1 && hz >= 1) {
                    int latIdx = (hz - 1) * 5 + (hx - 1);
                    ridge = latRidge[latIdx];
                    habitat = latHabitat[latIdx];
                } else {
                    ridge = noises.ridge().eval2D(wx, wz);
                    habitat = noises.habitat().eval2D(wx, wz);
                }
                float rawT = (float) ridge;
                float rawH = (float) habitat;
                long tempQ = Climate.quantizeCoord(rawT);
                long humidQ = Climate.quantizeCoord(rawH);
                int colOffset = hz * 6 + hx;
                for (int qyIdx = 0; qyIdx < QUART_COUNT_Y; qyIdx++) {
                    float rawD = (float) Mth.clampedMap((QUART_MIN_Y + qyIdx) << 2, -256.0D, 256.0D, -2.0D, 2.0D);
                    int biomeIdx = profile.matchBiomeIndex(tempQ, humidQ, depthQ[qyIdx], rawT, rawH, rawD);
                    quartBiomesHalo[qyIdx * 36 + colOffset] = (byte) biomeIdx;
                }
            }
        }

        // 3. Dynamic ceiling pruning per 4x4 horizontal cell, then sample 3D lattice only up to needed corner Y.
        double cliffMargin = 7.0D * profile.cliffMaxAbs + 1.0D;
        int[] cellMaxCy = new int[16];
        int[] cornerMaxCy = new int[25];
        int chunkMaxCy = 1;
        for (int cz = 0; cz < 4; cz++) {
            for (int cx = 0; cx < 4; cx++) {
                double maxRel = Math.max(
                        Math.max(latRelief[cz * 5 + cx], latRelief[cz * 5 + cx + 1]),
                        Math.max(latRelief[(cz + 1) * 5 + cx], latRelief[(cz + 1) * 5 + cx + 1]));
                int ceilBlockY = Mth.ceil(maxRel + cliffMargin);
                // At y >= 222 density is strictly -1.0, so cell cy = 59 (y = 216..223) is the absolute upper cap.
                int maxCy = Mth.clamp((ceilBlockY - MIN_Y) >> 3, 1, 59);
                cellMaxCy[cz * 4 + cx] = maxCy;
                if (maxCy > chunkMaxCy) chunkMaxCy = maxCy;
                int topCorner = maxCy + 1;
                int i00 = cz * 5 + cx;
                int i10 = i00 + 1;
                int i01 = i00 + 5;
                int i11 = i01 + 1;
                if (topCorner > cornerMaxCy[i00]) cornerMaxCy[i00] = topCorner;
                if (topCorner > cornerMaxCy[i10]) cornerMaxCy[i10] = topCorner;
                if (topCorner > cornerMaxCy[i01]) cornerMaxCy[i01] = topCorner;
                if (topCorner > cornerMaxCy[i11]) cornerMaxCy[i11] = topCorner;
            }
        }

        // Flat 3D density lattice: cornerIdx * 65 + cy.
        double[] lattice = new double[25 * 65];
        for (int lz = 0; lz < 5; lz++) {
            int wz = startZ + (lz << 2);
            for (int lx = 0; lx < 5; lx++) {
                int wx = startX + (lx << 2);
                int idx = lz * 5 + lx;
                int base = idx * 65;
                int maxCorner = cornerMaxCy[idx];
                double rel = latRelief[idx];
                double fold = latFold[idx];
                double fault = latFault[idx];
                double moist = latHabitat[idx];
                double shaft = latShaft[idx];
                double sink = latSinkhole[idx];
                double chan = latThroat[idx];
                for (int cy = 0; cy <= maxCorner; cy++) {
                    int y = MIN_Y + (cy << 3);
                    lattice[base + cy] = evaluateDensity(noises, wx, y, wz, rel, fold, fault, moist, shaft, sink, chan);
                }
            }
        }

        // 4. Top-down section-by-section fused interpolation + surface painting + heightmap & count reduction.
        byte[] sectionUniform = new byte[SECTION_COUNT];
        byte[][] sectionBlocks = new byte[SECTION_COUNT][];
        short[] sectionNonEmpty = new short[SECTION_COUNT];
        short[] sectionTickingBlock = new short[SECTION_COUNT];
        short[] sectionTickingFluid = new short[SECTION_COUNT];
        int[] worldSurfaceY = new int[256];
        byte[] worldSurfacePal = new byte[256];
        int[] oceanFloorY = new int[256];
        byte[] oceanFloorPal = new byte[256];
        Arrays.fill(worldSurfaceY, Integer.MIN_VALUE);
        Arrays.fill(oceanFloorY, Integer.MIN_VALUE);

        int[] stoneDepthAbove = new int[256];
        byte[] scratch = new byte[4096];
        boolean[] palNonEmpty = profile.paletteNonEmpty;
        boolean[] palTickBlock = profile.paletteTickingBlock;
        boolean[] palTickFluid = profile.paletteTickingFluid;
        boolean[] palWsOpaque = profile.paletteWorldSurfaceOpaque;
        boolean[] palOfOpaque = profile.paletteOceanFloorOpaque;
        int seaLevel = profile.seaLevel;
        int bottomY = profile.bottomY;
        int deepY = profile.deepY;

        int maxActiveSection = chunkMaxCy >> 1;
        // Sections strictly above maxActiveSection remain uniform AIR (0).
        for (int sec = maxActiveSection; sec >= 0; sec--) {
            int nonEmpty = 0;
            int tickBlock = 0;
            int tickFluid = 0;
            int firstPal = -1;
            boolean allSame = true;

            int secBaseY = MIN_Y + (sec << 4);
            // Each 16-block section spans 2 vertical 8-block cells: upper (sec*2 + 1) then lower (sec*2).
            for (int subCell = 1; subCell >= 0; subCell--) {
                int cy = (sec << 1) + subCell;
                int cellBaseY = secBaseY + (subCell << 3);

                for (int cz = 0; cz < 4; cz++) {
                    for (int cx = 0; cx < 4; cx++) {
                        int cellIdx = cz * 4 + cx;
                        if (cy > cellMaxCy[cellIdx]) {
                            // Pure air cell: zero out scratch slice and reset stoneDepthAbove for these 16 columns.
                            for (int dy = 7; dy >= 0; dy--) {
                                int localY = (subCell << 3) + dy;
                                int yRow = localY << 8;
                                for (int dz = 0; dz < 4; dz++) {
                                    int lz = (cz << 2) + dz;
                                    int row = yRow | (lz << 4) | (cx << 2);
                                    scratch[row] = 0;
                                    scratch[row + 1] = 0;
                                    scratch[row + 2] = 0;
                                    scratch[row + 3] = 0;
                                }
                            }
                            for (int dz = 0; dz < 4; dz++) {
                                int lz = (cz << 2) + dz;
                                for (int dx = 0; dx < 4; dx++) {
                                    stoneDepthAbove[((cx << 2) + dx) << 4 | lz] = 0;
                                }
                            }
                            if (firstPal == -1) {
                                firstPal = 0;
                            } else if (firstPal != 0) {
                                allSame = false;
                            }
                            continue;
                        }

                        int b00 = (cz * 5 + cx) * 65 + cy;
                        int b10 = (cz * 5 + cx + 1) * 65 + cy;
                        int b01 = ((cz + 1) * 5 + cx) * 65 + cy;
                        int b11 = ((cz + 1) * 5 + cx + 1) * 65 + cy;

                        double n000 = lattice[b00];
                        double n100 = lattice[b10];
                        double n001 = lattice[b01];
                        double n101 = lattice[b11];
                        double n010 = lattice[b00 + 1];
                        double n110 = lattice[b10 + 1];
                        double n011 = lattice[b01 + 1];
                        double n111 = lattice[b11 + 1];

                        for (int dy = 7; dy >= 0; dy--) {
                            double ty = dy * 0.125D;
                            double v00 = Mth.lerp(ty, n000, n010);
                            double v10 = Mth.lerp(ty, n100, n110);
                            double v01 = Mth.lerp(ty, n001, n011);
                            double v11 = Mth.lerp(ty, n101, n111);

                            int y = cellBaseY + dy;
                            int localY = (subCell << 3) + dy;
                            int yRow = localY << 8;

                            for (int dx = 0; dx < 4; dx++) {
                                double tx = dx * 0.25D;
                                double vz0 = Mth.lerp(tx, v00, v10);
                                double vz1 = Mth.lerp(tx, v01, v11);
                                int lx = (cx << 2) + dx;
                                int wx = startX + lx;
                                int colBase = lx << 4;

                                for (int dz = 0; dz < 4; dz++) {
                                    double density = Mth.lerp(dz * 0.25D, vz0, vz1);
                                    int lz = (cz << 2) + dz;
                                    int col = colBase | lz;
                                    int pal;
                                    if (density > 0.0D) {
                                        int above = ++stoneDepthAbove[col];
                                        if (y < bottomY) {
                                            pal = EmberTerrainProfile.PALETTE_BOTTOM;
                                        } else if (above <= 2) {
                                            int biomeIdx = sampleZoomedBiome(
                                                    quartBiomesHalo, biomeZoomSeed, chunkQuartX, chunkQuartZ,
                                                    wx, y, startZ + lz);
                                            pal = profile.strataPaletteIndex(y, above, biomeIdx);
                                        } else {
                                            pal = y < deepY
                                                    ? EmberTerrainProfile.PALETTE_DEEP
                                                    : EmberTerrainProfile.PALETTE_DEFAULT_ROCK;
                                        }
                                    } else if (y >= seaLevel) {
                                        pal = EmberTerrainProfile.PALETTE_AIR;
                                        stoneDepthAbove[col] = 0;
                                    } else {
                                        pal = EmberTerrainProfile.PALETTE_DEFAULT_FLUID;
                                    }

                                    scratch[yRow | (lz << 4) | lx] = (byte) pal;
                                    if (firstPal == -1) {
                                        firstPal = pal;
                                    } else if (pal != firstPal) {
                                        allSame = false;
                                    }
                                    if (pal != 0) {
                                        if (palNonEmpty[pal]) nonEmpty++;
                                        if (palTickBlock[pal]) tickBlock++;
                                        if (palTickFluid[pal]) tickFluid++;
                                        if (worldSurfaceY[col] == Integer.MIN_VALUE && palWsOpaque[pal]) {
                                            worldSurfaceY[col] = y;
                                            worldSurfacePal[col] = (byte) pal;
                                        }
                                        if (oceanFloorY[col] == Integer.MIN_VALUE && palOfOpaque[pal]) {
                                            oceanFloorY[col] = y;
                                            oceanFloorPal[col] = (byte) pal;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            sectionNonEmpty[sec] = (short) nonEmpty;
            sectionTickingBlock[sec] = (short) tickBlock;
            sectionTickingFluid[sec] = (short) tickFluid;
            if (nonEmpty == 0) {
                sectionUniform[sec] = 0;
            } else if (allSame) {
                sectionUniform[sec] = (byte) firstPal;
            } else {
                sectionUniform[sec] = -1;
                sectionBlocks[sec] = Arrays.copyOf(scratch, 4096);
            }
        }

        // 5. Compute exact 16x16 per-block (moisture, ridge) and basin activity mask for EmberBasins.
        double[] colMoisture = new double[256];
        double[] colRidge = new double[256];
        int basinMask = 0;
        for (int lx = 0; lx < 16; lx++) {
            int wx = startX + lx;
            int colBase = lx << 4;
            for (int lz = 0; lz < 16; lz++) {
                int wz = startZ + lz;
                double m = noises.habitat().eval2D(wx, wz);
                double r = noises.ridge().eval2D(wx, wz);
                int col = colBase | lz;
                colMoisture[col] = m;
                colRidge[col] = r;
                if (m > 0.46D) basinMask |= EmberChunkData.MASK_WATER_BASIN;
                if (m < -0.19D) basinMask |= EmberChunkData.MASK_LAVA_BASIN;
                if (m > 0.51D && r > -0.32D && r < 0.21D) basinMask |= EmberChunkData.MASK_HIGH_WATER;
                if (m < 0.59D) basinMask |= EmberChunkData.MASK_RIVER_WET;
            }
        }

        return new EmberChunkData(
                chunkX, chunkZ, biomeZoomSeed,
                quartBiomesHalo, sectionUniform, sectionBlocks,
                sectionNonEmpty, sectionTickingBlock, sectionTickingFluid,
                worldSurfaceY, worldSurfacePal, oceanFloorY, oceanFloorPal,
                colMoisture, colRidge, basinMask, true
        );
    }

    /**
     * Exact replication of {@link net.minecraft.world.level.biome.BiomeManager#getBiome}
     * reading from our self-contained {@code 6 x 6 x 128} quart biome halo.
     */
    public static int sampleZoomedBiome(byte[] quartHalo, long biomeZoomSeed,
                                        int chunkQuartX, int chunkQuartZ,
                                        int blockX, int blockY, int blockZ) {
        int i = blockX - 2;
        int j = blockY - 2;
        int k = blockZ - 2;
        int l = i >> 2;
        int i1 = j >> 2;
        int j1 = k >> 2;
        double d0 = (double) (i & 3) / 4.0D;
        double d1 = (double) (j & 3) / 4.0D;
        double d2 = (double) (k & 3) / 4.0D;

        int best = 0;
        double bestDist = Double.POSITIVE_INFINITY;
        for (int idx = 0; idx < 8; idx++) {
            boolean bx = (idx & 4) == 0;
            boolean by = (idx & 2) == 0;
            boolean bz = (idx & 1) == 0;
            int qx = bx ? l : l + 1;
            int qy = by ? i1 : i1 + 1;
            int qz = bz ? j1 : j1 + 1;
            double dx = bx ? d0 : d0 - 1.0D;
            double dy = by ? d1 : d1 - 1.0D;
            double dz = bz ? d2 : d2 - 1.0D;
            double dist = getFiddledDistance(biomeZoomSeed, qx, qy, qz, dx, dy, dz);
            if (bestDist > dist) {
                best = idx;
                bestDist = dist;
            }
        }

        int rx = (best & 4) == 0 ? l : l + 1;
        int ry = (best & 2) == 0 ? i1 : i1 + 1;
        int rz = (best & 1) == 0 ? j1 : j1 + 1;

        int hx = Mth.clamp(rx - (chunkQuartX - 1), 0, 5);
        int hz = Mth.clamp(rz - (chunkQuartZ - 1), 0, 5);
        int qyIdx = Mth.clamp(ry - QUART_MIN_Y, 0, QUART_COUNT_Y - 1);
        return quartHalo[(qyIdx * 6 + hz) * 6 + hx] & 0xFF;
    }

    private static double getFiddledDistance(long seed, int x, int y, int z, double dx, double dy, double dz) {
        long s = LinearCongruentialGenerator.next(seed, x);
        s = LinearCongruentialGenerator.next(s, y);
        s = LinearCongruentialGenerator.next(s, z);
        s = LinearCongruentialGenerator.next(s, x);
        s = LinearCongruentialGenerator.next(s, y);
        s = LinearCongruentialGenerator.next(s, z);
        double fx = getFiddle(s);
        s = LinearCongruentialGenerator.next(s, seed);
        double fy = getFiddle(s);
        s = LinearCongruentialGenerator.next(s, seed);
        double fz = getFiddle(s);
        return Mth.square(dz + fz) + Mth.square(dy + fy) + Mth.square(dx + fx);
    }

    private static double getFiddle(long s) {
        double d = (double) Math.floorMod(s >> 24, 1024) / 1024.0D;
        return (d - 0.5D) * 0.9D;
    }
}
