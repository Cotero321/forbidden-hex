package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberColumnClimateCache;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberWorldgenProfiler;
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
    private static final EmberSiteCache<Vent> VENTS = new EmberSiteCache<>();

    public static void clearSiteCache() { VENTS.clearAll(); }

    /** Predicted lava surface only. The caller still checks the loaded terrain. */
    public static java.util.Optional<BlockPos> ventSurface(net.minecraft.server.level.ServerLevel level, ChunkPos cell) {
        Vent v = vent(level.getSeed(), level.getChunkSource().randomState().sampler(), cell);
        return v == null || v.dormant ? java.util.Optional.empty()
                : java.util.Optional.of(new BlockPos(v.x, lakeHeight(v), v.z));
    }

    private static int lakeHeight(Vent vent) { return vent.rim - (vent.dormant ? 24 : 17); }

    static Vent vent(long seed, Climate.Sampler sampler, ChunkPos chunk) {
        // Each 320-block cell nominates its highest sampled ridge. The 80-block
        // margin contains the whole cone, so every chunk agrees on the vent.
        int west = Math.floorDiv(chunk.getMinBlockX(), 320) * 320;
        int north = Math.floorDiv(chunk.getMinBlockZ(), 320) * 320;
        return VENTS.get(seed, sampler, null, west, north, () -> selectVent(seed, sampler, west, north));
    }

    private static Vent selectVent(long seed, Climate.Sampler sampler, int west, int north) {
        double peak = .42;
        Vent vent = null;
        for (int x = west + 80; x <= west + 240; x += 40) {
            for (int z = north + 80; z <= north + 240; z += 40) {
                var sample = new DensityFunction.SinglePointContext(x, 0, z);
                double value = sampler.temperature().compute(sample);
                if (value <= peak) continue;
                if (PalaceProtection.inReservedXZ(x, z, 128)) continue;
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
        long startNs = System.nanoTime();
        var randomState = world.getLevel().getChunkSource().randomState();
        var sampler = randomState.sampler();
        BlockState water = UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock();
        BlockState lava = Blocks.LAVA.defaultBlockState();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Vent vent = vent(world.getSeed(), sampler, chunk);
        int phase = Math.floorMod(world.getSeed(), 256);
        boolean river = Math.abs(Math.IEEEremainder(chunk.getMiddleBlockZ() - phase, 256)) <= 50
                && !EmberSettlement.reserved(world, chunk);
        var climate = EmberColumnClimateCache.get(randomState, chunk);
        boolean nearCaldera = vent != null && chunkIntersectsCircle(chunk, vent.x, vent.z, 80);
        if (climate != null && !nearCaldera && !river && !climate.hasAnyNonRiverBasin()) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.BASINS_DRY_SKIP);
            EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.BASINS, System.nanoTime() - startNs, true);
            return;
        }
        boolean west = river && EmberSettlement.reserved(world, new ChunkPos(chunk.x-1, chunk.z));
        boolean east = river && EmberSettlement.reserved(world, new ChunkPos(chunk.x+1, chunk.z));
        boolean north = river && EmberSettlement.reserved(world, new ChunkPos(chunk.x, chunk.z-1));
        boolean south = river && EmberSettlement.reserved(world, new ChunkPos(chunk.x, chunk.z+1));
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            double line = phase + 24*Math.sin((x + phase)*.019) + 6*Math.cos(x*.061);
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                double moisture = climate != null
                        ? climate.moistureAt(x & 15, z & 15)
                        : sampler.humidity().compute(new DensityFunction.SinglePointContext(x, 0, z));
                cursor.set(x, 0, z);
                if (moisture > .46) basin(world, cursor, -194, 19, (moisture - .46) * 4, water);
                if (river && moisture < .59) {
                    double side = Math.abs(Math.IEEEremainder(z - line, 256));
                    if (side < 12) {
                        int margin = Math.min(Math.min(west ? x & 15 : 16, east ? 15 - (x & 15) : 16),
                                Math.min(north ? z & 15 : 16, south ? 15 - (z & 15) : 16));
                        riverBed(world, cursor, side, moisture, water, margin);
                    }
                }
                if (moisture < -.19) basin(world, cursor, -158, 15, (-.19 - moisture) * 3, lava);
                double radius = vent == null ? 80 : Math.hypot(x - vent.x, z - vent.z);
                if (radius < 80) {
                    caldera(world, cursor, radius, vent, vent.dormant ? water : lava);
                } else if (moisture > .51) {
                    int y = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                    if (y <= 47 || y >= 59) continue;
                    double ridge = climate != null
                            ? climate.ridgeAt(x & 15, z & 15)
                            : sampler.temperature().compute(new DensityFunction.SinglePointContext(x, 0, z));
                    if (ridge > -.32 && ridge < .21)
                        basin(world, cursor, 53, 3, Math.min((59-y) * .2, Math.min((y-47)*.2, (moisture-.51)*10)), water);
                }
            }
        }
        EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.BASINS, System.nanoTime() - startNs, climate != null);
    }

    private static boolean chunkIntersectsCircle(ChunkPos chunk, int cx, int cz, int radius) {
        int nx = Mth.clamp(cx, chunk.getMinBlockX(), chunk.getMaxBlockX());
        int nz = Mth.clamp(cz, chunk.getMinBlockZ(), chunk.getMaxBlockZ());
        double dx = cx - nx;
        double dz = cz - nz;
        return dx * dx + dz * dz < (double) radius * radius;
    }

    // Water and dry fossil channels share one meander. The estuary joins the sea at Y=-194.
    private static void riverBed(WorldGenLevel world, BlockPos.MutableBlockPos p, double side,
                                 double moisture, BlockState water, int margin) {
        int depth = Mth.clamp(Mth.floor((moisture - .05)*22), 0, Math.min(5, margin));
        int bed = -193 - Mth.floor(Math.max(0, 1 - side*side/49) * depth);
        if (moisture > .46) {
            int seaBed = -191 - Mth.floor(22*(moisture - .46)*4);
            bed = Math.min(bed, seaBed);
        }
        int ceiling = -194 + Mth.floor(Math.sqrt(144 - side*side)*.86);
        BlockState lining = (side >= 5 || depth == 0 ? Blocks.CALCITE
                : side >= 3 && bed < -194 ? EmberMasonry.CLAY.get() : EmberMasonry.SINTER.get()).defaultBlockState();
        for (int y = bed-3; y <= bed; y++)
            world.setBlock(p.setY(y), y == bed ? lining : Blocks.BLACKSTONE.defaultBlockState(), 2);
        for (int y = bed+1; y <= -194; y++) world.setBlock(p.setY(y), water, 2);
        for (int y = Math.max(-194, bed)+1; y <= ceiling; y++)
            world.setBlock(p.setY(y), Blocks.AIR.defaultBlockState(), 2);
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
        int lake = lakeHeight(vent);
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
        if (!bed && !vent.dormant && radius > lip + 6 && radius < 75
                && Math.sin(11*angle + .09*radius) + .45*Math.cos(19*angle) > .64) {
            crust = (radius < 52 ? NetherTerrainBlocks.OBSIDIAN_SCREE.get()
                    : NetherTerrainBlocks.PACKED_ASH.get()).defaultBlockState();
        }
        for (int y = floor - 5; y <= floor; y++)
            world.setBlock(p.setY(y), y < floor - 2 ? Blocks.BASALT.defaultBlockState() : crust, 2);
        for (int y = top; y < floor - 5; y++) world.setBlock(p.setY(y), Blocks.BLACKSTONE.defaultBlockState(), 2);
        int limit = Math.max(top, fill + 1);
        for (int y = floor + 1; y < limit; y++)
            world.setBlock(p.setY(y), y <= fill ? fluid : Blocks.AIR.defaultBlockState(), 2);
    }
}
