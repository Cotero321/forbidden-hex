package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.brewing.BrewingPlants;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherPatchGameTests {
    private NetherPatchGameTests() { }
    static NoiseBasedChunkGenerator generator(GameTestHelper h) throws Exception {
        return (NoiseBasedChunkGenerator) NetherPrototypeGameTests.preset(h,
                new ResourceLocation("forbidden_hex", "worldgen/world_preset/dual_layer_nether_g11_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11CodecFeatureOrderAndVersionGuards(GameTestHelper h) throws Exception {
        var gen=generator(h); var ops=RegistryOps.create(JsonOps.INSTANCE,h.getLevel().registryAccess());
        var copy=(NoiseBasedChunkGenerator)ChunkGenerator.CODEC.parse(ops,ChunkGenerator.CODEC.encodeStart(ops,gen)
                .getOrThrow(false,m->{})).getOrThrow(false,m->{});
        h.assertTrue(copy.stable(NetherWorldgen.G11_SETTINGS)&&NetherWorldgen.isLayered(copy)&&LayeredNetherPatchFeature.supports(copy),"G11 codec identity");
        var old=NetherPalaceGameTests.generator(h);
        h.assertTrue(!LayeredNetherPatchFeature.supports(old),"G10 acquired ecology");
        var biomes=List.copyOf(copy.getBiomeSource().possibleBiomes());
        h.assertTrue(biomes.size()==13,"G11 lost possible biomes");
        FeatureSorter.buildFeaturesPerStep(biomes,b->b.value().getGenerationSettings().features(),true);
        var structures=h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        var oldPalace=(PalacePartitionStructure)structures.get(new ResourceLocation("forbidden_hex","palace_partition_g10"));
        var newPalace=(PalacePartitionStructure)structures.get(new ResourceLocation("forbidden_hex","palace_partition_g11"));
        var state=NetherPrototypeGameTests.random(h,20261112L,NetherWorldgen.G11_SETTINGS);
        var planner=NetherPlanningContext.forG11(gen,state); var palace=planner.palace(0,0);
        h.assertTrue(palace.equals(NetherPlanningContext.forG10(old,NetherPrototypeGameTests.random(h,20261112L,NetherWorldgen.G10_SETTINGS)).palace(0,0)),"G11 changed terrain planning");
        for(var part:palace.partitions()) {
            var cp=new ChunkPos(part.startX() >> 4,part.startZ() >> 4);
            var c=NetherPalaceGameTests.context(h,gen,state,cp,b->true);
            h.assertTrue(oldPalace.findValidGenerationPoint(c).isEmpty()&&newPalace.findValidGenerationPoint(c).isPresent(),"G11 double or missing palace");
        }
        var oldState=NetherPrototypeGameTests.random(h,20261112L,NetherWorldgen.G10_SETTINGS);
        h.assertTrue(newPalace.findValidGenerationPoint(NetherPalaceGameTests.context(h,old,oldState,new ChunkPos(0,0),b->true)).isEmpty(),"G10 acquired G11 palace");
        var oldT1=(T1PassageStructure)structures.get(new ResourceLocation("forbidden_hex","t1_passage_g09"));
        var newT1=(T1PassageStructure)structures.get(new ResourceLocation("forbidden_hex","t1_passage_g11"));
        h.assertTrue(oldT1.findValidGenerationPoint(NetherPalaceGameTests.context(h,gen,state,new ChunkPos(0,0),b->true)).isEmpty(),"G11 acquired old T1");
        h.assertTrue(newT1.findValidGenerationPoint(NetherPalaceGameTests.context(h,old,oldState,new ChunkPos(0,0),b->true)).isEmpty(),"G10 acquired new T1");
        h.assertTrue(LayeredNetherPatchFeature.Config.CODEC.parse(JsonOps.INSTANCE,com.google.gson.JsonParser.parseString("{\"mode\":\"floor\",\"attempts\":65}")).error().isPresent(),"Unbounded attempts accepted");
        pass(h,"codec/order/13biomes/version guards/all16 starts");
    }

    /** A two-layer column fixture with real registered block states/biome holders and actual Feature production code. */
    static final class Fixture {
        final Map<BlockPos,BlockState> writes=new HashMap<>();
        final WorldGenLevel world;
        final ChunkPos chunk=new ChunkPos(-3,-5);
        Fixture(GameTestHelper h,String lower,String upper,boolean wrongHost,boolean flooded,boolean upperRoof) {
            var reg=h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
            var low=reg.getHolderOrThrow(ResourceKey.create(Registries.BIOME,new ResourceLocation("forbidden_hex","nether/g11_v1/"+lower)));
            var high=reg.getHolderOrThrow(ResourceKey.create(Registries.BIOME,new ResourceLocation("forbidden_hex","nether/g11_v1/"+upper)));
            var nether=h.getLevel().getServer().getLevel(Level.NETHER);
            InvocationHandler handler=(proxy,method,args)->{
                String name=method.getName();
                if(name.equals("getBlockState")){
                    var p=(BlockPos)args[0];
                    if((p.getX()>>4)!=chunk.x||(p.getZ()>>4)!=chunk.z)throw new AssertionError("Neighbor access "+p);
                    if(writes.containsKey(p))return writes.get(p);
                    int y=p.getY();
                    if(y>=123&&y<=127)return Blocks.BEDROCK.defaultBlockState();
                    if(y==160&&upperRoof)return Blocks.STONE_BRICKS.defaultBlockState();
                    if((y>=33&&y<50)||y>148)return (flooded?Blocks.LAVA:Blocks.AIR).defaultBlockState();
                    if(wrongHost)return Blocks.STONE_BRICKS.defaultBlockState();
                    if(y==32)return (lower.equals("sulfur_rifts")?NetherTerrainBlocks.SULFUR_CRUST:NetherTerrainBlocks.SOUL_SILT).get().defaultBlockState();
                    if(y==148)return (upper.equals("soullight_hollows")?NetherTerrainBlocks.SOUL_SILT:upper.equals("cinder_hills")?NetherTerrainBlocks.CINDERSTONE:NetherTerrainBlocks.ASH_SOIL).get().defaultBlockState();
                    return NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
                }
                if(name.equals("getFluidState"))return ((WorldGenLevel)proxy).getBlockState((BlockPos)args[0]).getFluidState();
                if(name.equals("setBlock")){
                    var p=((BlockPos)args[0]).immutable();
                    if((p.getX()>>4)!=chunk.x||(p.getZ()>>4)!=chunk.z||p.getY()<8||p.getY()>255||p.getY()>=123&&p.getY()<=127)
                        throw new AssertionError("Out of owner/layer "+p);
                    writes.put(p,(BlockState)args[1]);return true;
                }
                if(name.equals("getBiome"))return ((BlockPos)args[0]).getY()<128?low:high;
                if(name.equals("getMaxLocalRawBrightness")||name.equals("getRawBrightness")||name.equals("getBrightness"))return 0;
                if(name.equals("getMinBuildHeight"))return 0;
                if(name.equals("getHeight")&&args==null)return 256;
                if(name.equals("getMaxBuildHeight"))return 256;
                if(name.equals("dimensionType"))return nether.dimensionType();
                if(name.equals("getLevel"))return nether;
                if(name.equals("hasChunk")||name.equals("hasChunkAt")||name.equals("hasChunksAt"))return true;
                if(method.isDefault())return InvocationHandler.invokeDefault(proxy,method,args==null?new Object[0]:args);
                throw new AssertionError("Unexpected world operation "+method);
            };
            world=(WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},handler);
        }
        int runOres(long seed,boolean netherOres){
            return LayeredNetherPatchFeature.placeInChunk(world,chunk,RandomSource.create(seed),List.of(),new LayeredNetherPatchFeature.Config(LayeredNetherPatchFeature.Mode.MINERAL,64),netherOres);
        }
        int run(LayeredNetherPatchFeature.Mode mode,long seed,List<NetherEcologyReservations.Mask> masks){
            return LayeredNetherPatchFeature.placeInChunk(world,chunk,RandomSource.create(seed),masks,new LayeredNetherPatchFeature.Config(mode,64));
        }
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11FloorCeilingMineralAndChunkBoundaries(GameTestHelper h) {
        int checked=0;
        for(long seed:new long[]{0,17,-19,20261112L})for(String lower:List.of("ash_caverns","rootbound_caves","sulfur_rifts")){
            var f=new Fixture(h,lower,"soullight_hollows",false,false,false);
            int floor=f.run(LayeredNetherPatchFeature.Mode.FLOOR,seed,List.of());
            h.assertTrue(floor>=0&&floor<=4,"Sparse floor budget");
            h.assertTrue(f.writes.keySet().stream().allMatch(p->p.getY()==33||p.getY()==149),"Floor not at actual first air");
            h.assertTrue(f.writes.values().stream().noneMatch(s->s.getBlock() instanceof CropBlock),"Conversion herb generated");
            checked+=f.writes.size();f.writes.clear();
            int ceiling=f.run(LayeredNetherPatchFeature.Mode.CEILING,seed,List.of());
            h.assertTrue((ceiling>0)==lower.equals("rootbound_caves"),"Ceiling biome gate");
            h.assertTrue(f.writes.entrySet().stream().allMatch(e->e.getKey().getY()==49&&e.getValue().is(Blocks.HANGING_ROOTS)),"Ceiling anchor");
            checked+=f.writes.size();f.writes.clear();
            int minerals=f.run(LayeredNetherPatchFeature.Mode.MINERAL,seed,List.of());
            h.assertTrue(minerals>0&&minerals<=640,"Mineral budget");checked+=f.writes.size();
        }
        int floorTotal=0;boolean lower=false,upper=false;
        for(long seed=0;seed<64;seed++){
            var f=new Fixture(h,"ash_caverns","ashen_meadow",false,false,false);
            floorTotal+=f.run(LayeredNetherPatchFeature.Mode.FLOOR,0x9E3779B97F4A7C15L*(seed+1),List.of());
            lower|=f.writes.keySet().stream().anyMatch(p->p.getY()==33);upper|=f.writes.keySet().stream().anyMatch(p->p.getY()==149);
        }
        h.assertTrue(floorTotal>0&&floorTotal<100&&lower&&upper,"Sparse mushrooms lost a layer or became blanket coverage");
        h.assertTrue(checked>1000,"Insufficient write coverage");pass(h,"actual production writes="+checked+"; negative chunk / four seeds / two layers / floor-ceiling-minerals");
    }

    /** Both lower host variants must agree on positions. Upper veins must belong to the actual upper biome. */
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void batch2aNetherOresKeepPositionsAndDraws(GameTestHelper h) {
        var sulfurOre=com.example.akaishi.forbidden.ore.ForbiddenOres.SULFUR_ORE.get();
        var netherSulfur=NetherTerrainBlocks.NETHER_SULFUR_ORE.get();var quartzCinder=NetherTerrainBlocks.QUARTZ_CINDERSTONE.get();
        var upperOres = Map.of("ashen_meadow", UpperMiningContent.EMBER_IRON_ORE.get(), "duskroot_woodland", Blocks.NETHER_GOLD_ORE,
                "cinder_hills", netherSulfur, "soullight_hollows", quartzCinder, "obsidian_tables", UpperMiningContent.EMBER_GEM_ORE.get());
        var upperSamples = new HashMap<String, Integer>();
        int sulfur=0,rehosted=0,vanillaQuartz=0,other=0;
        for(long seed:new long[]{0,17,-19,20261112L})for(String lower:List.of("ash_caverns","rootbound_caves","sulfur_rifts"))
            for(String upper:upperOres.keySet()){
                var old=new Fixture(h,lower,upper,false,false,false);var neu=new Fixture(h,lower,upper,false,false,false);
                int a=old.runOres(seed,false),b=neu.runOres(seed,true);
                h.assertTrue(a==b&&old.writes.keySet().equals(neu.writes.keySet()),"Nether ores moved or changed count "+lower+"/"+upper+"/"+seed);
                for(var e:old.writes.entrySet()){
                    var o=e.getValue();var n=neu.writes.get(e.getKey());
                    if (e.getKey().getY() >= 128) {
                        h.assertTrue(o.is(upperOres.get(upper)) && n == o, "Upper vein crossed its biome whitelist in " + upper);
                        upperSamples.merge(upper, 1, Integer::sum);
                    } else if(o.is(sulfurOre)){h.assertTrue(n.is(netherSulfur),"Sulfur not re-hosted "+e.getKey());sulfur++;}
                    else if(o.is(Blocks.NETHER_QUARTZ_ORE)){h.assertTrue(n.is(Blocks.NETHER_QUARTZ_ORE)||n.is(quartzCinder),"Quartz draw changed");if(n.is(quartzCinder))rehosted++;else vanillaQuartz++;}
                    else{h.assertTrue(n==o,"Other draw changed "+o+" -> "+n);other++;}
                }
            }
        h.assertTrue(upperSamples.keySet().equals(upperOres.keySet()), "Missing upper ore samples " + upperSamples);
        h.assertTrue(sulfur>0,"No sulfur sampled");
        var quartz=Blocks.NETHER_QUARTZ_ORE.defaultBlockState();
        h.assertTrue(LayeredNetherPatchFeature.netherHosted(quartz,NetherTerrainBlocks.POROUS_CINDERSTONE.get().defaultBlockState()).is(quartzCinder)
                &&LayeredNetherPatchFeature.netherHosted(quartz,Blocks.NETHERRACK.defaultBlockState()).is(Blocks.NETHER_QUARTZ_ORE)
                &&LayeredNetherPatchFeature.netherHosted(Blocks.NETHER_GOLD_ORE.defaultBlockState(),NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState()).is(Blocks.NETHER_GOLD_ORE),"Host mapping");
        var wood=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WOODEN_PICKAXE);
        h.assertTrue(wood.isCorrectToolForDrops(netherSulfur.defaultBlockState())&&wood.isCorrectToolForDrops(quartzCinder.defaultBlockState()),"Pickaxe tag missing");
        var at=h.absolutePos(BlockPos.ZERO);var iron=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
        var sd=net.minecraft.world.level.block.Block.getDrops(netherSulfur.defaultBlockState(),h.getLevel(),at,null,null,iron);
        var qd=net.minecraft.world.level.block.Block.getDrops(quartzCinder.defaultBlockState(),h.getLevel(),at,null,null,iron);
        h.assertTrue(sd.size()==1&&sd.get(0).is(com.example.akaishi.forbidden.ore.ForbiddenOres.SULFUR_FRAGMENT.get())&&sd.get(0).getCount()>=2,"Nether sulfur loot "+sd);
        h.assertTrue(qd.size()==1&&qd.get(0).is(net.minecraft.world.item.Items.QUARTZ),"Quartz cinderstone loot "+qd);
        pass(h,"batch2a ores sulfur="+sulfur+" quartz_cinderstone="+rehosted+" vanilla_quartz="+vanillaQuartz+" other="+other);
    }

    /** Batch 2b: fossil cinderstone needs a pickaxe, drops exactly one bone (no fortune), silk touch returns the block. */
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void batch2bFossilCinderstoneDrops(GameTestHelper h) {
        var fossil=NetherTerrainBlocks.FOSSIL_CINDERSTONE.get();var state=fossil.defaultBlockState();
        var wood=new ItemStack(net.minecraft.world.item.Items.WOODEN_PICKAXE);
        h.assertTrue(state.requiresCorrectToolForDrops()&&wood.isCorrectToolForDrops(state),"Fossil tool requirement / pickaxe tag");
        h.assertTrue(!NetherTerrainBlocks.all().contains(NetherTerrainBlocks.FOSSIL_CINDERSTONE)&&NetherTerrainBlocks.ores().contains(NetherTerrainBlocks.FOSSIL_CINDERSTONE),"Fossil list membership");
        var at=h.absolutePos(BlockPos.ZERO);
        var iron=new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
        var fortune=new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);fortune.enchant(net.minecraft.world.item.enchantment.Enchantments.BLOCK_FORTUNE,3);
        var silk=new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);silk.enchant(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH,1);
        for(int i=0;i<32;i++){
            var d=net.minecraft.world.level.block.Block.getDrops(state,h.getLevel(),at,null,null,i%2==0?iron:fortune);
            h.assertTrue(d.size()==1&&d.get(0).is(net.minecraft.world.item.Items.BONE)&&d.get(0).getCount()==1,"Fossil loot "+d);
        }
        var sd=net.minecraft.world.level.block.Block.getDrops(state,h.getLevel(),at,null,null,silk);
        h.assertTrue(sd.size()==1&&sd.get(0).is(fossil.asItem())&&sd.get(0).getCount()==1,"Fossil silk touch "+sd);
        pass(h,"batch2b fossil bone=1 x32 (fortune ignored), silk=self");
    }

    /** Batch 2b worldgen: G11f/G14 only; soul-valley bone edges and sparse L1 wall landmarks; owner chunk, Y8-122, masks honoured. */
    @GameTest(template="brewing_empty",timeoutTicks=1800)
    public static void batch2bFossilWorldgenEdgesAndLandmarks(GameTestHelper h) throws Exception {
        var normal=(NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("minecraft","worldgen/world_preset/normal.json")).createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
        var g14=(NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("forbidden_hex","worldgen/world_preset/dual_layer_nether_g14_v1.json")).createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
        h.assertTrue(FossilCinderstoneDecoration.supports(normal)&&FossilCinderstoneDecoration.supports(g14),"Fossil gate missing on G11f/G14");
        h.assertTrue(!FossilCinderstoneDecoration.supports(generator(h))&&!FossilCinderstoneDecoration.supports(NetherPalaceGameTests.generator(h))
                &&!FossilCinderstoneDecoration.supports(NetherPrototypeGameTests.vanilla(h)),"Fossil leaked into G11/G10/vanilla");
        var fossil=NetherTerrainBlocks.FOSSIL_CINDERSTONE.get();
        var reg=h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        var valley=reg.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.SOUL_SAND_VALLEY);var wastes=reg.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.NETHER_WASTES);
        var cp=new ChunkPos(-3,-5);var bone=Blocks.BONE_BLOCK.defaultBlockState();var soil=Blocks.SOUL_SOIL.defaultBlockState();var air=Blocks.AIR.defaultBlockState();
        java.util.function.Function<BlockPos,BlockState> base=p->{int y=p.getY(),lx=p.getX()-cp.getMinBlockX(),lz=p.getZ()-cp.getMinBlockZ();
            if(y==50&&lx==8&&lz>=3&&lz<=10||y==51&&lx==8&&lz==6||y==60&&lx==15&&lz==7)return bone;return y>=40&&y<=70?soil:air;};
        int edges=0;
        for(long seed:new long[]{0,17,-19,20261112L}){
            Map<BlockPos,BlockState> w=new HashMap<>();
            int n=FossilCinderstoneDecoration.placeInChunk(fossilWorld(h,cp,valley,base,w),cp,RandomSource.create(seed),List.of());
            h.assertTrue(n==w.size(),"Valley write count");
            for(var e:w.entrySet()){var p=e.getKey();h.assertTrue(e.getValue().is(fossil)&&base.apply(p)==soil,"Valley wrote wrong block/host "+p);
                boolean touches=false;for(var d:net.minecraft.core.Direction.values()){var q=p.relative(d);if((q.getX()>>4)==cp.x&&(q.getZ()>>4)==cp.z&&base.apply(q)==bone)touches=true;}
                h.assertTrue(touches,"Fossil not on a bone edge "+p);}
            edges+=n;
            var full=List.of(new NetherEcologyReservations.Mask(new NetherLandmarkPlanner.Area(cp.getMinBlockX(),cp.getMinBlockZ(),cp.getMinBlockX()+16,cp.getMinBlockZ()+16),0,255));
            Map<BlockPos,BlockState> m=new HashMap<>();
            h.assertTrue(FossilCinderstoneDecoration.placeInChunk(fossilWorld(h,cp,valley,base,m),cp,RandomSource.create(seed),full)==0&&m.isEmpty(),"Reservation ignored");
            Map<BlockPos,BlockState> o=new HashMap<>();
            h.assertTrue(FossilCinderstoneDecoration.placeInChunk(fossilWorld(h,cp,wastes,base,o),cp,RandomSource.create(seed),List.of())==0&&o.isEmpty(),"Fossil edge outside soul sand valley");
        }
        h.assertTrue(edges>0,"No valley bone edges");
        int walls=0,runs=0;
        for(long seed=0;seed<64;seed++){
            var f=new Fixture(h,"ash_caverns","ashen_meadow",false,false,false);
            int n=FossilCinderstoneDecoration.placeInChunk(f.world,f.chunk,RandomSource.create(seed),List.of());
            h.assertTrue(n==f.writes.size()&&n<=FossilCinderstoneDecoration.L1_MAX_BLOCKS,"Landmark size "+n);
            for(var e:f.writes.entrySet()){int y=e.getKey().getY();h.assertTrue(e.getValue().is(fossil)&&y>=50&&y<=FossilCinderstoneDecoration.L1_MAX_Y,"Landmark wrong block/Y "+e.getKey());}
            if(n>0)runs++;walls+=n;
            var g=new Fixture(h,"sulfur_rifts","cinder_hills",false,false,false);
            h.assertTrue(FossilCinderstoneDecoration.placeInChunk(g.world,g.chunk,RandomSource.create(seed),List.of())==0&&g.writes.isEmpty(),"Landmark outside L1");
        }
        h.assertTrue(runs>0&&runs<64,"L1 landmark not sparse/present runs="+runs);
        pass(h,"batch2b fossil worldgen valley_edges="+edges+" l1_landmark_chunks="+runs+"/64 blocks="+walls);
    }
    /** Map-backed owner-chunk world with one biome; any neighbour read or out-of-lower write fails the test. */
    static WorldGenLevel fossilWorld(GameTestHelper h,ChunkPos chunk,net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome,
                                     java.util.function.Function<BlockPos,BlockState> base,Map<BlockPos,BlockState> writes){
        var nether=h.getLevel().getServer().getLevel(Level.NETHER);
        InvocationHandler handler=(proxy,method,args)->{
            String name=method.getName();
            if(name.equals("getBlockState")){var p=(BlockPos)args[0];
                if((p.getX()>>4)!=chunk.x||(p.getZ()>>4)!=chunk.z)throw new AssertionError("Neighbor access "+p);
                var w=writes.get(p);return w!=null?w:base.apply(p);}
            if(name.equals("getFluidState"))return ((WorldGenLevel)proxy).getBlockState((BlockPos)args[0]).getFluidState();
            if(name.equals("setBlock")){var p=((BlockPos)args[0]).immutable();
                if((p.getX()>>4)!=chunk.x||(p.getZ()>>4)!=chunk.z||p.getY()<8||p.getY()>122)throw new AssertionError("Out of owner/lower "+p);
                writes.put(p,(BlockState)args[1]);return true;}
            if(name.equals("getBiome"))return biome;
            if(name.equals("getMinBuildHeight"))return 0;
            if(name.equals("getHeight")&&args==null)return 256;
            if(name.equals("getMaxBuildHeight"))return 256;
            if(name.equals("dimensionType"))return nether.dimensionType();
            if(name.equals("getLevel"))return nether;
            if(name.equals("hasChunk")||name.equals("hasChunkAt")||name.equals("hasChunksAt"))return true;
            if(method.isDefault())return InvocationHandler.invokeDefault(proxy,method,args==null?new Object[0]:args);
            throw new AssertionError("Unexpected world operation "+method);
        };
        return (WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},handler);
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11ReservationsWrongHostFluidAndSurfaceStop(GameTestHelper h) {
        int rejected=0;
        long floorSeed=0;boolean foundFloor=false;
        for(int i=0;i<64&&!foundFloor;i++){
            floorSeed=0x9E3779B97F4A7C15L*(i+1);
            foundFloor=new Fixture(h,"ash_caverns","ashen_meadow",false,false,false).run(LayeredNetherPatchFeature.Mode.FLOOR,floorSeed,List.of())>0;
        }
        h.assertTrue(foundFloor,"No positive sparse floor control");
        for(var mode:LayeredNetherPatchFeature.Mode.values()){
            String low=mode==LayeredNetherPatchFeature.Mode.FLOOR?"ash_caverns":"rootbound_caves",high=mode==LayeredNetherPatchFeature.Mode.FLOOR?"ashen_meadow":"soullight_hollows";
            var f=new Fixture(h,low,high,false,false,false);
            var full=new NetherEcologyReservations.Mask(new NetherLandmarkPlanner.Area(f.chunk.getMinBlockX(),f.chunk.getMinBlockZ(),f.chunk.getMinBlockX()+16,f.chunk.getMinBlockZ()+16),0,255);
            h.assertTrue(f.run(mode,floorSeed,List.of(full))==0&&f.writes.isEmpty(),"Reservation wrote blocks");rejected++;
            f=new Fixture(h,low,high,true,false,false);
            h.assertTrue(f.run(mode,floorSeed,List.of())==0&&f.writes.isEmpty(),"Wrong host overwritten");rejected++;
        }
        for(var mode:List.of(LayeredNetherPatchFeature.Mode.FLOOR,LayeredNetherPatchFeature.Mode.CEILING)){
            var f=new Fixture(h,mode==LayeredNetherPatchFeature.Mode.FLOOR?"ash_caverns":"rootbound_caves",
                    mode==LayeredNetherPatchFeature.Mode.FLOOR?"ashen_meadow":"soullight_hollows",false,true,false);
            h.assertTrue(f.run(mode,floorSeed,List.of())==0&&f.writes.isEmpty(),"Plant replaced fluid");rejected++;
        }
        var f=new Fixture(h,"ash_caverns","ashen_meadow",false,false,true);
        f.run(LayeredNetherPatchFeature.Mode.FLOOR,floorSeed,List.of());
        h.assertTrue(!f.writes.isEmpty()&&f.writes.keySet().stream().allMatch(p->p.getY()<128),"Upper surface scan fell through roof");
        for(int y=0;y<256;y++)h.assertTrue(LayeredNetherPatchFeature.writable(new BlockPos(0,y,0),List.of())==(y>=8&&y<=122||y>=128),"Height boundary "+y);
        pass(h,"zero-write rejection cases="+rejected+"; upper roof and all256 height boundaries");
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11HerbsHarvestGrowthAndOldFarmland(GameTestHelper h) {
        var nether=java.util.Objects.requireNonNull(h.getLevel().getServer().getLevel(Level.NETHER));
        var pos=new BlockPos(8,200,8);nether.getChunk(0,0);
        BlockState old=nether.getBlockState(pos), below=nether.getBlockState(pos.below());
        try {
            for(String herb:List.of("hellroot","parasitic_vine","ember_moss","glint_weed")){
                var crop=(CropBlock)BrewingPlants.crop(herb);
                var host=(herb.equals("ember_moss")?NetherTerrainBlocks.CINDERSTONE:NetherTerrainBlocks.SOUL_SILT).get();
                nether.setBlock(pos.below(),host.defaultBlockState(),2);nether.setBlock(pos,Blocks.AIR.defaultBlockState(),2);
                var planter=net.minecraftforge.common.util.FakePlayerFactory.get(nether,new com.mojang.authlib.GameProfile(
                        java.util.UUID.fromString("0063ea82-8a78-410a-b37f-79f7c2555311"),"g11-planter"));
                planter.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                var seeds=new ItemStack(BrewingPlants.seed(herb),4);planter.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,seeds);
                var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos.below()).add(0,.5,0),
                        net.minecraft.core.Direction.UP,pos.below(),false);
                var planted=seeds.useOn(new net.minecraft.world.item.context.UseOnContext(planter,net.minecraft.world.InteractionHand.MAIN_HAND,hit));
                h.assertTrue(planted.consumesAction()&&seeds.getCount()==3&&nether.getBlockState(pos).equals(crop.getStateForAge(0)),"Real seed planting/consumption failed "+herb);
                h.assertTrue(crop.getStateForAge(0).canSurvive(nether,pos),"Herb cannot survive on tagged dark/dry bed "+herb);
                var growthRandom=RandomSource.create(20261112L);
                for(int i=0;i<512&&!crop.isMaxAge(nether.getBlockState(pos));i++)
                    crop.randomTick(nether.getBlockState(pos),nether,pos,growthRandom);
                h.assertTrue(crop.isMaxAge(nether.getBlockState(pos)),"Herb did not grow "+herb);
                var drops=net.minecraft.world.level.block.Block.getDrops(crop.getStateForAge(7),nether,pos,null,null,ItemStack.EMPTY);
                h.assertTrue(drops.stream().anyMatch(s->s.is(BrewingPlants.seed(herb)))&&drops.stream().mapToInt(ItemStack::getCount).sum()==2,"Existing mature seed/material drops changed "+herb);
                nether.setBlock(pos.below(),Blocks.STONE_BRICKS.defaultBlockState(),2);
                h.assertTrue(!crop.getStateForAge(0).canSurvive(nether,pos),"Herb accepts wrong host "+herb);
                var normal=h.absolutePos(new BlockPos(2,2,2));
                h.getLevel().setBlock(normal.below(),Blocks.FARMLAND.defaultBlockState(),2);
                h.assertTrue(crop.getStateForAge(0).canSurvive(h.getLevel(),normal)==Blocks.WHEAT.defaultBlockState().canSurvive(h.getLevel(),normal),"Original farmland survival changed");
            }
        } finally {nether.setBlock(pos,old,2);nether.setBlock(pos.below(),below,2);}
        pass(h,"four existing herbs dry/dark growth and harvest; wrong host; original farmland survival");
    }

    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g11RealReservationMasksCoverStructureGeometry(GameTestHelper h) throws Exception {
        var gen=generator(h);long checked=0;int crossing=0,direct=0,connector=0,palacePoints=0;
        for(long seed:new long[]{20261112L,0,-771901L}){
            var planner=NetherPlanningContext.forG11(gen,NetherPrototypeGameTests.random(h,seed,NetherWorldgen.G11_SETTINGS));
            Map<ChunkPos,List<NetherEcologyReservations.Mask>> cache=new HashMap<>();
            for(int[] region:new int[][]{{0,0},{-1,-1}}){
                for(var candidate:planner.passages(region[0],region[1])){
                    if(candidate.status()!=NetherLandmarkPlanner.Status.PENDING_TERRAIN)continue;
                    if(candidate.horizontalBudget()==0)direct++;else connector++;
                    for(int sign:new int[]{1,-1}){
                        var layout=new T1PassageLayout(new T1PassageLayout.Plan((int)candidate.x(),(int)candidate.z(),95,151,sign,candidate.horizontalBudget()));
                        for(var pos:layout.blocks().keySet()){
                            var masks=cache.computeIfAbsent(new ChunkPos(pos),cp->NetherEcologyReservations.forChunk(planner,cp));
                            h.assertTrue(masks.stream().anyMatch(m->m.minY()==0&&m.contains(pos)),"Pure reservation missed actual T1 program block "+pos);
                            if(Math.floorDiv(pos.getX(),1536)!=candidate.regionX()||Math.floorDiv(pos.getZ(),1536)!=candidate.regionZ())crossing++;
                            checked++;
                        }
                    }
                }
                var palace=planner.palace(region[0],region[1]);var a=palace.reservation();
                // 2026-11-24: one palace per world; non-origin regions must be rejected and reserve nothing.
                if(region[0]!=0||region[1]!=0){h.assertTrue(palace.status()==NetherLandmarkPlanner.Status.REJECTED_SINGLE_PALACE,"Non-origin palace generated");continue;}
                h.assertTrue(palace.status()==NetherLandmarkPlanner.Status.PENDING_TERRAIN,"Expected pending palace");
                for(long x:new long[]{a.minX(),(a.minX()+a.maxX())/2,a.maxX()-1})for(long z:new long[]{a.minZ(),(a.minZ()+a.maxZ())/2,a.maxZ()-1}){
                    var pos=new BlockPos((int)x,128,(int)z);
                    var mask=cache.computeIfAbsent(new ChunkPos(pos),cp->NetherEcologyReservations.forChunk(planner,cp)).stream()
                            .filter(m->m.minY()==128&&m.area().equals(a)).findFirst().orElseThrow();
                    h.assertTrue(mask.contains(pos)&&mask.contains(pos.atY(255))&&!mask.contains(pos.atY(127)),"Palace layer/corner bounds");palacePoints++;
                }
            }
        }
        h.assertTrue(direct>0&&connector>0&&crossing>0&&checked>100000&&palacePoints==27,"Incomplete direct/connector/region/palace coverage"); // 3 seeds x 1 palace x 9 points
        pass(h,"real forChunk masks / three seeds / positive-negative regions / structure blocks="+checked+" crossingRegionBlocks="+crossing+" direct="+direct+" connector="+connector+" palacePoints="+palacePoints);
    }
    private static void pass(GameTestHelper h,String detail){org.slf4j.LoggerFactory.getLogger(NetherPatchGameTests.class).info("NETHER_G11_GAME_PASS {}",detail);h.succeed();}
}
