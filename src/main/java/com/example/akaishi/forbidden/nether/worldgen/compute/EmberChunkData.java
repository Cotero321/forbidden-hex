package com.example.akaishi.forbidden.nether.worldgen.compute;

/**
 * Fused precomputed terrain, surface, heightmap, quart-biome halo, and column-climate payload
 * for a single Ember chunk ({@code 16 x 512 x 16}).
 *
 * <p>Homogeneous sections (pure AIR or single uniform solid rock) store {@code null} in
 * {@link #sectionBlocks} and only record {@link #sectionUniformPalette}, keeping per-chunk
 * memory minimal while enabling O(1) section writes.
 */
public final class EmberChunkData {
    public static final int MASK_WATER_BASIN = 1;
    public static final int MASK_LAVA_BASIN = 1 << 1;
    public static final int MASK_HIGH_WATER = 1 << 2;
    public static final int MASK_RIVER_WET = 1 << 3;

    public final int chunkX;
    public final int chunkZ;
    public final long biomeZoomSeed;
    /** 6 x 6 x 128 quart biome indices: index = ((qyIdx * 6) + hz) * 6 + hx, hx/hz in [0..5]. */
    public final byte[] quartBiomesHalo;
    /** -1 = mixed section (see sectionBlocks[s]); 0 = pure AIR; >=1 = single uniform palette index. */
    public final byte[] sectionUniformPalette;
    /** Only non-null for mixed sections; MC section layout ((y << 4) | z) << 4 | x. */
    public final byte[][] sectionBlocks;
    public final short[] sectionNonEmpty;
    public final short[] sectionTickingBlock;
    public final short[] sectionTickingFluid;
    /** Highest opaque block Y per column (lx << 4 | lz), or Integer.MIN_VALUE if empty. */
    public final int[] worldSurfaceY;
    public final byte[] worldSurfacePal;
    public final int[] oceanFloorY;
    public final byte[] oceanFloorPal;
    /** Exact per-block column climate (lx << 4 | lz) for EmberBasins acceleration. */
    public final double[] colMoisture;
    public final double[] colRidge;
    public final int basinActivityMask;
    public final boolean surfaceBaked;

    public EmberChunkData(int chunkX, int chunkZ, long biomeZoomSeed,
                          byte[] quartBiomesHalo,
                          byte[] sectionUniformPalette,
                          byte[][] sectionBlocks,
                          short[] sectionNonEmpty,
                          short[] sectionTickingBlock,
                          short[] sectionTickingFluid,
                          int[] worldSurfaceY,
                          byte[] worldSurfacePal,
                          int[] oceanFloorY,
                          byte[] oceanFloorPal,
                          double[] colMoisture,
                          double[] colRidge,
                          int basinActivityMask,
                          boolean surfaceBaked) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.biomeZoomSeed = biomeZoomSeed;
        this.quartBiomesHalo = quartBiomesHalo;
        this.sectionUniformPalette = sectionUniformPalette;
        this.sectionBlocks = sectionBlocks;
        this.sectionNonEmpty = sectionNonEmpty;
        this.sectionTickingBlock = sectionTickingBlock;
        this.sectionTickingFluid = sectionTickingFluid;
        this.worldSurfaceY = worldSurfaceY;
        this.worldSurfacePal = worldSurfacePal;
        this.oceanFloorY = oceanFloorY;
        this.oceanFloorPal = oceanFloorPal;
        this.colMoisture = colMoisture;
        this.colRidge = colRidge;
        this.basinActivityMask = basinActivityMask;
        this.surfaceBaked = surfaceBaked;
    }

    /** Returns the precomputed quart biome index for inner chunk quart coordinates qx/qz in [0..3], qyIdx in [0..127]. */
    public int innerQuartBiome(int qx, int qyIdx, int qz) {
        return quartBiomesHalo[((qyIdx * 6) + (qz + 1)) * 6 + (qx + 1)] & 0xFF;
    }

    /** Returns the baked palette index at chunk-local (lx, y, lz) where y in [-256..255]. */
    public int paletteAt(int lx, int y, int lz) {
        int sec = (y - EmberTerrainProfile.MIN_Y) >> 4;
        byte uniform = sectionUniformPalette[sec];
        if (uniform >= 0) {
            return uniform & 0xFF;
        }
        byte[] blocks = sectionBlocks[sec];
        return blocks[(((y & 15) << 4) | lz) << 4 | lx] & 0xFF;
    }
}
