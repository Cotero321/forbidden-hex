package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.ecology.RemnantSettlementPopulation;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Translate the authored upper village around a real well, leaving the old shaft codec unchanged. */
final class EmberWellVillage {
    private static final int TEMPLATE_Y = 150;
    private record Terrain(int height, boolean grove) {}
    private static final EmberSiteCache<Terrain> TERRAIN = new EmberSiteCache<>();
    // Chunks of one village share its layout. The full plan captures absolute positions and building choices.
    private static final LoadingCache<NetherSettlementLayout.Plan, NetherSettlementLayout> LAYOUTS =
            CacheBuilder.newBuilder().maximumSize(8).build(CacheLoader.from(NetherSettlementLayout::new));

    private EmberWellVillage() {}

    private static Terrain terrain(WorldGenLevel world, int x, int z) {
        var source = world.getLevel().getChunkSource();
        var generator = source.getGenerator();
        var random = source.randomState();
        var biome = generator.getBiomeSource().getNoiseBiome(x>>2, 16, z>>2, random.sampler());
        String region = biome.unwrapKey().map(k->k.location().getPath()).orElse("");
        if (!region.equals("ember/wastes") && !region.equals("ember/grove")) return null;
        int y = generator.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,world,random);
        if (y<32 || y>155) return null;
        for (int dx : new int[]{-24,0,24}) for (int dz : new int[]{-24,0,24}) {
            if (dx == 0 && dz == 0) continue;
            int h = generator.getBaseHeight(x+dx,z+dz,Heightmap.Types.OCEAN_FLOOR_WG,world,random);
            if (Math.abs(h-y)>9) return null;
        }
        return new Terrain(y, region.equals("ember/grove"));
    }

    static int place(WorldGenLevel world, BlockPos well, ChunkPos chunk) {
        int x = well.getX(), z = well.getZ();
        if (Math.abs(chunk.getMiddleBlockX()-x)>48 || Math.abs(chunk.getMiddleBlockZ()-z)>48
                || Math.abs(x)>NetherLandmarkPlanner.WORLD_LIMIT-64 || Math.abs(z)>NetherLandmarkPlanner.WORLD_LIMIT-64)
            return 0;
        var source = world.getLevel().getChunkSource();
        var generator = source.getGenerator();
        Terrain site = TERRAIN.get(world.getSeed(), source.randomState().sampler(), generator,
                x, z, () -> terrain(world, x, z));
        if (site == null) return 0;
        int y = site.height;
        int dy = y-TEMPLATE_Y;
        var passage = new T1PassageLayout.Plan(x,z,94,TEMPLATE_Y,1,0);
        var kind = (Mth.getSeed(well)&1)==0 ? NetherSettlementLayout.Kind.FARM_VILLAGE : NetherSettlementLayout.Kind.HAMLET;
        var plan = new NetherSettlementLayout.Plan(passage,kind,site.grove ? "duskroot_woodland" : "ashen_meadow");
        var layout = LAYOUTS.getUnchecked(plan);
        var clip = new BoundingBox(chunk.getMinBlockX(),-248,chunk.getMinBlockZ(),chunk.getMaxBlockX(),248,chunk.getMaxBlockZ());
        var floors = new int[256];
        java.util.Arrays.fill(floors,Integer.MAX_VALUE);
        layout.visit(clip,chunk,(p,state)->{
            if (Math.abs(p.getX()-x)<=7 && Math.abs(p.getZ()-z)<=7) return;
            int index = (p.getX()&15)+16*(p.getZ()&15);
            floors[index] = Math.min(floors[index],p.getY()+dy);
        });
        for (int i=0;i<256;i++) {
            int bottom = floors[i];
            if (bottom==Integer.MAX_VALUE) continue;
            var p = chunk.getBlockAt(i&15,bottom,i>>4);
            for (int h=1;h<=14;h++) {
                var below = p.below(h);
                if (world.getBlockState(below).isCollisionShapeFullBlock(world,below)) break;
                world.setBlock(below,Blocks.BLACKSTONE.defaultBlockState(),2);
            }
            for (int h=0;h<=12;h++) world.setBlock(p.above(h),Blocks.AIR.defaultBlockState(),2);
        }
        layout.visit(clip,chunk,(p,state)->{
            if (Math.abs(p.getX()-x)>7 || Math.abs(p.getZ()-z)>7) world.setBlock(p.above(dy),state,2);
        });
        RemnantSettlementPopulation.populateVillage(world,generator,plan,clip,0,dy);
        return y;
    }
}
