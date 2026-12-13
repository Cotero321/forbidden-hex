package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.function.Supplier;

/** Surface scan for the final Ember rule, which only needs depth above and the exact biome. */
public final class EmberSurfaceBuilder {
    private EmberSurfaceBuilder() {}

    /** Returns false before any writes when vanilla biome extensions require the full surface pass. */
    public static boolean build(EmberStrataRule rule, BiomeManager biomes, boolean legacyBiomeHeight,
                                ProtoChunk chunk, BlockState defaultBlock) {
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        int[] heights = new int[256];
        var pos = new BlockPos.MutableBlockPos();
        // Vanilla may extend these columns before/after painting. Keep that entire pass intact.
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) + 1;
                heights[x * 16 + z] = top;
                var biome = biomes.getBiome(pos.set(startX + x, legacyBiomeHeight ? 0 : top, startZ + z));
                if (biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.FROZEN_OCEAN)
                        || biome.is(Biomes.DEEP_FROZEN_OCEAN)) return false;
            }
        }

        int chunkMinY = chunk.getMinBuildHeight();
        int chunkMaxY = chunk.getMaxBuildHeight() - 1;
        var sections = chunk.getSections();
        var generationHeight = chunk.getHeightAccessorForGeneration();
        int writeMinY = generationHeight.getMinBuildHeight();
        int writeMaxY = generationHeight.getMaxBuildHeight();
        boolean useSectionWrites = chunk.getStatus() == ChunkStatus.NOISE
                && chunk.hasPrimedHeightmap(Heightmap.Types.OCEAN_FLOOR_WG);
        // One supplier per chunk, with the same block-level BiomeManager lookup as SurfaceRules.Context.
        Supplier<Holder<Biome>> biomeGetter = () -> biomes.getBiome(pos);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                pos.setX(startX + x).setZ(startZ + z);
                int above = 0;
                int y = Math.min(heights[x * 16 + z], chunkMaxY);
                int heightmapFloor = useSectionWrites
                        ? Math.min(heights[x * 16 + z] - 1, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z))
                        : Integer.MIN_VALUE;
                for (int index = chunk.getSectionIndex(y); index >= 0; index--) {
                    var section = sections[index];
                    int bottomY = Math.max(chunkMinY, y & ~15);
                    if (section.hasOnlyAir()) {
                        above = 0;
                        y = bottomY - 1;
                        continue;
                    }

                    for (; y >= bottomY; y--) {
                        var state = section.getBlockState(x, y & 15, z);
                        if (state.isAir()) {
                            above = 0;
                            continue;
                        }
                        // Fluids preserve the depth. Every solid counts, even if it cannot be replaced.
                        if (!state.getFluidState().isEmpty()) continue;
                        above++;
                        if (state != defaultBlock || y < writeMinY || y >= writeMaxY) continue;
                        pos.setY(y);
                        var paint = rule.material(y, above, biomeGetter);
                        if (paint == null) continue;
                        if (y < heightmapFloor) {
                            // At NOISE, lighting is not initialized and both heightmaps ignore writes below their top block.
                            section.setBlockState(x, y & 15, z, paint);
                        } else {
                            chunk.setBlockState(pos, paint, false);
                            if (useSectionWrites) {
                                // Data pack paint can remove a top block, so read the heights again after the write.
                                heightmapFloor = Math.min(chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z),
                                        chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z));
                            }
                        }
                        if (!paint.getFluidState().isEmpty()) chunk.markPosForPostprocessing(pos);
                    }
                }
            }
        }
        return true;
    }

}
