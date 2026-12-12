package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;

/** A through passage in the spine. All geometry stays inside the anchor chunk. */
final class EmberBoneLodge {
    private EmberBoneLodge() {}

    private static BlockPos at(BlockPos base, boolean rotate, int u, int v) {
        return base.offset(rotate ? v : u, 0, rotate ? u : v);
    }

    static BlockPos anchor(WorldGenLevel world, int x, int z, boolean rotate) {
        int y = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        if (y < 20 || y > 210) return null;
        var base = new BlockPos(x,y,z);
        for (int u=-6; u<=6; u++) for (int v=-3; v<=3; v++) {
            if (Math.abs(u)>4 && Math.abs(v)>1) continue;
            var p = at(base, rotate, u, v);
            int top = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,p.getX(),p.getZ());
            if (top < y-4 || top > y+3 || Math.abs(u)==6 && (top < y || top > y+2)
                    || !world.getFluidState(p.atY(top)).isEmpty()) return null;
        }
        return base;
    }

    static void fossils(WorldGenLevel world, BlockPos surface, int u, int side) {
        if (side > 9 || (side > 1 && Math.floorMod(u,7)>1)) return;
        int depth = 7 + Mth.floor(2*Math.sin(u*.12)) + side/3;
        var p = surface.below(depth);
        for (int offset=-1; offset<=1; offset++) {
            var target = p.above(offset);
            var state = world.getBlockState(target);
            if (state.hasBlockEntity() || !state.getFluidState().isEmpty()
                    || !(state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.BLACKSTONE)
                    || state.is(NetherTerrainBlocks.CINDERSTONE.get()) || state.is(EmberMasonry.DEEP.get())
                    || state.is(EmberMasonry.TUFF.get()) || state.is(EmberMasonry.BRECCIA.get())
                    || state.is(EmberMasonry.CRUST.get()) || state.is(EmberMasonry.SINTER.get()))) continue;
            put(world,target,offset==0 ? NetherTerrainBlocks.FOSSIL_CINDERSTONE.get() : Blocks.CALCITE);
        }
    }

    static void build(WorldGenLevel world, BlockPos base, boolean rotate) {
        var planks = NetherVegetation.DUSKROOT_PLANKS.get();
        for (int u=-6; u<=6; u++) for (int v=-3; v<=3; v++) {
            int a = Math.abs(u), b = Math.abs(v);
            if (a>4 && b>1) continue;
            var p = at(base,rotate,u,v);
            int floor = Math.min(2,6-a);
            for (int h=floor-1; h>=-5; h--) {
                if (world.getBlockState(p.above(h)).isCollisionShapeFullBlock(world,p.above(h))) break;
                put(world,p.above(h),EmberMasonry.BRICKS.get());
            }
            put(world,p.above(floor),a>4 ? EmberMasonry.CARVED.get() : planks);
            int roof = 8-b;
            for (int h=floor+1; h<=roof; h++) {
                Block material = Blocks.AIR;
                if (a<=4) {
                    boolean rib = a==4 || u==0;
                    if (h==roof) material = rib ? Blocks.BONE_BLOCK : EmberMasonry.BRICKS.get();
                    else if (b==3) material = rib ? Blocks.BONE_BLOCK
                            : h==4 ? Blocks.IRON_BARS : planks;
                    else if (a==4 && (b>1 || h>=6)) material = b==2 ? Blocks.BONE_BLOCK : planks;
                }
                put(world,p.above(h),material);
            }
        }
        put(world,at(base,rotate,-2,2).above(3),Blocks.CARTOGRAPHY_TABLE);
        put(world,at(base,rotate,-1,2).above(3),Blocks.CRAFTING_TABLE);
        put(world,at(base,rotate,2,-2).above(3),Blocks.BARREL);
        var cache = at(base,rotate,2,-2).above(3);
        if (world.getBlockEntity(cache) instanceof RandomizableContainerBlockEntity barrel)
            barrel.setLootTable(new ResourceLocation("forbidden_hex","chests/ember_fossil_lodge"),
                    world.getSeed() ^ cache.asLong());
        for (int u : new int[]{-3,3}) put(world,at(base,rotate,u,-2).above(3),Blocks.LANTERN);
        for (int u=-1; u<=1; u++) for (int v=-1; v<=1; v++)
            put(world,at(base,rotate,u,v).above(8),planks);
        nest(world,base.above(9));
    }

    static void nest(WorldGenLevel world, BlockPos center) {
        for (int x=-1; x<=1; x++) for (int z=-1; z<=1; z++)
            if (!world.isEmptyBlock(center.offset(x,0,z)) || !world.isEmptyBlock(center.offset(x,1,z))) return;
        for (int x=-1; x<=1; x++) for (int z=-1; z<=1; z++) {
            var p = center.offset(x,0,z);
            put(world,p,x*z==0 ? Blocks.HAY_BLOCK : NetherVegetation.DUSKROOT_LOG.get());
            if (x*z!=0) put(world,p.above(),Blocks.SPRUCE_SLAB);
        }
    }

    private static void put(WorldGenLevel world, BlockPos p, Block block) {
        world.setBlock(p,block.defaultBlockState(),2);
    }
}
