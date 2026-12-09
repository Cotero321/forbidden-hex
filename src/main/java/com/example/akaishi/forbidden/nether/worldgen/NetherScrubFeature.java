package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.scrub.NetherScrub;
import com.example.akaishi.forbidden.nether.scrub.WeatheredRootBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Bounded clustered decoration, independent of the resource-flower budget. */
public final class NetherScrubFeature extends Feature<NoneFeatureConfiguration> {
    public static final int MAX_PER_LAYER = 8, MAX_ATTEMPTS_PER_LAYER = 24, MAX_NEIGHBOR_CHECKS = 128;
    private static final String PREFIX = "nether/g11e_v1/";
    public NetherScrubFeature() { super(NoneFeatureConfiguration.CODEC); }
    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var world=context.level();
        if (!world.getLevel().dimension().equals(Level.NETHER)
                || !(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !(generator.stable(NetherWorldgen.G11E_SETTINGS)||NetherWorldgen.isG11F(generator)||NetherWorldgen.isG14(generator))
                || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource)
                || world.getMinBuildHeight()!=0 || world.getHeight()!=256) return false;
        var owner=new ChunkPos(context.origin());
        var planner=NetherPlanningContext.forG11(generator,world.getLevel().getChunkSource().randomState());
        return placeInChunk(world,owner,context.random(),NetherEcologyReservations.forDecoration(world,planner,owner,generator))>0;
    }
    public static int placeInChunk(WorldGenLevel world, ChunkPos owner, RandomSource random, List<NetherEcologyReservations.Mask> masks) {
        int total=0; int[] neighbors={MAX_NEIGHBOR_CHECKS};
        for (boolean lower:new boolean[]{false,true}) {
            if (random.nextInt(lower?3:2)!=0) continue;
            int placed=0;
            for(int cluster=0;cluster<3 && placed<MAX_PER_LAYER;cluster++) {
                int x=owner.getMinBlockX()+3+random.nextInt(10), z=owner.getMinBlockZ()+3+random.nextInt(10);
                var center=surface(world,x,z,lower,random);
                if(center==null) continue;
                for(int attempt=0;attempt<8 && placed<MAX_PER_LAYER;attempt++) {
                    var at=nearby(world,center.offset(random.nextInt(5)-2,0,random.nextInt(5)-2),lower);
                    if(at!=null) placed+=placeAt(world,owner,at,random,masks,neighbors);
                }
            }
            total+=placed;
        }
        return total;
    }
    public static int placeAt(WorldGenLevel world, ChunkPos owner, BlockPos pos, RandomSource random,
            List<NetherEcologyReservations.Mask> masks, int[] neighborBudget) {
        if(!owned(pos,owner)||!height(pos)||!LayeredNetherPatchFeature.writable(pos,masks)) return 0;
        String habitat=biome(world,pos); var chosen=choose(habitat,pos.getY()<128,random);
        if(chosen==null) return 0;
        var old=world.getBlockState(pos); var host=world.getBlockState(pos.below());
        if(!(old.isAir()||old.is(NetherGroundcover.THIN_ASH_LAYER.get()))||!old.getFluidState().isEmpty()
                ||!host.getFluidState().isEmpty()||!GroundcoverBlock.naturalHost(host)) return 0;
        boolean transition=NetherHabitatTransitions.isF(world,pos);
        boolean sediment=soil(host)||old.is(NetherGroundcover.THIN_ASH_LAYER.get());
        if(transition) {
            var site=NetherHabitatTransitions.sample(world,owner,pos,old,host,neighborBudget);
            if(!NetherHabitatTransitions.scrubAllowed(habitat,site)) return 0;
            chosen=chooseTransition(habitat,pos.getY()<128,site,random);
            sediment=site.sediment()||site.relief();
        }
        if(!transition&&!sediment) for(Direction dir:Direction.Plane.HORIZONTAL) {
            if(neighborBudget[0]<=0) break;
            var adjacent=pos.relative(dir);
            if(!owned(adjacent,owner)) continue;
            neighborBudget[0]--;
            if(world.getBlockState(adjacent).is(NetherGroundcover.THIN_ASH_LAYER.get())) {sediment=true;break;}
            if(neighborBudget[0]<=0) break;
            neighborBudget[0]--;
            if(soil(world.getBlockState(adjacent.below()))) {sediment=true;break;}
        }
        if(!sediment||!chosen.canSurvive(world,pos)) return 0;
        boolean written;
        try {written=world.setBlock(pos,chosen,2)&&world.getBlockState(pos).equals(chosen);}
        catch(RuntimeException|Error failure) {
            try {restore(world,pos,old);} catch(RuntimeException|Error recovery) {recovery.addSuppressed(failure);throw recovery;}
            throw failure;
        }
        if(!written) {restore(world,pos,old);return 0;}
        return 1;
    }
    private static void restore(WorldGenLevel world,BlockPos pos,BlockState old) {
        try {
            if(!world.getBlockState(pos).equals(old)) world.setBlock(pos,old,2);
            if(!world.getBlockState(pos).equals(old)) throw new IllegalStateException("Restoration did not restore "+pos);
        } catch(RuntimeException|Error failure) {throw new IllegalStateException("Could not restore rejected G11e scrub at "+pos,failure);}
    }
    private static BlockState choose(String habitat,boolean lower,RandomSource random) {
        int n=random.nextInt(8);
        if(lower) return switch(habitat) {
            case "ash_caverns" -> (n<4?NetherScrub.ASH_THORN_SHRUB:n<6?NetherScrub.ASH_STAR_FLOWER:NetherScrub.WEATHERED_ROOT_REMAINS).get().defaultBlockState();
            case "rootbound_caves" -> root(random);
            case "sulfur_rifts" -> NetherScrub.CINDER_SCRUB.get().defaultBlockState();
            default -> null;
        };
        return switch(habitat) {
            case "ashen_meadow" -> n<4?NetherScrub.ASH_THORN_SHRUB.get().defaultBlockState():n<7?NetherScrub.ASH_STAR_FLOWER.get().defaultBlockState():root(random);
            case "obsidian_tables" -> NetherScrub.ASH_THORN_SHRUB.get().defaultBlockState();
            case "cinder_hills" -> NetherScrub.CINDER_SCRUB.get().defaultBlockState();
            case "duskroot_woodland" -> n<6?root(random):NetherScrub.ASH_STAR_FLOWER.get().defaultBlockState();
            case "soullight_hollows" -> NetherScrub.ASH_STAR_FLOWER.get().defaultBlockState();
            default -> null;
        };
    }
    private static BlockState root(RandomSource random) {return NetherScrub.WEATHERED_ROOT_REMAINS.get().defaultBlockState().setValue(WeatheredRootBlock.FACING,Direction.from2DDataValue(random.nextInt(4)));}
    private static BlockState chooseTransition(String habitat,boolean lower,NetherHabitatTransitions.Site site,RandomSource random) {
        int n=random.nextInt(8);
        if(lower) return switch(habitat) {
            case "ash_caverns" -> (n<6?NetherScrub.ASH_STAR_FLOWER:NetherScrub.ASH_THORN_SHRUB).get().defaultBlockState();
            case "rootbound_caves" -> root(random);
            case "sulfur_rifts" -> NetherScrub.CINDER_SCRUB.get().defaultBlockState();
            default -> null;
        };
        return switch(habitat) {
            case "ashen_meadow" -> site.woodlandNeighbors()>0&&n<site.woodlandNeighbors()?root(random)
                    :(n<3?NetherScrub.ASH_THORN_SHRUB:NetherScrub.ASH_STAR_FLOWER).get().defaultBlockState();
            case "duskroot_woodland" -> n<Math.max(2,6-site.meadowNeighbors())?root(random):NetherScrub.ASH_STAR_FLOWER.get().defaultBlockState();
            case "obsidian_tables" -> NetherScrub.ASH_THORN_SHRUB.get().defaultBlockState();
            case "cinder_hills" -> NetherScrub.CINDER_SCRUB.get().defaultBlockState();
            case "soullight_hollows" -> NetherScrub.ASH_STAR_FLOWER.get().defaultBlockState();
            default -> null;
        };
    }
    private static boolean soil(BlockState s) {return s.is(NetherTerrainBlocks.ASH_SOIL.get())||s.is(NetherTerrainBlocks.ASHEN_TURF.get())||s.is(NetherTerrainBlocks.PACKED_ASH.get())||s.is(NetherTerrainBlocks.SOUL_SILT.get());}
    private static boolean emptySite(WorldGenLevel world,BlockPos pos) {
        if(!height(pos))return false;
        var s=world.getBlockState(pos);
        return (s.isAir()||s.is(NetherGroundcover.THIN_ASH_LAYER.get()))&&s.getFluidState().isEmpty()&&GroundcoverBlock.naturalHost(world.getBlockState(pos.below()));
    }
    private static BlockPos surface(WorldGenLevel world,int x,int z,boolean lower,RandomSource random) {
        if(!lower) {for(int y=254;y>=128;y--){var p=new BlockPos(x,y,z);if(emptySite(world,p))return p;if(!world.getBlockState(p).isAir())return null;}return null;}
        BlockPos chosen=null;int found=0;
        for(int y=8;y<=122;y++){var p=new BlockPos(x,y,z);if(emptySite(world,p)&&random.nextInt(++found)==0)chosen=p;}return chosen;
    }
    private static BlockPos nearby(WorldGenLevel world,BlockPos p,boolean lower) {
        for(int dy:new int[]{0,-1,1}) {var at=p.offset(0,dy,0);if((at.getY()<128)==lower&&emptySite(world,at))return at;}return null;
    }
    private static boolean owned(BlockPos p,ChunkPos c){return (p.getX()>>4)==c.x&&(p.getZ()>>4)==c.z;}
    private static boolean height(BlockPos p){return p.getY()>=8&&p.getY()<=254&&(p.getY()<123||p.getY()>=128);}
    private static String biome(WorldGenLevel world,BlockPos p){return world.getBiome(p).unwrapKey().map(k->{var id=k.location();String prefix=id.getPath().startsWith(NetherHabitatTransitions.PREFIX)?NetherHabitatTransitions.PREFIX:PREFIX;return id.getNamespace().equals("forbidden_hex")&&id.getPath().startsWith(prefix)?id.getPath().substring(prefix.length()):"";}).orElse("");}
}
