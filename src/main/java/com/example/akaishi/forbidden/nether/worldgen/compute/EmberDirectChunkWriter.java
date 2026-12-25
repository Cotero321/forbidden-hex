package com.example.akaishi.forbidden.nether.worldgen.compute;

import com.example.akaishi.forbidden.mixin.EmberChunkSectionAccessor;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Arrays;

/**
 * Direct bulk writer for Ember chunk sections, biomes, and heightmaps.
 *
 * <ul>
 *   <li>Pure-AIR sections: zero-write skip;</li>
 *   <li>Single-state homogeneous sections: O(1) SingleValue {@link PalettedContainer#read(FriendlyByteBuf)};</li>
 *   <li>Mixed sections: native bit-packed {@link PalettedContainer#read(FriendlyByteBuf)}
 *       (4-bit LinearPalette for &le; 16 distinct states, 5-bit HashMapPalette for &le; 32)
 *       plus direct {@code nonEmpty / tickingBlock / tickingFluid} count writes.</li>
 * </ul>
 */
public final class EmberDirectChunkWriter {
    private static final ThreadLocal<FriendlyByteBuf> SCRATCH_BUF =
            ThreadLocal.withInitial(() -> new FriendlyByteBuf(Unpooled.buffer(4096)));

    private EmberDirectChunkWriter() {
    }

    /** Writes precomputed 4x4x128 quart biomes directly into chunk sections without noise evaluation. */
    public static void writeBiomes(ChunkAccess chunk, EmberChunkData data, EmberTerrainProfile profile,
                                   Climate.Sampler sampler) {
        int chunkQuartX = data.chunkX << 2;
        int chunkQuartZ = data.chunkZ << 2;
        Holder<Biome>[] holders = profile.biomeHolders;
        BiomeResolver resolver = (qx, qy, qz, ignoredSampler) -> {
            int lx = Mth.clamp(qx - chunkQuartX, 0, 3);
            int lz = Mth.clamp(qz - chunkQuartZ, 0, 3);
            int qyIdx = Mth.clamp(qy - EmberTerrainProfile.QUART_MIN_Y, 0, EmberTerrainProfile.QUART_COUNT_Y - 1);
            return holders[data.innerQuartBiome(lx, qyIdx, lz)];
        };

        LevelChunkSection[] sections = chunk.getSections();
        int minSectionY = chunk.getMinSection();
        for (int s = 0; s < sections.length; s++) {
            sections[s].fillBiomesFromNoise(resolver, sampler, chunkQuartX, (minSectionY + s) << 2, chunkQuartZ);
        }
    }

    /**
     * Bulk-writes all 32 sections' block states, block counts, and heightmaps into {@code chunk}.
     * Pure-AIR sections are skipped completely.
     */
    public static void writeBlocksAndHeightmaps(ProtoChunk chunk, EmberChunkData data, EmberTerrainProfile profile) {
        LevelChunkSection[] sections = chunk.getSections();
        BlockState[] palette = profile.palette;
        int[] globalIds = new int[palette.length];
        for (int i = 0; i < palette.length; i++) {
            globalIds[i] = Block.getId(palette[i]);
        }

        int[] localMap = new int[palette.length];
        int[] localToGlobal = new int[palette.length];
        FriendlyByteBuf buf = SCRATCH_BUF.get();

        for (int sec = 0; sec < EmberTerrainProfile.SECTION_COUNT; sec++) {
            byte uniform = data.sectionUniformPalette[sec];
            if (uniform == 0) {
                // Pure AIR: fresh ProtoChunk section is already single-value AIR with 0 counts.
                continue;
            }
            LevelChunkSection section = sections[sec];
            PalettedContainer<BlockState> states = section.getStates();
            if (uniform > 0) {
                writeSingleValueSection(states, globalIds[uniform & 0xFF], buf);
            } else {
                writeMixedSection(states, data.sectionBlocks[sec], globalIds, localMap, localToGlobal, buf);
            }
            EmberChunkSectionAccessor counts = (EmberChunkSectionAccessor) (Object) section;
            counts.forbiddenHex$setNonEmptyBlockCount(data.sectionNonEmpty[sec]);
            counts.forbiddenHex$setTickingBlockCount(data.sectionTickingBlock[sec]);
            counts.forbiddenHex$setTickingFluidCount(data.sectionTickingFluid[sec]);

            // Defensively mark any fluid voxels for postprocessing (none in standard Ember noise/surface).
            if (data.sectionTickingFluid[sec] > 0) {
                markFluidPostprocessing(chunk, sec, data, palette);
            }
        }

        Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        for (int lx = 0; lx < 16; lx++) {
            int colBase = lx << 4;
            for (int lz = 0; lz < 16; lz++) {
                int col = colBase | lz;
                int wsY = data.worldSurfaceY[col];
                if (wsY != Integer.MIN_VALUE) {
                    worldSurface.update(lx, wsY, lz, palette[data.worldSurfacePal[col] & 0xFF]);
                }
                int ofY = data.oceanFloorY[col];
                if (ofY != Integer.MIN_VALUE) {
                    oceanFloor.update(lx, ofY, lz, palette[data.oceanFloorPal[col] & 0xFF]);
                }
            }
        }
    }

