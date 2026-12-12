package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;

/** Small features on the calcite crust. Centre has at least six blocks of chunk margin. */
final class EmberSaltFlats {
    private EmberSaltFlats() {}

    static void place(WorldGenLevel world, BlockPos floor, RandomSource random) {
        int roll = random.nextInt(24);
        if (roll == 0 && wreck(world, floor)) return;
        if (roll < 6 && pool(world, floor)) return;
        if (roll < 10) {
            var log = NetherVegetation.DUSKROOT_LOG.get();
            int h = 5 + random.nextInt(5);
            for (int y = 1; y <= h; y++) put(world, floor.above(y), log);
            for (int sign : new int[]{1,-1}) {
                var fork = floor.offset(sign, h - (sign > 0 ? 2 : 4), 0);
                put(world, fork, log);
                put(world, fork.offset(sign,0,0), log);
                put(world, fork.offset(sign,1,0), log);
            }
        } else if (roll < 17) {
            int h = 4 + random.nextInt(8);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                int d = x*x + z*z;
                if (d > 4) continue;
                var root = floor.offset(x,0,z);
                if (!world.getBlockState(root).is(Blocks.CALCITE)) continue;
                int length = d == 0 ? h : Math.max(1, h - d*2 - random.nextInt(3));
                for (int y = 1; y <= length; y++) {
                    if (!world.isEmptyBlock(root.above(y))) break;
                    put(world, root.above(y), y == length ? EmberMasonry.SALT.get() : Blocks.CALCITE);
                }
            }
        } else {
            int z = 0;
            for (int x = -6; x <= 6; x++) {
                z = Math.max(-4, Math.min(4, z + random.nextInt(3) - 1));
                var p = floor.offset(x,0,z);
                if (world.getBlockState(p).is(Blocks.CALCITE) && world.isEmptyBlock(p.above()))
                    world.setBlock(p, Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState(), 2);
            }
        }
    }

    private static boolean pool(WorldGenLevel world, BlockPos floor) {
        // Verify the entire lip and bed before opening the first source.
        for (int x = -4; x <= 4; x++) for (int z = -3; z <= 3; z++) {
            if (x*x + 2*z*z > 19) continue;
            var p = floor.offset(x,0,z);
            if (!world.getBlockState(p.below()).is(Blocks.CALCITE)
                    || !(world.isEmptyBlock(p) || world.getBlockState(p).is(Blocks.CALCITE))
                    || !world.isEmptyBlock(p.above())) return false;
        }
        for (int x = -4; x <= 4; x++) for (int z = -3; z <= 3; z++) {
            int d = x*x + 2*z*z;
            if (d > 9 && d <= 19) put(world, floor.offset(x,0,z), Blocks.CALCITE);
        }
        var water = UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock();
        for (int x = -3; x <= 3; x++) for (int z = -2; z <= 2; z++)
            if (x*x + 2*z*z <= 9) world.setBlock(floor.offset(x,0,z), water, 2);
        return true;
    }

    private static boolean wreck(WorldGenLevel world, BlockPos floor) {
        for (int x = -5; x <= 5; x++) {
            var p = floor.offset(x,0,0);
            if (!world.getBlockState(p).is(Blocks.CALCITE) || !world.isEmptyBlock(p.above())) return false;
        }
        var keel = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        for (int x = -5; x <= 5; x++) {
            world.setBlock(floor.offset(x,1,0), keel, 2);
            int beam = Math.abs(x) >= 4 ? 1 : 2;
            for (int z = -beam; z <= beam; z++) {
                if (z == 0) continue;
                put(world, floor.offset(x,1,z), Blocks.DARK_OAK_PLANKS);
                if (Math.abs(z) == beam && !(x < -1 && z > 0)) {
                    put(world, floor.offset(x,2,z), Blocks.DARK_OAK_PLANKS);
                    if (x % 3 == 0 || Math.abs(x) >= 4) put(world, floor.offset(x,3,z), Blocks.DARK_OAK_FENCE);
                }
            }
        }
        for (int y = 2; y <= 7; y++) put(world, floor.offset(1,y,0), Blocks.DARK_OAK_LOG);
        for (int z = -3; z <= 2; z++) {
            put(world, floor.offset(1,6,z), Blocks.DARK_OAK_FENCE);
            if (z < 0) put(world, floor.offset(1,5,z), Blocks.LIGHT_GRAY_WOOL);
        }
        put(world, floor.offset(1,4,-2), Blocks.LIGHT_GRAY_WOOL);
        put(world, floor.offset(1,4,-3), Blocks.LIGHT_GRAY_WOOL);
        put(world, floor.offset(5,2,0), Blocks.DARK_OAK_PLANKS);
        put(world, floor.offset(5,3,0), Blocks.DARK_OAK_PLANKS);
        return true;
    }

    private static void put(WorldGenLevel world, BlockPos pos, Block block) {
        if (world.isEmptyBlock(pos)) world.setBlock(pos, block.defaultBlockState(), 2);
    }
}
