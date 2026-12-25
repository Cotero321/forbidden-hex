package com.example.akaishi.forbidden.nether.worldgen.compute;

import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

/**
 * Immutable per-{@code RandomState} compiled profile for the Ember dimension.
 * Holds the 7 extracted noises, compact block palette with random-tick metadata,
 * and 21 quantized climate boxes for zero-allocation biome matching.
 */
public final class EmberTerrainProfile {
    public static final int MIN_Y = -256;
    public static final int HEIGHT = 512;
    public static final int MAX_Y = 255;
    public static final int SECTION_COUNT = 32;
    public static final int QUART_MIN_Y = -64;
    public static final int QUART_COUNT_Y = 128;

    public static final int PALETTE_AIR = 0;
    public static final int PALETTE_DEFAULT_ROCK = 1;
    public static final int PALETTE_BOTTOM = 2;
    public static final int PALETTE_DEEP = 3;
    public static final int PALETTE_DEFAULT_FLUID = 4;

    public record BiomeBox(
            long tempMin, long tempMax,
            long humidMin, long humidMax,
            long depthMin, long depthMax,
            int biomeIndex,
            int floorPaletteIndex) {

        public long distanceSq(long t, long h, long d) {
            long dt = spanDist(tempMin, tempMax, t);
            long dh = spanDist(humidMin, humidMax, h);
            long dd = spanDist(depthMin, depthMax, d);
            return dt * dt + dh * dh + dd * dd;
        }

        private static long spanDist(long min, long max, long value) {
            long above = value - max;
            if (above > 0L) return above;
            long below = min - value;
            return Math.max(below, 0L);
        }
    }

    public final boolean valid;
    public final String invalidReason;
    public final EmberNoiseSnapshots.EmberNoiseBundle noises;
    public final int seaLevel;
    public final int bottomY;
    public final int deepY;
    public final BlockState[] palette;
    public final boolean[] paletteNonEmpty;
    public final boolean[] paletteTickingBlock;
    public final boolean[] paletteTickingFluid;
    public final boolean[] paletteWorldSurfaceOpaque;
    public final boolean[] paletteOceanFloorOpaque;
    public final BiomeBox[] biomeBoxes;
    public final Holder<Biome>[] biomeHolders;
    public final int[] biomeFloorPalette;
    public final Climate.ParameterList<Holder<Biome>> fallbackBiomeList;
    public final long[] depthQuantizedByQy;
    public final double cliffMaxAbs;

    private EmberTerrainProfile(String invalidReason) {
        this.valid = false;
        this.invalidReason = invalidReason;
        this.noises = null;
        this.seaLevel = -248;
        this.bottomY = -248;
        this.deepY = -160;
        this.palette = new BlockState[0];
        this.paletteNonEmpty = new boolean[0];
        this.paletteTickingBlock = new boolean[0];
        this.paletteTickingFluid = new boolean[0];
        this.paletteWorldSurfaceOpaque = new boolean[0];
        this.paletteOceanFloorOpaque = new boolean[0];
        this.biomeBoxes = new BiomeBox[0];
        this.biomeHolders = null;
        this.biomeFloorPalette = new int[0];
        this.fallbackBiomeList = null;
        this.depthQuantizedByQy = new long[0];
        this.cliffMaxAbs = 0.0D;
    }

    @SuppressWarnings("unchecked")
    public EmberTerrainProfile(EmberNoiseSnapshots.EmberNoiseBundle noises,
                               int seaLevel, int bottomY, int deepY,
                               List<BlockState> paletteList,
                               List<BiomeBox> boxes,
                               List<Holder<Biome>> holders,
                               Climate.ParameterList<Holder<Biome>> fallbackBiomeList) {
        this.valid = true;
        this.invalidReason = null;
        this.noises = noises;
        this.seaLevel = seaLevel;
        this.bottomY = bottomY;
        this.deepY = deepY;
        this.palette = paletteList.toArray(BlockState[]::new);
        int n = this.palette.length;
        this.paletteNonEmpty = new boolean[n];
        this.paletteTickingBlock = new boolean[n];
        this.paletteTickingFluid = new boolean[n];
        this.paletteWorldSurfaceOpaque = new boolean[n];
        this.paletteOceanFloorOpaque = new boolean[n];
        var wsPred = Heightmap.Types.WORLD_SURFACE_WG.isOpaque();
        var ofPred = Heightmap.Types.OCEAN_FLOOR_WG.isOpaque();
        for (int i = 0; i < n; i++) {
            BlockState s = this.palette[i];
            this.paletteNonEmpty[i] = !s.isAir();
            this.paletteTickingBlock[i] = s.isRandomlyTicking();
            this.paletteTickingFluid[i] = !s.getFluidState().isEmpty() && s.getFluidState().isRandomlyTicking();
            this.paletteWorldSurfaceOpaque[i] = wsPred.test(s);
            this.paletteOceanFloorOpaque[i] = ofPred.test(s);
        }
        this.biomeBoxes = boxes.toArray(BiomeBox[]::new);
        this.biomeHolders = holders.toArray(Holder[]::new);
        this.biomeFloorPalette = new int[this.biomeBoxes.length];
        for (int i = 0; i < this.biomeBoxes.length; i++) {
            this.biomeFloorPalette[i] = this.biomeBoxes[i].floorPaletteIndex();
        }
        this.fallbackBiomeList = fallbackBiomeList;
        this.depthQuantizedByQy = new long[QUART_COUNT_Y];
        for (int i = 0; i < QUART_COUNT_Y; i++) {
            int blockY = (QUART_MIN_Y + i) << 2;
            double depth = Mth.clampedMap(blockY, -256.0D, 256.0D, -2.0D, 2.0D);
            this.depthQuantizedByQy[i] = Climate.quantizeCoord((float) depth);
        }
        this.cliffMaxAbs = Math.max(0.0D, noises.cliff().maxValue());
    }

