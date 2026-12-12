package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;

/** The same continuous fields drive the biome source and the shores on both sides of a chunk edge. */
final class EmberBasins {
    private EmberBasins() {}

    record Vent(int x, int z, boolean dormant) {}

    static Vent vent(Climate.Sampler sampler, ChunkPos chunk) {
        // Each 320-block cell nominates its highest sampled ridge. The 80-block
        // margin contains the whole cone, so every chunk agrees on the vent.
        int west = Math.floorDiv(chunk.getMinBlockX(), 320) * 320;
        int north = Math.floorDiv(chunk.getMinBlockZ(), 320) * 320;
        double peak = .42;
        Vent vent = null;
        for (int x = west + 80; x <= west + 240; x += 40) {
            for (int z = north + 80; z <= north + 240; z += 40) {
                var sample = new DensityFunction.SinglePointContext(x, 0, z);
                double value = sampler.temperature().compute(sample);
                if (value <= peak) continue;
                peak = value;
                vent = new Vent(x, z, sampler.humidity().compute(sample) > .13);
            }
        }
        return vent;
    }

    static void place(WorldGenLevel world, ChunkPos chunk) {
        var sampler = world.getLevel().getChunkSource().randomState().sampler();
        BlockState water = UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock();
        BlockState lava = Blocks.LAVA.defaultBlockState();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Vent vent = vent(sampler, chunk);
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                var at = new DensityFunction.SinglePointContext(x, 0, z);
                double ridge = sampler.temperature().compute(at);
                double moisture = sampler.humidity().compute(at);
                cursor.set(x, 0, z);
                if (moisture > .46) basin(world, cursor, -194, 19, (moisture - .46) * 4, water);
                if (moisture < -.19) basin(world, cursor, -158, 15, (-.19 - moisture) * 3, lava);
                double radius = vent == null ? 80 : Math.hypot(x - vent.x, z - vent.z);
                if (radius < 80) {
                    caldera(world, cursor, radius, vent.dormant ? water : lava);
                } else if (moisture > .51 && ridge > -.32 && ridge < .21) {
                    int y = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                    if (y > 47 && y < 59) basin(world, cursor, 53, 3, Math.min((59-y) * .2, Math.min((y-47)*.2, (moisture-.51)*10)), water);
                }
            }
        }
    }

    private static void basin(WorldGenLevel world, BlockPos.MutableBlockPos p, int level,
                              int depth, double strength, BlockState fluid) {
        int floor = level + 3 - (int) ((depth + 3) * Math.min(1, strength));
        int roof = level + (int) (Math.min(1, strength) * depth * 1.5);
        BlockState rock = (fluid.is(Blocks.LAVA) ? EmberMasonry.SINTER.get() : Blocks.BLACKSTONE).defaultBlockState();
        for (int y = floor - 3; y <= floor; y++) world.setBlock(p.setY(y), rock, 2);
        for (int y = floor + 1; y <= level; y++) world.setBlock(p.setY(y), fluid, 2);
        for (int y = Math.max(level, floor) + 1; y <= roof; y++)
            world.setBlock(p.setY(y), Blocks.AIR.defaultBlockState(), 2);
    }

    private static void caldera(WorldGenLevel world, BlockPos.MutableBlockPos p, double radius, BlockState fluid) {
        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX(), p.getZ());
        int floor = radius < 26 ? 166 + Mth.floor(radius * radius / 15)
                : Mth.floor(Mth.lerp((radius - 26) / 54, 211, top - 1));
        BlockState crust = (floor <= 190 && radius < 26 && fluid.is(Blocks.LAVA)
                ? EmberMasonry.SINTER : EmberMasonry.CRUST).get().defaultBlockState();
        for (int y = floor - 5; y <= floor; y++)
            world.setBlock(p.setY(y), y < floor - 2 ? Blocks.BASALT.defaultBlockState() : crust, 2);
        for (int y = top; y < floor - 5; y++) world.setBlock(p.setY(y), Blocks.BLACKSTONE.defaultBlockState(), 2);
        int limit = radius < 26 ? Math.max(top, 191) : top;
        for (int y = floor + 1; y < limit; y++)
            world.setBlock(p.setY(y), radius < 26 && y <= 190 ? fluid : Blocks.AIR.defaultBlockState(), 2);
    }
}
