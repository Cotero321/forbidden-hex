package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import java.util.HashSet;
import java.util.List;

/**
 * Batch 2b C04: fossil cinderstone in the lower layer (G11f/G14 only).
 * Runs after the whole chunk is decorated, so vanilla nether fossils (step 7) already exist.
 * Soul sand valley: host blocks touching a bone block become fossil cinderstone (ragged edge, 1/2).
 * L1 ash_caverns: rare small wall landmark (1/3 chunks, at most 6 blocks), not an ore vein.
 * Owner chunk only, Y8-122, fluid-free hosts, decoration reservations honoured; own random source, so no existing
 * feature order, index or random draw changes.
 */
public final class FossilCinderstoneDecoration {
    public static final int MIN_Y = 8, MAX_Y = 122, L1_MIN_Y = 35, L1_MAX_Y = 95, L1_MAX_BLOCKS = 6;
    private FossilCinderstoneDecoration() { }

    public static boolean supports(NoiseBasedChunkGenerator generator) {
        return generator.stable(NetherWorldgen.G11F_SETTINGS) || generator.stable(NetherWorldgen.G14_SETTINGS);
    }

    /** Called from the TAIL of ChunkGenerator.applyBiomeDecoration. */
    public static void afterDecoration(WorldGenLevel world, ChunkAccess chunk, ChunkGenerator generator) {
        if (!(generator instanceof NoiseBasedChunkGenerator noise) || !supports(noise)) return;
        if (!world.getLevel().dimension().equals(Level.NETHER) || world.getMinBuildHeight() != 0 || world.getHeight() != 256) return;
        var pos = chunk.getPos();
        var planner = NetherPlanningContext.forG11(noise, world.getLevel().getChunkSource().randomState());
        placeInChunk(world, pos, random(world.getSeed(), pos), NetherEcologyReservations.forDecoration(world, planner, pos, noise));
    }

    public static RandomSource random(long seed, ChunkPos pos) {
        return RandomSource.create(seed ^ pos.x * 341873128712L ^ pos.z * 132897987541L ^ 0x2B6F55C1D4E3A9L);
    }

    /** Same production entry for bounded fixtures: reads and writes only inside the owner chunk. */
    public static int placeInChunk(WorldGenLevel world, ChunkPos chunk, RandomSource random,
                                   List<NetherEcologyReservations.Mask> masks) {
        return valleyEdges(world, chunk, random, masks) + ashCavernLandmark(world, chunk, random, masks);
    }

    private static int valleyEdges(WorldGenLevel world, ChunkPos chunk, RandomSource random, List<NetherEcologyReservations.Mask> masks) {
        boolean valley = false;
        for (int y = MIN_Y; y <= MAX_Y && !valley; y += 8)
            for (int dz = 2; dz < 16 && !valley; dz += 4)
                for (int dx = 2; dx < 16 && !valley; dx += 4)
                    valley = world.getBiome(new BlockPos(chunk.getMinBlockX() + dx, y, chunk.getMinBlockZ() + dz)).is(Biomes.SOUL_SAND_VALLEY);
        if (!valley) return 0;
        var fossil = NetherTerrainBlocks.FOSSIL_CINDERSTONE.get().defaultBlockState();
        var seen = new HashSet<BlockPos>();
        int placed = 0;
        for (int y = MIN_Y; y <= MAX_Y; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            var bone = new BlockPos(chunk.getMinBlockX() + x, y, chunk.getMinBlockZ() + z);
            if (!world.getBlockState(bone).is(Blocks.BONE_BLOCK)) continue;
            for (var d : Direction.values()) {
                var n = bone.relative(d);
                if (!inChunk(n, chunk) || n.getY() < MIN_Y || n.getY() > MAX_Y || !seen.add(n)) continue;
                var host = world.getBlockState(n);
                if (!valleyHost(host) || !host.getFluidState().isEmpty() || !LayeredNetherPatchFeature.writable(n, masks)) continue;
                if (!world.getBiome(n).is(Biomes.SOUL_SAND_VALLEY) || random.nextInt(2) != 0) continue;
                if (world.setBlock(n, fossil, 2)) placed++;
            }
        }
        return placed;
    }

    private static int ashCavernLandmark(WorldGenLevel world, ChunkPos chunk, RandomSource random, List<NetherEcologyReservations.Mask> masks) {
        if (random.nextInt(3) != 0) return 0;
        int x = chunk.getMinBlockX() + 2 + random.nextInt(12), z = chunk.getMinBlockZ() + 2 + random.nextInt(12);
        BlockPos origin = null; int found = 0;
        for (int y = L1_MIN_Y; y <= L1_MAX_Y; y++) {
            var p = new BlockPos(x, y, z);
            if (!l1Host(world, p, masks) || !exposed(world, p, chunk)) continue;
            if (random.nextInt(++found) == 0) origin = p;
        }
        if (origin == null) return 0;
        var fossil = NetherTerrainBlocks.FOSSIL_CINDERSTONE.get().defaultBlockState();
        int placed = 0; var pos = origin;
        for (int i = 0; i < L1_MAX_BLOCKS; i++) {
            if (inChunk(pos, chunk) && pos.getY() >= L1_MIN_Y && pos.getY() <= L1_MAX_Y && l1Host(world, pos, masks)
                    && world.setBlock(pos, fossil, 2)) placed++;
            pos = pos.offset(random.nextInt(3) - 1, random.nextInt(3) - 1, random.nextInt(3) - 1);
        }
        return placed;
    }

    private static boolean l1Host(WorldGenLevel world, BlockPos pos, List<NetherEcologyReservations.Mask> masks) {
        var host = world.getBlockState(pos);
        return LayeredNetherPatchFeature.mineralHost(host) && host.getFluidState().isEmpty()
                && LayeredNetherPatchFeature.writable(pos, masks) && ashCaverns(world, pos);
    }

    private static boolean exposed(WorldGenLevel world, BlockPos pos, ChunkPos chunk) {
        for (var d : Direction.values()) {
            var n = pos.relative(d);
            if (!inChunk(n, chunk)) continue;
            var s = world.getBlockState(n);
            if (s.isAir() && s.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private static boolean ashCaverns(WorldGenLevel world, BlockPos pos) {
        return world.getBiome(pos).unwrapKey().map(k -> k.location().getNamespace().equals("forbidden_hex")
                && k.location().getPath().startsWith("nether/") && k.location().getPath().endsWith("/ash_caverns")).orElse(false);
    }

    public static boolean valleyHost(BlockState state) {
        return state.is(Blocks.SOUL_SOIL) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.NETHERRACK)
                || state.is(Blocks.BASALT) || state.is(Blocks.BLACKSTONE) || LayeredNetherPatchFeature.mineralHost(state);
    }

    private static boolean inChunk(BlockPos pos, ChunkPos chunk) {
        return (pos.getX() >> 4) == chunk.x && (pos.getZ() >> 4) == chunk.z;
    }
}
