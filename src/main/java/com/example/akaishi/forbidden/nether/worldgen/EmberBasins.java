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
public final class EmberBasins {
    private EmberBasins() {}

    record Vent(int x, int z, boolean dormant, int rim, int turn) {}

    static Vent vent(long seed, Climate.Sampler sampler, ChunkPos chunk) {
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
                if (EmberSettlement.nearSurfaceWell(seed, sampler, x, z)) continue;
                peak = value;
                boolean dormant = sampler.humidity().compute(sample) > .13;
                int rim = (dormant ? 165 : 187) + Mth.clamp(Mth.floor((peak - .42) * 90), 0, 26);
                vent = new Vent(x, z, dormant, rim, (int)(Mth.getSeed(x, 483, z) ^ seed) & 3);
            }
        }
        return vent;
    }

    static boolean nearVent(WorldGenLevel world, ChunkPos chunk, int radius) {
        return nearVent(world.getLevel(), chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), radius);
    }

    public static boolean unsafeGateSite(net.minecraft.server.level.ServerLevel level, int x, int z) {
        // 60 blocks to the last lava source, 48 clear blocks and the gate apron.
        return nearVent(level, x, z, 120);
    }

    private static boolean nearVent(net.minecraft.server.level.ServerLevel level, int x, int z, int radius) {
        var sampler = level.getChunkSource().randomState().sampler();
        for (int i = Math.floorDiv(x-radius,320); i <= Math.floorDiv(x+radius,320); i++) {
            for (int j = Math.floorDiv(z-radius,320); j <= Math.floorDiv(z+radius,320); j++) {
                var vent = vent(level.getSeed(), sampler, new ChunkPos(i*20,j*20));
                if (vent != null && Math.hypot(x-vent.x,z-vent.z) < radius) return true;
            }
        }
        return false;
    }

    static void place(WorldGenLevel world, ChunkPos chunk) {
        var sampler = world.getLevel().getChunkSource().randomState().sampler();
        BlockState water = UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock();
        BlockState lava = Blocks.LAVA.defaultBlockState();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Vent vent = vent(world.getSeed(), sampler, chunk);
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
                    caldera(world, cursor, radius, vent, vent.dormant ? water : lava);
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

    private static void caldera(WorldGenLevel world, BlockPos.MutableBlockPos p, double radius, Vent vent,
                                BlockState fluid) {
        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX(), p.getZ());
        int dx = p.getX() - vent.x, dz = p.getZ() - vent.z;
        int u = switch (vent.turn) { case 0 -> dx; case 1 -> dz; case 2 -> -dx; default -> -dz; };
        int v = switch (vent.turn) { case 0 -> dz; case 1 -> -dx; case 2 -> -dz; default -> dx; };
        double angle = Math.atan2(v, u);
        double lip = (vent.dormant ? 39 : 26) + 2 * Math.sin(3*angle) + 2 * Math.cos(5*angle);
        int peak = vent.rim + Mth.floor(3 * Math.sin(4*angle) + 2 * Math.cos(7*angle));
        int lake = vent.rim - (vent.dormant ? 24 : 17);
        int fill = Integer.MIN_VALUE;
        int floor;
        boolean bed = false;
        if (radius < lip) {
            double t = radius / lip;
            int bottom = vent.rim - (vent.dormant ? 38 : 42);
            floor = Mth.floor(Mth.lerp(t*t, bottom, peak));
            if (vent.dormant) {
                // Erosion exposed basalt benches and left a central island above the waterline.
                floor -= Math.floorMod(floor-bottom, 3);
                floor = Math.max(floor, lake + 6 - Mth.floor(radius * .95));
            }
            fill = lake;
            bed = floor <= lake + 2;
        } else {
            floor = Mth.floor(Mth.lerp((radius-lip)/(80-lip), peak, top-1));
        }
        if (!vent.dormant && u >= 10) {
            // A shallow spillway runs down one flank to a closed pool. The banks
            // rise above the upstream neighbour even where the underlying slope drops away.
            double cross = Math.abs(v - 3 * Math.sin((u-10) * .14));
            double edge = Math.min(Math.hypot(Math.max(0,u-50), cross) - 2.5,
                    Math.hypot(u-50, v+2) - 7);
            int line = lake - 2 * Mth.clamp(u-22, 0, 20);
            if (edge <= 0) {
                floor = Math.min(floor, line - 3);
                floor = Math.max(floor, line - 7);
                fill = line;
                bed = true;
            } else if (edge < 9 && radius >= lip) {
                int bank = Mth.floor(Mth.clampedLerp(line+4, floor, (edge-2)/7));
                floor = Math.max(bank, line + 4 - Math.max(0, Mth.floor(edge-2)) * 4);
                bed = edge < 2;
            }
        }
        BlockState crust = bed && !vent.dormant ? EmberMasonry.SINTER.get().defaultBlockState()
                : vent.dormant && radius < lip ? Blocks.BASALT.defaultBlockState()
                : EmberMasonry.CRUST.get().defaultBlockState();
        for (int y = floor - 5; y <= floor; y++)
            world.setBlock(p.setY(y), y < floor - 2 ? Blocks.BASALT.defaultBlockState() : crust, 2);
        for (int y = top; y < floor - 5; y++) world.setBlock(p.setY(y), Blocks.BLACKSTONE.defaultBlockState(), 2);
        int limit = Math.max(top, fill + 1);
        for (int y = floor + 1; y < limit; y++)
            world.setBlock(p.setY(y), y <= fill ? fluid : Blocks.AIR.defaultBlockState(), 2);
    }
}
