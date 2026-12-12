package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

/** Add a walkable bank on the new, low side of a pre-migration roof. */
final class NetherRoofBanks {
    private static final int FLOOR = 138;

    private NetherRoofBanks() {}

    static boolean place(WorldGenRegion region, NoiseBasedChunkGenerator generator, ChunkPos chunk) {
        if (!generator.stable(NetherWorldgen.G11F_SETTINGS) && !generator.stable(NetherWorldgen.G14_SETTINGS))
            return false;
        int dx = chunk.getMiddleBlockX() - NetherLandmarkPlanner.SINGLE_PALACE_CORE_X;
        int dz = chunk.getMiddleBlockZ() - NetherLandmarkPlanner.SINGLE_PALACE_CORE_Z;
        int distance = Math.max(Math.max(-dx, -dz), Math.max(dx, dz) - NetherLandmarkPlanner.PALACE_SIZE);
        if (distance <= NetherLandmarkPlanner.PALACE_TRANSITION + 128 + 192 + 16) return false;

        int[] rises = null;
        var pos = new BlockPos.MutableBlockPos();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int sx = side.getStepX(), sz = side.getStepZ();
            // Old saves also have a ring of terrain-only chunks around the explored area.
            var old = region.getChunk(chunk.x+sx, chunk.z+sz, ChunkStatus.CARVERS, false);
            if (old == null) continue;
            for (int i = 0; i < 16; i++) {
                int x = chunk.getMinBlockX() + (sx == 0 ? i : sx > 0 ? 15 : 0);
                int z = chunk.getMinBlockZ() + (sz == 0 ? i : sz > 0 ? 15 : 0);
                var type = old.getStatus().isOrAfter(ChunkStatus.FEATURES)
                        ? Heightmap.Types.WORLD_SURFACE : Heightmap.Types.WORLD_SURFACE_WG;
                int y = old.getHeight(type, x+sx, z+sz);
                if (y <= FLOOR+1 || y > 198) continue;
                pos.set(x+sx, y, z+sz);
                if (!natural(old.getBlockState(pos)) || !natural(old.getBlockState(pos.below()))) continue;
                if (rises == null) rises = new int[256];
                int rise = Math.min(15, y-FLOOR-1);
                for (int step = 0; step < rise; step++) {
                    int index = ((z-sz*step)&15)*16 + ((x-sx*step)&15);
                    rises[index] = Math.max(rises[index], rise-step);
                }
            }
        }
        if (rises == null || !region.getLevel().structureManager().forWorldGenRegion(region)
                .startsForStructure(chunk, structure -> true).isEmpty()) return false;
        boolean changed = false;
        for (int i = 0; i < rises.length; i++) {
            if (rises[i] == 0) continue;
            int x = chunk.getMinBlockX() + (i&15), z = chunk.getMinBlockZ() + (i>>4);
            if (region.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) != FLOOR+1
                    || !natural(region.getBlockState(pos.set(x,FLOOR,z)))) continue;
            // Distinct stone prevents a finished bank from seeding another one in the next chunk.
            for (int dy = 1; dy <= rises[i]; dy++)
                changed |= region.setBlock(pos.setY(FLOOR+dy), Blocks.BLACKSTONE.defaultBlockState(), 2);
        }
        return changed;
    }

    private static boolean natural(BlockState state) {
        return state.is(NetherTerrainBlocks.ASHEN_TURF.get()) || state.is(NetherTerrainBlocks.ASH_SOIL.get())
                || state.is(NetherTerrainBlocks.CINDERSTONE.get()) || state.is(NetherTerrainBlocks.BANDED_CINDERSTONE.get())
                || state.is(NetherTerrainBlocks.PACKED_ASH.get()) || state.is(NetherTerrainBlocks.SOUL_SILT.get())
                || state.is(NetherTerrainBlocks.OBSIDIAN_SCREE.get());
    }
}
