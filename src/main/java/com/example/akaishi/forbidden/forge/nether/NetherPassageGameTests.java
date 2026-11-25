package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.List;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class NetherPassageGameTests {
    private NetherPassageGameTests() { }
    static NoiseBasedChunkGenerator generator(GameTestHelper h)throws Exception {
        return (NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("forbidden_hex","worldgen/world_preset/dual_layer_nether_g09_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }
    static T1PassageStructure structure(GameTestHelper h){return (T1PassageStructure)h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).get(new ResourceLocation("forbidden_hex","t1_passage_g09"));}
    static Structure.GenerationContext context(GameTestHelper h,NoiseBasedChunkGenerator gen,RandomState state,ChunkPos cp,boolean valid){
        return new Structure.GenerationContext(h.getLevel().registryAccess(),gen,gen.getBiomeSource(),state,h.getLevel().getStructureManager(),20261112L,cp,
                LevelHeightAccessor.create(0,256),valid?structure(h).biomes()::contains:b->false);
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g09RegistryDispatchAndOldProfiles(GameTestHelper h)throws Exception {
        var gen=generator(h);var ops=RegistryOps.create(JsonOps.INSTANCE,h.getLevel().registryAccess());
        var encoded=ChunkGenerator.CODEC.encodeStart(ops,gen).getOrThrow(false,m->{});
        var copy=(NoiseBasedChunkGenerator)ChunkGenerator.CODEC.parse(ops,encoded).getOrThrow(false,m->{});
        h.assertTrue(copy.stable(NetherWorldgen.G09_SETTINGS)&&NetherWorldgen.isLayered(copy),"G09 generator codec");
        var s=structure(h);var sj=Structure.DIRECT_CODEC.encodeStart(ops,s).getOrThrow(false,m->{});
        h.assertTrue(Structure.DIRECT_CODEC.parse(ops,sj).getOrThrow(false,m->{}) instanceof T1PassageStructure,"Structure codec");
        var set=h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(new ResourceLocation("forbidden_hex","t1_passage_g09"));
        var pj=StructurePlacement.CODEC.encodeStart(ops,set.placement()).getOrThrow(false,m->{});
        h.assertTrue(StructurePlacement.CODEC.parse(ops,pj).getOrThrow(false,m->{}) instanceof T1PassagePlacement,"Placement dispatch");
        var old=NetherSiteGameTests.generator(h);var oldState=NetherPrototypeGameTests.random(h,20261112L,NetherWorldgen.G08_SETTINGS);
        var oldContext=new Structure.GenerationContext(h.getLevel().registryAccess(),old,old.getBiomeSource(),oldState,h.getLevel().getStructureManager(),20261112L,new ChunkPos(0,0),LevelHeightAccessor.create(0,256),b->true);
        h.assertTrue(s.findValidGenerationPoint(oldContext).isEmpty(),"Old G08 acquired T1 openings");
        pass(h,"codec","G09 generator/structure/placement dispatch; old G08 refuses structure");
    }
    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g09LayoutThreeWideClearanceAndBoundary(GameTestHelper h){
        int checked=0;
        for(int lower:new int[]{72,95,118})for(int upper:new int[]{140,147,153,159,184})for(int sign:new int[]{-1,1}){
            var plan=new T1PassageLayout.Plan(-24,40,lower,upper,sign,32);var layout=new T1PassageLayout(plan);
            BlockPos previous=null;
            for(var step:layout.route()){
                var pos=step.feet();var floor=layout.blocks().get(pos.below());
                h.assertTrue(floor!=null&&!floor.isAir(),"Missing route support at "+pos);
                if(step.ascent()!=null)h.assertTrue(floor.getBlock() instanceof StairBlock&&floor.getValue(StairBlock.FACING)==step.ascent(),"Stair slope lost "+pos);
                for(int width=-1;width<=1;width++) {
                    var support=step.travel().getAxis()==Direction.Axis.X?pos.offset(0,-1,width):pos.offset(width,-1,0);
                    var block=layout.blocks().get(support);
                    h.assertTrue(block!=null&&!block.isAir(),"Missing lateral support "+support);
                    if(step.ascent()!=null)h.assertTrue(block.getBlock() instanceof StairBlock&&block.getValue(StairBlock.FACING)==step.ascent(),"Lateral stair lost "+support);
                }
                for(int width=-1;width<=1;width++)for(int y=0;y<3;y++){
                    var p=step.travel().getAxis()==Direction.Axis.X?pos.offset(0,y,width):pos.offset(width,y,0);
                    h.assertTrue(layout.blocks().get(p)!=null&&layout.blocks().get(p).isAir(),"Three-wide headroom obstructed at "+p);
                }
                if(previous!=null)h.assertTrue(pos.distManhattan(previous)<=2&&Math.abs(pos.getY()-previous.getY())<=1,"Disconnected route");
                previous=pos;
            }
            h.assertTrue(layout.route().get(0).feet().equals(plan.lowerExit())&&layout.route().get(layout.route().size()-1).feet().equals(plan.upperExit()),"Wrong endpoints");
            for(var pos:layout.blocks().keySet())h.assertTrue(Math.abs((pos.getX()>>4)-(plan.x()>>4))<=8&&Math.abs((pos.getZ()>>4)-(plan.z()>>4))<=8,"Outside structure references range");
            checked++;
        }
        pass(h,"layout","30 height/sign layouts, support/three-wide clearance/stair slope/reference bounds");
    }
    private static NetherLandmarkPlanner syntheticPlanner(){return new NetherLandmarkPlanner((x,z)->0,(x,z)->0,(x,z)->0,(x,z)->0,(x,z)->Double.NaN);}
    private static NetherLandmarkPlanner.PassageCandidate candidate(){return new NetherLandmarkPlanner.PassageCandidate(0,0,0,8,8,NetherLandmarkPlanner.PassageMode.DIRECT,0,NetherLandmarkPlanner.Status.PENDING_TERRAIN,"",150);}
    private static NoiseColumn column(int x,int z,boolean edgeLava){
        BlockState[] states=new BlockState[256];java.util.Arrays.fill(states,Blocks.NETHERRACK.defaultBlockState());
        for(int y=100;y<=110;y++)states[y]=Blocks.AIR.defaultBlockState();for(int y=150;y<256;y++)states[y]=Blocks.AIR.defaultBlockState();
        if(edgeLava&&x==15&&z==8)states[120]=Blocks.LAVA.defaultBlockState();
        return new NoiseColumn(0,states);
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g09FullFootprintRejectsOuterLava(GameTestHelper h){
        var accepted=T1PassageSurvey.survey(candidate(),(x,z)->column(x,z,false),syntheticPlanner());
        h.assertTrue(accepted.status()==T1PassageSurvey.Status.ACCEPTED&&accepted.columns()<=512,"Dry synthetic shaft refused: "+accepted);
        var refused=T1PassageSurvey.survey(candidate(),(x,z)->column(x,z,true),syntheticPlanner());
        h.assertTrue(refused.status()==T1PassageSurvey.Status.FULL_FOOTPRINT_FLUID,"Lava outside old 3x3 not caught: "+refused);
        pass(h,"footprint","full mask plus adjacent fluid shell; 3x3-external lava refused; columns="+accepted.columns());
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g09PieceNbtAndChunkOrder(GameTestHelper h){
        var plan=new T1PassageLayout.Plan(-24,-40,80,153,-1,32);var piece=new T1PassagePiece(plan);
        var serialization=StructurePieceSerializationContext.fromLevel(h.getLevel());
        var restored=new T1PassagePiece(serialization,piece.createTag(serialization));
        h.assertTrue(restored.plan().equals(plan)&&restored.getBoundingBox().equals(piece.getBoundingBox()),"Piece state lost");
        var layout=new T1PassageLayout(plan);var forward=new HashMap<BlockPos,BlockState>();var reverse=new HashMap<BlockPos,BlockState>();
        var chunks=layout.blocks().keySet().stream().map(ChunkPos::new).distinct().sorted(java.util.Comparator.comparingLong(ChunkPos::toLong)).toList();
        for(var cp:chunks)layout.blocks().forEach((p,s)->{if(new ChunkPos(p).equals(cp))forward.put(p,s);});
        for(int i=chunks.size()-1;i>=0;i--){var cp=chunks.get(i);layout.blocks().forEach((p,s)->{if(new ChunkPos(p).equals(cp))reverse.put(p,s);});}
        h.assertTrue(forward.equals(reverse)&&forward.equals(layout.blocks()),"Chunk order changed block program");
        pass(h,"piece","NBT exact and chunk clipping forward/reverse identical chunks="+chunks.size());
    }
    @GameTest(template="brewing_empty",timeoutTicks=2400)
    public static void g09RealWinnerAndBiomeCacheIsolation(GameTestHelper h)throws Exception {
        var gen=generator(h);var state=NetherPrototypeGameTests.random(h,20261112L,NetherWorldgen.G09_SETTINGS);var s=structure(h);
        T1PassageStructure.Selection found=null;ChunkPos region=null;var attempts=new java.util.ArrayList<String>();
        for(int[] r:new int[][]{{0,0},{-1,0},{0,-1},{1,0},{-1,-1},{1,1},{-1,1},{1,-1},{0,1}}){
            var cp=new ChunkPos(r[0]*96,r[1]*96);var result=s.selection(context(h,gen,state,cp,true));
            if(result.plan()!=null){found=result;region=cp;break;}attempts.add(r[0]+","+r[1]+":"+result.rejected());
        }
        h.assertTrue(found!=null,"No legal full-footprint shaft in 9 regions: "+attempts);
        var plan=found.plan();var planner=NetherPlanningContext.forG09(gen,state);
        var candidates=planner.passages(Math.floorDiv(region.x,96),Math.floorDiv(region.z,96));
        long computations=s.surveyComputations();
        for(int i=candidates.size()-1;i>=0;i--){var c=candidates.get(i);var cp=new ChunkPos((int)c.x()>>4,(int)c.z()>>4);
            h.assertTrue(s.selection(context(h,gen,state,cp,true)).plan().equals(plan),"Reverse chunk query changed winner");}
        h.assertTrue(s.surveyComputations()==computations,"Warm region repeated full surveys");
        h.assertTrue(s.selection(context(h,gen,state,region,false)).plan()==null,"Cached terrain bypassed invalid biome predicate");
        var valid=context(h,gen,state,region,true);boolean refusedHeight=false;
        try{s.selection(new Structure.GenerationContext(valid.registryAccess(),gen,gen.getBiomeSource(),state,valid.structureTemplateManager(),valid.seed(),region,LevelHeightAccessor.create(-64,384),valid.validBiome()));}
        catch(IllegalArgumentException expected){refusedHeight=true;}
        h.assertTrue(refusedHeight,"Wrong height accessor entered the cache");
        long beforeClear=s.surveyComputations();s.clearSurveyCache();
        h.assertTrue(s.selection(valid).plan().equals(plan)&&s.surveyComputations()>beforeClear,"Cache clear failed to invalidate and recompute");
        pass(h,"selection","winner="+found.ordinal()+" surveyed="+found.surveyed()+" columns="+found.sampledColumns()+" coldNanos="+found.surveyNanos()+" plan="+plan);
    }
    private static void pass(GameTestHelper h,String name,String details){org.slf4j.LoggerFactory.getLogger(NetherPassageGameTests.class).info("G09_CHECK_PASS {} {}",name,details);h.succeed();}
}