    /** Packs a single-value section (bits = 0) into {@code states} via MC's native read path. */
    public static void writeSingleValueSection(PalettedContainer<BlockState> states, int globalStateId,
                                               FriendlyByteBuf buf) {
        buf.clear();
        buf.writeByte(0);
        buf.writeVarInt(globalStateId);
        buf.writeVarInt(0);
        states.read(buf);
    }

    /**
     * Packs a mixed 4096-entry section directly into MC's native {@link PalettedContainer} bit layout.
     * Supports arbitrary distinct state counts (4-bit LinearPalette, 5..8-bit HashMapPalette).
     */
    public static void writeMixedSection(PalettedContainer<BlockState> states, byte[] blockIndices,
                                         int[] globalIds, int[] localMap, int[] localToGlobal,
                                         FriendlyByteBuf buf) {
        Arrays.fill(localMap, -1);
        int localCount = 0;
        for (int i = 0; i < 4096; i++) {
            int pal = blockIndices[i] & 0xFF;
            if (localMap[pal] == -1) {
                localMap[pal] = localCount;
                localToGlobal[localCount] = globalIds[pal];
                localCount++;
            }
        }
        if (localCount == 1) {
            writeSingleValueSection(states, localToGlobal[0], buf);
            return;
        }

        int bits = Math.max(4, Mth.ceillog2(localCount));
        long[] packed = packSectionLongs(blockIndices, localMap, bits);

        buf.clear();
        buf.writeByte(bits);
        buf.writeVarInt(localCount);
        for (int i = 0; i < localCount; i++) {
            buf.writeVarInt(localToGlobal[i]);
        }
        buf.writeLongArray(packed);
        states.read(buf);
    }

    /** Pure packing helper exposed for unit-test verification against {@code SimpleBitStorage}. */
    public static long[] packSectionLongs(byte[] blockIndices, int[] localMap, int bits) {
        int valuesPerLong = 64 / bits;
        int longCount = (4096 + valuesPerLong - 1) / valuesPerLong;
        long[] data = new long[longCount];
        if (bits == 4) {
            // Fast path: 16 entries per 64-bit word (zero division / remainder).
            for (int w = 0; w < 256; w++) {
                int base = w << 4;
                long word = 0L;
                for (int slot = 0; slot < 16; slot++) {
                    long v = localMap[blockIndices[base + slot] & 0xFF];
                    word |= v << (slot << 2);
                }
                data[w] = word;
            }
            return data;
        }
        int wordIdx = 0;
        int shift = 0;
        int maxShift = valuesPerLong * bits;
        long word = 0L;
        for (int i = 0; i < 4096; i++) {
            long v = localMap[blockIndices[i] & 0xFF];
            word |= v << shift;
            shift += bits;
            if (shift == maxShift) {
                data[wordIdx++] = word;
                word = 0L;
                shift = 0;
            }
        }
        if (shift > 0) {
            data[wordIdx] = word;
        }
        return data;
    }

    private static void markFluidPostprocessing(ProtoChunk chunk, int sec, EmberChunkData data, BlockState[] palette) {
        byte[] blocks = data.sectionBlocks[sec];
        byte uniform = data.sectionUniformPalette[sec];
        int startX = data.chunkX << 4;
        int startZ = data.chunkZ << 4;
        int baseY = EmberTerrainProfile.MIN_Y + (sec << 4);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int ly = 0; ly < 16; ly++) {
            for (int lz = 0; lz < 16; lz++) {
                for (int lx = 0; lx < 16; lx++) {
                    int pal = uniform >= 0 ? (uniform & 0xFF) : (blocks[(((ly << 4) | lz) << 4) | lx] & 0xFF);
                    if (!palette[pal].getFluidState().isEmpty()) {
                        chunk.markPosForPostprocessing(pos.set(startX + lx, baseY + ly, startZ + lz));
                    }
                }
            }
        }
    }
}
