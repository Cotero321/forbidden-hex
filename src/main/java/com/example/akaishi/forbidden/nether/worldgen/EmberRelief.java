package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** All shapes fit in the owning chunk. Separate seeds keep changes out of the vegetation stream. */
final class EmberRelief {
    private EmberRelief() {}

    private static RandomSource roll(WorldGenLevel world, BlockPos p) {
        return RandomSource.create(world.getSeed() ^ Mth.getSeed(p.getX(), p.getY(), p.getZ()) ^ 0x53A96F09L);
    }

    static boolean surface(WorldGenLevel world, BlockPos center, String biome) {
        RandomSource r = roll(world, center);
        return switch (biome) {
            case "wastes" -> r.nextInt(4) == 0 && dune(world, center, r);
            case "peaks", "rift" -> r.nextInt(3) == 0 && columns(world, center, biome.equals("rift"), r);
            default -> false;
        };
    }

    private static BlockPos ground(WorldGenLevel world, BlockPos column) {
        return world.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, column).below();
    }

    private static boolean dune(WorldGenLevel world, BlockPos center, RandomSource r) {
        int crest = 3 + r.nextInt(4);
        boolean alongX = r.nextBoolean();
        boolean placed = false;
        for (int u = -7; u <= 7; u++) for (int v = -6; v <= 6; v++) {
            double cross = v - 1.5 * Math.cos(u * .37);
            double section = 1 - u*u / 56.0 - Math.abs(cross) / (cross < 0 ? 5 : 3);
            int height = Mth.floor(crest * section);
            if (height <= 0) continue;
            BlockPos p = ground(world, center.offset(alongX ? u : v, 0, alongX ? v : u));
            var floor = world.getBlockState(p);
            if (!floor.is(NetherTerrainBlocks.ASHEN_TURF.get()) && !floor.is(NetherTerrainBlocks.ASH_SOIL.get())
                    && !floor.is(NetherTerrainBlocks.PACKED_ASH.get())) continue;
            for (int y = 1; y <= height; y++) {
                if (!put(world, p.above(y), y == height ? NetherTerrainBlocks.ASH_SOIL.get()
                        : NetherTerrainBlocks.PACKED_ASH.get())) break;
                placed = true;
            }
        }
        return placed;
    }

    private static boolean columns(WorldGenLevel world, BlockPos center, boolean canyon, RandomSource r) {
        BlockPos origin = ground(world, center);
        if (origin.getY() > 214 || origin.getY() < 12) return false;
        boolean fumarole = !canyon && r.nextInt(3) == 0;
        boolean placed = false;
        // Staggered joints leave narrow walkable notches between the columns.
        for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
            if (a*a + b*b > 5 || (a != 0 || b != 0) && r.nextInt(4) == 0) continue;
            int cx = 3*a - (b & 1), cz = b*3;
            int high = canyon ? 12 + r.nextInt(15) : 6 + r.nextInt(10);
            high -= 2 * (Math.abs(a) + Math.abs(b));
            if (fumarole) high = 2 + r.nextInt(3);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                if (x*z != 0 && (x == z || r.nextBoolean())) continue;
                BlockPos p = ground(world, center.offset(cx+x, 0, cz+z));
                var floor = world.getBlockState(p);
                if (!floor.is(EmberMasonry.CRUST.get()) && !floor.is(EmberMasonry.BRECCIA.get())) continue;
                int h = high + origin.getY() - p.getY();
                if (h <= 0 || h > 30) continue;
                boolean throat = fumarole && a == 0 && b == 0 && x == 0 && z == 0;
                for (int dy = 1; dy <= (throat ? 1 : h); dy++) {
                    Block block = throat ? Blocks.MAGMA_BLOCK : canyon
                            ? (dy == h ? EmberMasonry.BRECCIA.get() : EmberMasonry.TUFF.get())
                            : fumarole ? EmberMasonry.SINTER.get() : Blocks.BASALT;
                    if (fumarole && !throat && dy == h) {
                        if (a == 0 && b == 0) block = EmberMasonry.SULFUR.get();
                        else if (x == 0 && z == 0) block = EmberMasonry.GLASS.get();
                    }
                    if (!put(world, p.above(dy), block)) break;
                    placed = true;
                }
            }
        }
        return placed;
    }

    static void glow(WorldGenLevel world, BlockPos anchor, boolean hanging, RandomSource random) {
        if (anchor.getY() < -218) return;
        Direction face = hanging ? Direction.DOWN : Direction.UP;
        // Pillars and trees can cover the original seam. Try their flank at the same elevation.
        int start = random.nextInt(4);
        for (int i = -1; i < 4; i++) {
            var pos = i < 0 ? anchor : anchor.relative(Direction.from2DDataValue((start + i) & 3), 4);
            int x = pos.getX() & 15, z = pos.getZ() & 15;
            if (x < 2 || x > 13 || z < 2 || z > 13 || !exposedRock(world, pos, face)) continue;
            if (cluster(world, pos, face, EmberEcology.region(world, pos), random)) return;
        }
    }

    private static boolean cluster(WorldGenLevel world, BlockPos anchor, Direction face, String biome,
                                   RandomSource random) {
        var mineral = switch (biome) {
            case "crystals", "abyss", "pillars" -> EmberMasonry.VIOLET_GLOWSTONE;
            case "fungi", "heart_fungi", "sea", "ash_caves" -> EmberMasonry.JADE_GLOWSTONE;
            default -> EmberMasonry.AMBER_GLOWSTONE;
        };
        var state = mineral.get().defaultBlockState();
        // The second block must fit before writing either end of a connected seam.
        int first = random.nextInt(4), target = 2 + random.nextInt(3);
        int count = 1;
        for (int i = 0; i < 4 && count < target; i++) {
            var side = Direction.from2DDataValue((first + i) & 3);
            var pos = anchor.relative(side);
            if (!exposedRock(world, pos, face)) continue;
            if (count == 1) world.setBlock(anchor, state, 2);
            world.setBlock(pos, state, 2);
            count++;
            var end = pos.relative(side);
            if (count < target && random.nextBoolean() && exposedRock(world, end, face)) {
                world.setBlock(end, state, 2);
                count++;
            }
        }
        return count > 1;
    }

    private static boolean exposedRock(WorldGenLevel world, BlockPos pos, Direction face) {
        return EmberMinerals.host(world.getBlockState(pos)) && world.isEmptyBlock(pos.relative(face))
                && !EmberEcology.region(world, pos).equals("dark");
    }

    static void spikes(WorldGenLevel world, BlockPos base, int height) {
        RandomSource r = roll(world, base);
        if (r.nextInt(3) != 0) return;
        int hanging = Math.min(46, height * (4 + r.nextInt(3)) / 10);
        int rising = Math.min(24, height * (1 + r.nextInt(2)) / 10);
        taper(world, base.above(height + 1), Direction.DOWN, hanging, EmberMasonry.DEEP.get());
        taper(world, base, Direction.UP, rising, EmberMasonry.TUFF.get());
    }

    private static void taper(WorldGenLevel world, BlockPos center, Direction dir, int length, Block rock) {
        int radius = Math.min(4, 1 + length / 9);
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            int size = Mth.floor(length * Math.pow(Math.max(0, 1 - Math.hypot(x, z)/(radius+.5)), 1.6));
            BlockPos anchor = center.offset(x, 0, z);
            if (size == 0 || !world.getBlockState(anchor).isFaceSturdy(world, anchor, dir)) continue;
            for (int i = 1; i <= size; i++) {
                if (!put(world, anchor.relative(dir, i), i <= size/4 ? Blocks.BASALT : rock)) break;
            }
        }
    }

    static boolean geode(WorldGenLevel world, BlockPos base) {
        RandomSource r = roll(world, base);
        if (r.nextInt(4) != 0 || !world.getBlockState(base).isFaceSturdy(world, base, Direction.UP)) return false;
        BlockPos center = base.above(4);
        Direction opening = Direction.Plane.HORIZONTAL.getRandomDirection(r);
        // Require a clear chamber before placing the hollow shell and its walk-in aperture.
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-4,-3,-4), center.offset(4,4,4)))
            if (p.distSqr(center) <= 20 && !world.isEmptyBlock(p)) return false;
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            int radial = x*x + z*z;
            int along = x*opening.getStepX() + z*opening.getStepZ();
            if (radial > 20) continue;
            if (radial <= 6) put(world, base.offset(x,1,z), Blocks.CALCITE);
            for (int y = -3; y <= 4; y++) {
                int d = radial + y*y;
                if (d < 9 || d > 20 || along > 0 && radial - along*along <= 2 && y >= -2 && y <= 0) continue;
                Block wall = d >= 17 ? Blocks.SMOOTH_BASALT : d >= 14 ? Blocks.CALCITE : Blocks.AMETHYST_BLOCK;
                put(world, center.offset(x,y,z), wall);
            }
        }
        for (Direction face : Direction.values()) {
            if (face == opening || face == Direction.DOWN) continue;
            BlockPos p = center.relative(face, 2);
            var cluster = Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(AmethystClusterBlock.FACING, face.getOpposite());
            if (world.isEmptyBlock(p) && cluster.canSurvive(world, p)) world.setBlock(p, cluster, 2);
        }
        return true;
    }

    private static boolean put(WorldGenLevel world, BlockPos p, Block block) {
        return p.getY() <= 248 && world.isEmptyBlock(p) && world.setBlock(p, block.defaultBlockState(), 2);
    }
}