    /** Pure-metadata profile constructor (zero BlockState/Heightmap bootstrap dependency). */
    public EmberTerrainProfile(EmberNoiseSnapshots.EmberNoiseBundle noises,
                               int seaLevel, int bottomY, int deepY,
                               boolean[] paletteNonEmpty,
                               boolean[] paletteTickingBlock,
                               boolean[] paletteTickingFluid,
                               boolean[] paletteWorldSurfaceOpaque,
                               boolean[] paletteOceanFloorOpaque,
                               List<BiomeBox> boxes) {
        this.valid = true;
        this.invalidReason = null;
        this.noises = noises;
        this.seaLevel = seaLevel;
        this.bottomY = bottomY;
        this.deepY = deepY;
        this.palette = new BlockState[paletteNonEmpty.length];
        this.paletteNonEmpty = paletteNonEmpty.clone();
        this.paletteTickingBlock = paletteTickingBlock.clone();
        this.paletteTickingFluid = paletteTickingFluid.clone();
        this.paletteWorldSurfaceOpaque = paletteWorldSurfaceOpaque.clone();
        this.paletteOceanFloorOpaque = paletteOceanFloorOpaque.clone();
        this.biomeBoxes = boxes.toArray(BiomeBox[]::new);
        this.biomeHolders = null;
        this.biomeFloorPalette = new int[this.biomeBoxes.length];
        for (int i = 0; i < this.biomeBoxes.length; i++) {
            this.biomeFloorPalette[i] = this.biomeBoxes[i].floorPaletteIndex();
        }
        this.fallbackBiomeList = null;
        this.depthQuantizedByQy = new long[QUART_COUNT_Y];
        for (int i = 0; i < QUART_COUNT_Y; i++) {
            int blockY = (QUART_MIN_Y + i) << 2;
            double depth = Mth.clampedMap(blockY, -256.0D, 256.0D, -2.0D, 2.0D);
            this.depthQuantizedByQy[i] = Climate.quantizeCoord((float) depth);
        }
        this.cliffMaxAbs = Math.max(0.0D, noises.cliff().maxValue());
    }

    public static EmberTerrainProfile invalid(String reason) {
        return new EmberTerrainProfile(reason);
    }

    /**
     * Exact quantized match across the 21 Ember biome boxes.
     * Falls back to Mojang's {@link Climate.ParameterList#findValue} only on exact distance ties
     * so boundary resolution is 100% identical to R-tree traversal.
     */
    public int matchBiomeIndex(long tempQ, long humidQ, long depthQ, float rawTemp, float rawHumid, float rawDepth) {
        long bestDist = Long.MAX_VALUE;
        int bestIdx = 0;
        boolean tied = false;
        BiomeBox[] boxes = this.biomeBoxes;
        for (int i = 0; i < boxes.length; i++) {
            long dist = boxes[i].distanceSq(tempQ, humidQ, depthQ);
            if (dist < bestDist) {
                bestDist = dist;
                bestIdx = i;
                tied = false;
            } else if (dist == bestDist) {
                tied = true;
            }
        }
        if (tied && fallbackBiomeList != null) {
            Holder<Biome> exact = fallbackBiomeList.findValue(
                    Climate.target(rawTemp, rawHumid, 0.0F, 0.0F, rawDepth, 0.0F));
            for (int i = 0; i < biomeHolders.length; i++) {
                if (biomeHolders[i].equals(exact)) {
                    return i;
                }
            }
        }
        return bestIdx;
    }

    /** Computes the strata material palette index for a default-rock voxel at height {@code y}. */
    public int strataPaletteIndex(int y, int stoneDepthAbove, int biomeIndex) {
        if (y < bottomY) {
            return PALETTE_BOTTOM;
        }
        if (stoneDepthAbove <= 2 && biomeIndex >= 0 && biomeIndex < biomeFloorPalette.length) {
            int floor = biomeFloorPalette[biomeIndex];
            if (floor >= 0) {
                return floor;
            }
        }
        return y < deepY ? PALETTE_DEEP : PALETTE_DEFAULT_ROCK;
    }

    public BlockState defaultRock() {
        return palette.length > PALETTE_DEFAULT_ROCK ? palette[PALETTE_DEFAULT_ROCK] : Blocks.STONE.defaultBlockState();
    }
}
