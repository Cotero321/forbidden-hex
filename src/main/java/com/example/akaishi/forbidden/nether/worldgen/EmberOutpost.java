package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;

/** Small wayside structures. Every foundation and projecting beam stays inside the owner chunk. */
final class EmberOutpost {
    private static final Block STONE = Blocks.POLISHED_BLACKSTONE_BRICKS;
    private static final Block RAIL = Blocks.POLISHED_BLACKSTONE_BRICK_WALL;
    private final WorldGenLevel world;
    private final BlockPos floor;
    private final Block wood = NetherVegetation.DUSKROOT_PLANKS.get();
    private final Block post = NetherVegetation.STRIPPED_DUSKROOT_LOG.get();

    private EmberOutpost(WorldGenLevel world, BlockPos floor) {
        this.world=world;
        this.floor=floor;
    }

    static boolean place(WorldGenLevel world, ChunkPos chunk, BlockPos ground) {
        if (ground.getY()<15 || ground.getY()>219) return false;
        var roll=RandomSource.create(world.getSeed()^Mth.getSeed(chunk.x,3486,chunk.z));
        if (roll.nextInt(128)!=0 || PalaceProtection.chunkReserved(chunk,16)
                || EmberSettlement.reserved(world,chunk) || EmberLandmarks.reserved(world,chunk)
                || EmberRuins.candidate(world.getSeed(),chunk,false)
                || EmberBasins.nearVent(world,chunk,76)) return false;
        String region=world.getBiome(ground).unwrapKey().map(k->k.location().getPath()).orElse("");
        boolean tower=region.equals("ember/peaks");
        boolean dock=region.equals("ember/rift");
        if (!tower && !dock && !region.equals("ember/marsh") && !region.equals("ember/wastes")) return false;
        int low=256, high=-256;
        var center=chunk.getMiddleBlockPosition(0);
        for (int x=-5;x<=5;x++) for (int z=-4;z<=4;z++) {
            var p=center.offset(x,0,z);
            int y=world.getHeight(Heightmap.Types.WORLD_SURFACE_WG,p.getX(),p.getZ())-1;
            if (!world.getFluidState(p.atY(y)).isEmpty()) return false;
            low=Math.min(low,y);
            high=Math.max(high,y);
        }
        if (high-low>6 || high>224) return false;
        var site=new EmberOutpost(world,center.atY(high));
        if (tower) site.tower();
        else if (dock) site.hoist();
        else site.aqueduct();
        return true;
    }

    private void put(int x,int y,int z,Block b) {
        world.setBlock(floor.offset(x,y,z),b.defaultBlockState(),2);
    }

    private void column(int x,int z,int top,Block b) {
        for (int y=-1; y>=-7 && world.isEmptyBlock(floor.offset(x,y,z)); y--) put(x,y,z,STONE);
        for (int y=0; y<=top; y++) put(x,y,z,b);
    }

    private void deck(int r,int y) {
        for (int x=-r;x<=r;x++) for (int z=-r;z<=r;z++) {
            if (y==0) column(x,z,0,STONE);
            else put(x,y,z,wood);
            if (Math.max(Math.abs(x),Math.abs(z))==r && (y>0 || Math.abs(x)>1))
                put(x,y+1,z,RAIL);
        }
    }

    private void ladder(int x,int z,int h) {
        column(x,z,h,post);
        for (int y=1;y<=h;y++) world.setBlock(floor.offset(x,y,z+1),
                Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.SOUTH),2);
    }

    private void chest(int x,int y,int z) {
        put(x,y,z,Blocks.CHEST);
        if (world.getBlockEntity(floor.offset(x,y,z)) instanceof RandomizableContainerBlockEntity chest)
            chest.setLootTable(new ResourceLocation("forbidden_hex","chests/ember_waystation"),world.getSeed()^floor.asLong());
    }

    private void tower() {
        deck(4,0);
        deck(3,6);
        deck(4,12);
        for (int x:new int[]{-2,2}) for (int z:new int[]{-2,2}) {
            column(x,z,16,post);
            put(x,15,z,Blocks.SHROOMLIGHT);
        }
        for (int x=-4;x<=4;x++) for (int z=-4;z<=4;z++) {
            int r=Math.max(Math.abs(x),Math.abs(z));
            if (r<4 || x+z<3) put(x,18-r/2,z,STONE);
        }
        ladder(0,-1,12);
        chest(-1,7,1);
        put(2,1,0,Blocks.CRAFTING_TABLE);
    }

    private void hoist() {
        deck(4,0);
        deck(3,6);
        for (int x:new int[]{-2,2}) {
            column(x,-1,11,post);
            column(x,2,7,post);
            for (int y=8;y<11;y++) put(x,y,10-y,wood);
        }
        for (int x=-3;x<=3;x++) put(x,11,-1,post);
        for (int z=-6;z<=2;z++) put(0,11,z,post);
        for (int y=4;y<=10;y++) put(0,y,-6,Blocks.CHAIN);
        put(0,3,-6,Blocks.BARREL);
        ladder(-1,0,6);
        chest(1,1,1);
    }

    private void aqueduct() {
        for (int x=-7;x<=6;x++) {
            if (x==2 || x==3) continue;
            for (int z=-1;z<=1;z++) {
                if (x==-5 || x==0 || x==5) column(x,z,5,STONE);
                put(x,6,z,STONE);
                if (z!=0 || x==-7 || x==1 || x==4 || x==6) put(x,7,z,STONE);
            }
            if (x>=-6 && x<=0) world.setBlock(floor.offset(x,7,0),
                    UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock(),2);
        }
        ladder(-5,1,7);
        column(-4,2,0,STONE);
        chest(-4,1,2);
    }
}
