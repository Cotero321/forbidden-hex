package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.HashMap;
import java.util.Map;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherPalaceGameTests {
    private NetherPalaceGameTests() { }
    static NoiseBasedChunkGenerator generator(GameTestHelper h)throws Exception {
        return (NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("forbidden_hex","worldgen/world_preset/dual_layer_nether_g10_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }
    static PalacePartitionStructure structure(GameTestHelper h){return (PalacePartitionStructure)h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).get(new ResourceLocation("forbidden_hex","palace_partition_g10"));}
    static Structure.GenerationContext context(GameTestHelper h,NoiseBasedChunkGenerator gen,RandomState state,ChunkPos cp,java.util.function.Predicate<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> valid){
        return context(h,gen,state,cp,valid,20261112L);
    }
    static Structure.GenerationContext context(GameTestHelper h,NoiseBasedChunkGenerator gen,RandomState state,ChunkPos cp,java.util.function.Predicate<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> valid,long seed){
        return new Structure.GenerationContext(h.getLevel().registryAccess(),gen,gen.getBiomeSource(),state,h.getLevel().getStructureManager(),seed,cp,LevelHeightAccessor.create(0,256),valid);
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g10CodecPlacementAndLegacy(GameTestHelper h)throws Exception {
        var gen=generator(h);var ops=RegistryOps.create(JsonOps.INSTANCE,h.getLevel().registryAccess());
        var copy=(NoiseBasedChunkGenerator)ChunkGenerator.CODEC.parse(ops,ChunkGenerator.CODEC.encodeStart(ops,gen).getOrThrow(false,m->{})).getOrThrow(false,m->{});
        h.assertTrue(copy.stable(NetherWorldgen.G10_SETTINGS)&&NetherWorldgen.isLayered(copy),"G10 generator codec");
        var s=structure(h);h.assertTrue(Structure.DIRECT_CODEC.parse(ops,Structure.DIRECT_CODEC.encodeStart(ops,s).getOrThrow(false,m->{})).getOrThrow(false,m->{}) instanceof PalacePartitionStructure,"G10 structure codec");
        var placement=(RandomSpreadStructurePlacement)h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(new ResourceLocation("forbidden_hex","palace_partition_g10")).placement();
        h.assertTrue(placement.spacing()==8&&placement.separation()==7,"G10 placement lattice changed");
        for(int z=-32;z<=32;z+=8)for(int x=-32;x<=32;x+=8)h.assertTrue(placement.getPotentialStructureChunk(20261112L,x,z).equals(new ChunkPos(x,z)),"Fixed slot jittered");
        var old=NetherPassageGameTests.generator(h);var oldState=NetherPrototypeGameTests.random(h,20261112L,NetherWorldgen.G09_SETTINGS);
        h.assertTrue(s.findValidGenerationPoint(context(h,old,oldState,new ChunkPos(0,0),b->true)).isEmpty(),"Old G09 acquired palace");
        var state=NetherPrototypeGameTests.random(h,20261112L,NetherWorldgen.G10_SETTINGS);
        var t1=NetherPassageGameTests.structure(h);var result=t1.selection(context(h,gen,state,new ChunkPos(-96,0),t1.biomes()::contains));
        var oldResult=t1.selection(context(h,old,oldState,new ChunkPos(-96,0),t1.biomes()::contains));
        h.assertTrue(result.plan()!=null&&result.plan().equals(oldResult.plan()),"G10 lost/changed G09 T1 winner");
        pass(h,"codec","G10 codec/fixed8-7 placement/oldG09 guard/T1 same winner");
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g10SixteenStartsAndSharedBiome(GameTestHelper h)throws Exception {
        var gen=generator(h);var s=structure(h);int count=0;
        for(long seed:new long[]{20261112L,-771901L,0L,8675309L,-9223372036854775791L}){
            var state=NetherPrototypeGameTests.random(h,seed,NetherWorldgen.G10_SETTINGS);var planner=NetherPlanningContext.forG10(gen,state);
            for(int[] region:new int[][]{{0,0}}){ // 2026-11-24: one palace per world
                var palace=planner.palace(region[0],region[1]);var center=new BlockPos((int)palace.core().minX()+256,152,(int)palace.core().minZ()+256);
                h.assertTrue(palace.status()==NetherLandmarkPlanner.Status.PENDING_TERRAIN&&palace.partitions().size()==16,"Five-seed test has incomplete palace plan");
                var biome=gen.getBiomeSource().getNoiseBiome(center.getX()>>2,38,center.getZ()>>2,state.sampler());
                for(var part:palace.partitions()){
                    var cp=new ChunkPos(part.startX() >> 4,part.startZ() >> 4);
                    var stub=s.findValidGenerationPoint(context(h,gen,state,cp,b->b.equals(biome),seed)).orElseThrow();
                    h.assertTrue(stub.position().equals(center),"Per-part biome fallback split shared acceptance");
                    h.assertTrue(s.findValidGenerationPoint(context(h,gen,state,cp,b->false,seed)).isEmpty(),"Invalid shared biome accepted");
                    var piece=stub.getPiecesBuilder().build().pieces().get(0);h.assertTrue(piece instanceof PalacePartitionPiece&&piece.getBoundingBox().equals(new PalacePrototypeLayout.Plan((int)palace.core().minX(),(int)palace.core().minZ(),palace.quarterTurns(),part.gridX(),part.gridZ()).box()),"Wrong owner box");
                    h.assertTrue(Math.abs((piece.getBoundingBox().maxX()>>4)-cp.x)<=7&&Math.abs((piece.getBoundingBox().maxZ()>>4)-cp.z)<=7&&Math.abs((piece.getBoundingBox().minX()>>4)-cp.x)<=7&&Math.abs((piece.getBoundingBox().minZ()>>4)-cp.z)<=7,"Beyond reference radius");count++;
                }
                var first=palace.partitions().get(0);var outside=new ChunkPos((first.startX()>>4)-8,first.startZ()>>4);
                h.assertTrue(s.findValidGenerationPoint(context(h,gen,state,outside,b->true,seed)).isEmpty(),"Non-palace lattice slot accepted");
            }
        }
        h.assertTrue(count==80,"Expected80 actual partition stubs (5 seeds x 1 palace x 16)");
        pass(h,"starts","five seeds / positive-negative regions / shared-center all16-or-none count="+count);
    }
    public static PalacePrototypeLayout owner(int coreX,int coreZ,int turns,BlockPos p){
        return new PalacePrototypeLayout(new PalacePrototypeLayout.Plan(coreX,coreZ,turns,Math.floorDiv(p.getX()-coreX,128),Math.floorDiv(p.getZ()-coreZ,128)));
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g10WholeRotationMarkersAndRoutes(GameTestHelper h){
        int checked=0;
        for(int turns=0;turns<4;turns++){
            var transform=new PalacePrototypeLayout.Plan(-1024,-512,turns,0,0);
            for(int gz=0;gz<4;gz++)for(int gx=0;gx<4;gx++)for(int bit=0;bit<4;bit++){
                int index=gx+gz*4;var pos=transform.world(gx*128+64-3+bit*2,159,gz*128+56);
                h.assertTrue(owner(-1024,-512,turns,pos).stateAt(pos.getX(),159,pos.getZ()).is((index&(1<<bit))!=0?Blocks.GOLD_BLOCK:Blocks.RED_NETHER_BRICKS),"Asymmetric whole-palace marker rotation failed");
                int[] inverse=transform.source(pos.getX(),pos.getZ());h.assertTrue(inverse[0]==gx*128+61+bit*2&&inverse[1]==gz*128+56,"Rotation inverse mismatch");
            }
            for(int line:new int[]{8,64,192,256,320,448,503})for(int i=8;i<=503;i++)for(boolean horizontal:new boolean[]{true,false}){
                var pos=transform.world(horizontal?i:line,152,horizontal?line:i);var layout=owner(-1024,-512,turns,pos);
                h.assertTrue(layout.stateAt(pos.getX(),151,pos.getZ())!=null&&!layout.stateAt(pos.getX(),151,pos.getZ()).isAir(),"Cross-part route unsupported");
                for(int dy=0;dy<3;dy++)h.assertTrue(layout.stateAt(pos.getX(),152+dy,pos.getZ()).isAir(),"Cross-part route blocked");checked++;
            }
        }
        pass(h,"rotation","four whole rotations / 16 asymmetric four-bit markers / route columns="+checked);
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g10PiecePersistenceAndClipOrder(GameTestHelper h){
        var serial=StructurePieceSerializationContext.fromLevel(h.getLevel());int writes=0;
        for(int turns=0;turns<4;turns++){
            var plans=new java.util.ArrayList<PalacePrototypeLayout.Plan>();for(int z=0;z<4;z++)for(int x=0;x<4;x++)plans.add(new PalacePrototypeLayout.Plan(-512,-1024,turns,x,z));
            for(var p:plans){var piece=new PalacePartitionPiece(p);var tag=piece.createTag(serial);h.assertTrue(new PalacePartitionPiece(serial,tag).plan().equals(p),"NBT Plan changed");tag.putInt("PalaceVersion",999);boolean refused=false;try{new PalacePartitionPiece(serial,tag);}catch(IllegalArgumentException e){refused=true;}h.assertTrue(refused,"Unknown NBT version accepted");}
            for(int[] offset:new int[][]{{120,56},{248,248},{376,440},{504,56}}){
                var cp=new ChunkPos((-512+offset[0])>>4,(-1024+offset[1])>>4);var clip=new BoundingBox(cp.getMinBlockX(),0,cp.getMinBlockZ(),cp.getMaxBlockX(),255,cp.getMaxBlockZ());
                Map<BlockPos,BlockState> forward=new HashMap<>(),reverse=new HashMap<>();
                for(var p:plans)new PalacePrototypeLayout(p).visit(clip,(pos,state)->{h.assertTrue(clip.isInside(pos)&&pos.getY()>=128,"Write outside clip or divider");h.assertTrue(forward.put(pos,state)==null,"Duplicate partition ownership");});
                for(int i=plans.size()-1;i>=0;i--)new PalacePrototypeLayout(plans.get(i)).visit(clip,reverse::put);
                h.assertTrue(forward.equals(reverse),"Partition order changed mask");
                for(int z=clip.minZ();z<=clip.maxZ();z++)for(int x=clip.minX();x<=clip.maxX();x++)for(int y=128;y<=255;y++){
                    var pos=new BlockPos(x,y,z);var expected=owner(-512,-1024,turns,pos).stateAt(x,y,z);h.assertTrue(java.util.Objects.equals(expected,forward.get(pos)),"Clipping lost owned write");}
                writes+=forward.size();
            }
        }
        pass(h,"piece","64 NBT plans / four rotations / exact clipped order-independent writes="+writes);
    }
    private static void pass(GameTestHelper h,String name,String detail){org.slf4j.LoggerFactory.getLogger(NetherPalaceGameTests.class).info("G10_CHECK_PASS {} {}",name,detail);h.succeed();}

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g10PostProcessRefusesEmptyClips(GameTestHelper h){
        var piece=new PalacePartitionPiece(new PalacePrototypeLayout.Plan(0,0,0,0,0));var writes=new java.util.concurrent.atomic.AtomicInteger();
        var level=(net.minecraft.world.level.WorldGenLevel)java.lang.reflect.Proxy.newProxyInstance(NetherPalaceGameTests.class.getClassLoader(),new Class<?>[]{net.minecraft.world.level.WorldGenLevel.class},(proxy,method,args)->{
            if(method.getName().equals("setBlock")){writes.incrementAndGet();return true;}throw new AssertionError("Unexpected world access "+method.getName());
        });
        for(var clip:new BoundingBox[]{new BoundingBox(0,0,0,15,100,15),new BoundingBox(200,128,0,215,255,15),new BoundingBox(0,128,200,15,255,215)})
            piece.postProcess(level,null,null,net.minecraft.util.RandomSource.create(0),clip,new ChunkPos(0,0),BlockPos.ZERO);
        piece.postProcess(level,null,null,net.minecraft.util.RandomSource.create(0),new BoundingBox(0,128,0,127,255,127),new ChunkPos(20,20),BlockPos.ZERO);
        h.assertTrue(writes.get()==0,"Disjoint clip expanded into unauthorized writes");
        piece.postProcess(level,null,null,net.minecraft.util.RandomSource.create(0),new BoundingBox(0,128,0,15,255,15),new ChunkPos(0,0),BlockPos.ZERO);
        h.assertTrue(writes.get()>0,"Positive clip produced no writes");
        pass(h,"empty_clip","four actual postProcess empty intersections refused; positive world-write path exercised");
    }
}
