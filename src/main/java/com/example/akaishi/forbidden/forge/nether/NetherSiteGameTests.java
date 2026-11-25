package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class NetherSiteGameTests {
    private NetherSiteGameTests() { }

    static NoiseBasedChunkGenerator generator(GameTestHelper helper) throws Exception {
        return (NoiseBasedChunkGenerator) NetherPrototypeGameTests.preset(helper,
                new ResourceLocation("forbidden_hex", "worldgen/world_preset/dual_layer_nether_g08_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g08CodecVersionRawChannelAndStrictProfiles(GameTestHelper helper) throws Exception {
        var gen = generator(helper);
        var ops = RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess());
        var json = ChunkGenerator.CODEC.encodeStart(ops, gen).getOrThrow(false, message -> { });
        var copy = (NoiseBasedChunkGenerator) ChunkGenerator.CODEC.parse(ops, json).getOrThrow(false, message -> { });
        helper.assertTrue(copy.stable(NetherWorldgen.G08_SETTINGS) && copy.getBiomeSource() instanceof PlannedNetherBiomeSource
                && NetherWorldgen.isLayered(copy) && copy.getBiomeSource().possibleBiomes().size() == 13, "G08 version/source codec lost");
        var old = NetherEcologyGameTests.generator(helper);
        helper.assertTrue(!NetherWorldgen.isLayered(new NoiseBasedChunkGenerator(gen.getBiomeSource(), old.generatorSettings()))
                && !NetherWorldgen.isLayered(new NoiseBasedChunkGenerator(old.getBiomeSource(), gen.generatorSettings())), "G06/G08 cross-pair acquired privileges");
        for (long seed : NetherTerrainGameTests.SEEDS) {
            var state = state(helper, seed); var previous = NetherPrototypeGameTests.random(helper, seed, NetherWorldgen.G06_SETTINGS);
            var planner = NetherPlanningContext.forG08(gen, state); var oldPlanner = NetherPlanningContext.forG06(old, previous);
            for (int r = -2; r <= 2; r++) {
                helper.assertTrue(planner.palace(r, -r).equals(oldPlanner.palace(r, -r)), "G08 basin changed its own raw planning input");
                var p = new DensityFunction.SinglePointContext(r * 1024 + 7, 160, r * -997);
                helper.assertTrue(state.router().depth().compute(p) == previous.router().depth().compute(p), "Raw depth channel changed");
            }
        }
        pass(helper, "codec", "five seeds; raw planning channel and G07 palace decisions unchanged");
    }

    @GameTest(template="brewing_empty", timeoutTicks=600)
    public static void keyedDensityBindingFillArrayAndVisitor(GameTestHelper helper) throws Exception {
        var gen = generator(helper); int changed = 0;
        for (long seed : NetherTerrainGameTests.SEEDS) {
            var state = state(helper, seed);
            var planner = NetherPlanningContext.forG08(gen, state);
            var field = new PalaceTerrainField(planner);
            var node = node(helper, state, true);
            var rawNode = node(helper, state, false);
            boolean unboundRejected = false;
            try { rawNode.compute(new DensityFunction.SinglePointContext(0, 160, 0)); } catch (IllegalStateException expected) { unboundRejected = true; }
            helper.assertTrue(unboundRejected, "Unbound NoiseHolder silently returned zero");
            var bound = rawNode.mapAll(new DensityFunction.Visitor() {
                @Override public DensityFunction apply(DensityFunction value) { return value; }
                @Override public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder holder) {
                    return new DensityFunction.NoiseHolder(holder.noiseData(), state.getOrCreateNoise(holder.noiseData().unwrapKey().orElseThrow()));
                }
            });
            var plan = planner.palace(0, 0); int x = (int) plan.core().minX() + 256, z = (int) plan.core().minZ() + 256;
            var values = new double[24];
            DensityFunction.ContextProvider contexts = new DensityFunction.ContextProvider() {
                @Override public DensityFunction.FunctionContext forIndex(int index) {
                    return new DensityFunction.SinglePointContext(x + (index % 3) * 4, index * 10, z);
                }
                @Override public void fillAllDirectly(double[] output, DensityFunction function) {
                    for (int i = 0; i < output.length; i++) output[i] = function.compute(forIndex(i));
                }
            };
            node.fillArray(values, contexts);
            for (int i = 0; i < values.length; i++) {
                var p = contexts.forIndex(i); double raw = state.router().depth().compute(p);
                double expected = field.height(p.blockX(), p.blockZ(), raw);
                helper.assertTrue(values[i] == expected && bound.compute(p) == expected, "Density/planning/visitor/fillArray diverged");
                if (expected < raw) changed++;
            }
        }
        helper.assertTrue(changed > 0, "Bound G08 height never formed a basin");
        boolean inlineRejected = false;
        try {
            var direct = new DensityFunction.NoiseHolder(Holder.direct(new net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters(-2, 1)), null);
            new PalaceBasinHeight(net.minecraft.world.level.levelgen.DensityFunctions.constant(150), direct, direct, direct);
        } catch (RuntimeException expected) { inlineRejected = true; }
        helper.assertTrue(inlineRejected, "Inline planning noise accepted without a keyed seed contract");
        pass(helper, "binding", "five seeds; direct/visitor/array exact; changed=" + changed);
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void basinBoundariesNoRaiseAndBoundedConcurrentCache(GameTestHelper helper) {
        var planner = new NetherLandmarkPlanner((x,z)->.2,(x,z)->.3,(x,z)->.4,(x,z)->.5,(x,z)->184);
        var field = new PalaceTerrainField(planner);
        var plan = planner.palace(0, 0); int x = (int) plan.core().minX(), z = (int) plan.core().minZ() + 256; // one palace per world
        helper.assertTrue(field.height(x + 256, z, 184) == 168 && field.height(x + 256, z, 140) == 140, "Basin raised terrain or exceeded16 cut");
        for (int d : new int[]{-132,-129,-128,-127,-124,-64,-1,0,1,4}) {
            double weight = PalaceTerrainField.weight(plan.core(), x + d, z);
            double height = field.height(x + d, z, 184);
            helper.assertTrue(weight >= 0 && weight <= 1 && height >= 168 && height <= 184, "Invalid boundary weight/height");
            if (d <= -128) helper.assertTrue(weight == 0 && height == 184, "Basin leaked outside its aligned transition");
        }
        List<CompletableFuture<Double>> work = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            // Non-origin regions are rejected (one palace per world): they still fill/evict the cache but carve nothing.
            var p = planner.palace(i - 16, 2); int px = (int) p.core().minX() + 256, pz = (int) p.core().minZ() + 256;
            work.add(CompletableFuture.supplyAsync(() -> field.height(px, pz, 184)));
        }
        for (var future : work) helper.assertTrue(future.join() == 184, "Rejected region carved a basin under concurrent cache churn");
        helper.assertTrue(field.height(x + 256, z, 184) == 168, "Cold/hot cache changed result after eviction");
        pass(helper, "basin", "maxCut16 noRaise min140 aligned transition128; concurrent32");
    }

    @GameTest(template="brewing_empty", timeoutTicks=1600)
    public static void baseColumnMatchesNoiseFillSurfaceGuardsAndOutsideG06(GameTestHelper helper) throws Exception {
        var gen = generator(helper); var state = state(helper, NetherTerrainGameTests.SEED);
        var old = NetherEcologyGameTests.generator(helper);
        var previous = NetherPrototypeGameTests.random(helper, NetherTerrainGameTests.SEED, NetherWorldgen.G06_SETTINGS);
        var planner = NetherPlanningContext.forG08(gen, state); var plan = planner.palace(0,0);
        int x = (int) plan.core().minX(), z = (int) plan.core().minZ();
        var negative = planner.palace(-1,-1);
        List<ChunkPos> sites = List.of(new ChunkPos((x+256)>>4,(z+256)>>4),new ChunkPos((x-64)>>4,(z+256)>>4),
                new ChunkPos((x-256)>>4,(z+256)>>4),new ChunkPos((x+640)>>4,(z+256)>>4),
                new ChunkPos((x+1024)>>4,(z+1024)>>4),new ChunkPos(((int)negative.core().minX()+256)>>4,((int)negative.core().minZ()+256)>>4));
        int columns = 0;
        for (var site : sites) {
            var chunk = NetherPrototypeGameTests.fill(helper, gen, state, site);
            for (int lx : new int[]{0,3,8,15}) for (int lz : new int[]{0,3,8,15}) {
                int px=site.getMinBlockX()+lx,pz=site.getMinBlockZ()+lz;
                var column=gen.getBaseColumn(px,pz,NetherTerrainGameTests.HEIGHT,state);
                var oldColumn=old.getBaseColumn(px,pz,NetherTerrainGameTests.HEIGHT,previous);
                int top=0;
                for(int y=0;y<256;y++) {
                    var block=column.getBlock(y);
                    helper.assertTrue(block.equals(chunk.getBlockState(new BlockPos(px,y,pz))),"BaseColumn differs from actual NOISE fill");
                    if(!block.isAir())top=y+1;
                    if(y<128)helper.assertTrue(block.equals(oldColumn.getBlock(y)),"G08 changed lower density");
                    if(y>=128)helper.assertTrue(block.getFluidState().isEmpty(),"G08 introduced upper fluid");
                    if(site.equals(sites.get(2))||site.equals(sites.get(4)))helper.assertTrue(block.equals(oldColumn.getBlock(y)),"G08 changed terrain outside basin");
                }
                helper.assertTrue(top==gen.getBaseHeight(px,pz,Heightmap.Types.WORLD_SURFACE_WG,NetherTerrainGameTests.HEIGHT,state),"BaseHeight is not top solid/fluid+1");
                helper.assertTrue(top>=135 && column.getBlock(255).isAir(),"Structure-off basin breached the inherited shallow-cave floor or added a ceiling");
                columns++;
            }
            NetherPrototypeGameTests.surface(helper,gen,state,chunk);
            for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++) {
                int px=site.getMinBlockX()+lx,pz=site.getMinBlockZ()+lz;
                helper.assertTrue(chunk.getBlockState(new BlockPos(px,127,pz)).is(Blocks.BEDROCK),"G08 divider opened before structures");
                for(int y=128;y<135;y++)helper.assertTrue(!chunk.getBlockState(new BlockPos(px,y,pz)).isAir(),"G08 shallow basin breached deep floor");
            }
        }
        pass(helper,"noise","chunks="+sites.size()+" exactColumns="+columns+" surfacedGuardColumns="+(sites.size()*256));
    }

    @GameTest(template="brewing_empty", timeoutTicks=300)
    public static void siteSurveySyntheticChamberConnectorAndFluidFailures(GameTestHelper helper) {
        var direct = candidate(0);
        var survey = new NetherSiteSampler((x,z)->syntheticColumn(x,z,0,100,false)).passage(direct);
        helper.assertTrue(survey.status()==NetherSiteSampler.Status.GEOMETRY_CANDIDATE && survey.lowerFeet()==100 && survey.upperFeet()==149,"Direct chamber feet contract incorrect");
        var fallback = new NetherSiteSampler((x,z)->syntheticColumn(x,z,0,80,false)).passage(direct);
        helper.assertTrue(fallback.status()==NetherSiteSampler.Status.GEOMETRY_CANDIDATE&&fallback.lowerFeet()==80,"72..94 fallback missed");
        var connector = candidate(32);
        var at32=new NetherSiteSampler((x,z)->syntheticColumn(x,z,32,100,false)).passage(connector);
        var at33=new NetherSiteSampler((x,z)->syntheticColumn(x,z,33,100,false)).passage(connector);
        helper.assertTrue(at32.status()==NetherSiteSampler.Status.GEOMETRY_CANDIDATE&&at32.horizontalDistance()==32
                && at33.status()!=NetherSiteSampler.Status.GEOMETRY_CANDIDATE,"32/33 actual connector boundary changed");
        var fluid=new NetherSiteSampler((x,z)->syntheticColumn(x,z,32,100,true)).passage(connector);
        helper.assertTrue(fluid.status()==NetherSiteSampler.Status.FLUID_ON_ROUTE,"Fluid on planned excavation route was ignored");
        helper.assertTrue(at32.sampledColumns()<=NetherSiteSampler.MAX_COLUMNS,"Sampler exceeded its column budget");
        pass(helper,"surveySynthetic","upper149 lower100/fallback80; connection32 accepted33 refused; fluid rejected");
    }

    @GameTest(template="brewing_empty", timeoutTicks=2400)
    public static void realTerrainSurveysAreBoundedPredictionsNotStructures(GameTestHelper helper) throws Exception {
        var gen=generator(helper);var state=state(helper,NetherTerrainGameTests.SEED);
        var planner=NetherPlanningContext.forG08(gen,state);
        var sampler=NetherSiteSampler.forG08(gen,state,NetherTerrainGameTests.HEIGHT);
        int checked=0,found=0;
        for(int[] region:new int[][]{{0,0},{-1,0},{0,-1},{1,0}}) {
            for(var candidate:planner.passages(region[0],region[1])) {
                var survey=sampler.passage(candidate);checked++;
                helper.assertTrue(survey.sampledColumns()<=512,"Real survey exceeded bounded budget");
                if(survey.status()==NetherSiteSampler.Status.GEOMETRY_CANDIDATE) {
                    helper.assertTrue(survey.lowerFeet()>=72&&survey.lowerFeet()<=118&&survey.upperFeet()>=140
                            &&survey.horizontalDistance()<=candidate.horizontalBudget(),"Survey returned impossible egress/chamber");
                    org.slf4j.LoggerFactory.getLogger(NetherSiteGameTests.class).info("G08_SITE {}",survey);found++;
                }
                if(found>=4)break;
            }
            if(found>=4)break;
        }
        helper.assertTrue(found>0,"No real terrain geometry candidate in bounded64-site sample");
        pass(helper,"surveyReal","checked="+checked+" geometryCandidates="+found+" noBlockWrites noReachabilityClaim");
    }

    static RandomState state(GameTestHelper helper,long seed){return NetherPrototypeGameTests.random(helper,seed,NetherWorldgen.G08_SETTINGS);}
    private static PalaceBasinHeight node(GameTestHelper helper,RandomState state,boolean bound){
        var registry=helper.getLevel().registryAccess().registryOrThrow(Registries.NOISE);
        return new PalaceBasinHeight(state.router().depth(),new DensityFunction.NoiseHolder(registry.getHolderOrThrow(NetherPlanningContext.PALACE_X),bound?state.getOrCreateNoise(NetherPlanningContext.PALACE_X):null),
                new DensityFunction.NoiseHolder(registry.getHolderOrThrow(NetherPlanningContext.PALACE_Z),bound?state.getOrCreateNoise(NetherPlanningContext.PALACE_Z):null),
                new DensityFunction.NoiseHolder(registry.getHolderOrThrow(NetherPlanningContext.PALACE_ROTATION),bound?state.getOrCreateNoise(NetherPlanningContext.PALACE_ROTATION):null));
    }
    private static NetherLandmarkPlanner.PassageCandidate candidate(int budget){return new NetherLandmarkPlanner.PassageCandidate(0,0,budget==0?0:8,0,0,
            budget==0?NetherLandmarkPlanner.PassageMode.DIRECT:NetherLandmarkPlanner.PassageMode.CONNECTOR,budget,NetherLandmarkPlanner.Status.PENDING_TERRAIN,"",150);}
    private static NoiseColumn syntheticColumn(int x,int z,int roomX,int feet,boolean fluid){
        BlockState[] blocks=new BlockState[256];Arrays.fill(blocks,Blocks.AIR.defaultBlockState());
        for(int y=0;y<=148;y++)blocks[y]=Blocks.NETHERRACK.defaultBlockState();
        if(Math.abs(x-roomX)<=1&&Math.abs(z)<=1)for(int y=feet;y<feet+4;y++)blocks[y]=Blocks.AIR.defaultBlockState();
        if(fluid&&x==16&&Math.abs(z)<=1)blocks[101]=Blocks.LAVA.defaultBlockState();
        return new NoiseColumn(0,blocks);
    }
    private static void pass(GameTestHelper helper,String check,String details){org.slf4j.LoggerFactory.getLogger(NetherSiteGameTests.class).info("G08_CHECK_PASS {} {}",check,details);helper.succeed();}
}
