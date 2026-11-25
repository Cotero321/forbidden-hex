package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.vegetation.*;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.mojang.serialization.JsonOps;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraftforge.gametest.*;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherVegetationGameTests {
    private NetherVegetationGameTests() { }
    static NoiseBasedChunkGenerator generator(GameTestHelper h) throws Exception {
        return (NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("forbidden_hex",
                "worldgen/world_preset/dual_layer_nether_g11c_v1.json")).createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11cCodecDefaultFeaturesAndOldVersions(GameTestHelper h) throws Exception {
        var gen=generator(h);var ops=RegistryOps.create(JsonOps.INSTANCE,h.getLevel().registryAccess());
        var copy=(NoiseBasedChunkGenerator)ChunkGenerator.CODEC.parse(ops,ChunkGenerator.CODEC.encodeStart(ops,gen).getOrThrow(false,m->{})).getOrThrow(false,m->{});
        h.assertTrue(copy.stable(NetherWorldgen.G11C_SETTINGS)&&NetherWorldgen.isLayered(copy)&&LowerNetherDecoration.enabled(copy),"G11c codec/lower height contract");
        FeatureSorter.buildFeaturesPerStep(List.copyOf(copy.getBiomeSource().possibleBiomes()),b->b.value().getGenerationSettings().features(),true);
        for(var b:copy.getBiomeSource().possibleBiomes()) {
            var key=b.unwrapKey().orElseThrow().location();
            var featureIds=b.value().getGenerationSettings().features().stream().flatMap(HolderSet::stream)
                    .map(f->f.unwrapKey().orElseThrow().location().toString()).toList();
            boolean custom=key.getNamespace().equals("forbidden_hex");
            h.assertTrue(featureIds.contains("forbidden_hex:nether/g11c_v1/trees")==custom&&featureIds.contains("forbidden_hex:nether/g11c_v1/flora")==custom,"Wrong G11c biome feature scope "+key);
        }
        for(var b:NetherPatchGameTests.generator(h).getBiomeSource().possibleBiomes())
            h.assertTrue(b.value().getGenerationSettings().features().stream().flatMap(HolderSet::stream)
                    .noneMatch(f->f.unwrapKey().orElseThrow().location().getPath().contains("g11c")),"Old G11 biome gained vegetation");
        var registry=h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        var state=NetherPrototypeGameTests.random(h,20261112,NetherWorldgen.G11C_SETTINGS);
        var oldState=NetherPrototypeGameTests.random(h,20261112,NetherWorldgen.G11_SETTINGS);
        var old=NetherPatchGameTests.generator(h);var palace=NetherPlanningContext.forG11(copy,state).palace(0,0);
        for(var part:palace.partitions()) {
            var cp=new ChunkPos(part.startX() >> 4,part.startZ() >> 4);
            var context=NetherPalaceGameTests.context(h,copy,state,cp,b->true);
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex","palace_partition_g11")).findValidGenerationPoint(context).isEmpty(),"Old palace on C");
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex","palace_partition_g11c")).findValidGenerationPoint(context).isPresent(),"Missing C palace");
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex","palace_partition_g11c")).findValidGenerationPoint(NetherPalaceGameTests.context(h,old,oldState,cp,b->true)).isEmpty(),"C palace on old");
        }
        pass(h,"codec; lower128; 13-biome feature sort; old resource opt-out; version12 palace");
    }

    static final class Fixture {
        final ChunkPos chunk=new ChunkPos(-3,-5);
        final Map<BlockPos,BlockState> writes=new LinkedHashMap<>(), overrides=new HashMap<>();
        final WorldGenLevel world; boolean flooded,wrongHost; int failAt=-1, calls;
        Fixture(GameTestHelper h,String upper) {
            var reg=h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
            var low=reg.getHolderOrThrow(ResourceKey.create(Registries.BIOME,new ResourceLocation("forbidden_hex","nether/g11c_v1/sulfur_rifts")));
            var high=reg.getHolderOrThrow(ResourceKey.create(Registries.BIOME,new ResourceLocation("forbidden_hex","nether/g11c_v1/"+upper)));
            var nether=h.getLevel().getServer().getLevel(Level.NETHER);
            InvocationHandler handler=(proxy,method,args)->{
                String name=method.getName();
                if(name.equals("getBlockState")) {
                    var p=(BlockPos)args[0];
                    if((p.getX()>>4)!=chunk.x||(p.getZ()>>4)!=chunk.z)throw new AssertionError("Neighbor access "+p);
                    if(writes.containsKey(p))return writes.get(p);
                    if(overrides.containsKey(p))return overrides.get(p);
                    int y=p.getY();
                    if(y>=123&&y<=127)return Blocks.BEDROCK.defaultBlockState();
                    if(y>148||y>=33&&y<50)return (flooded?Blocks.LAVA:Blocks.AIR).defaultBlockState();
                    if(wrongHost)return Blocks.STONE_BRICKS.defaultBlockState();
                    if(y==148)return (upper.equals("soullight_hollows")?NetherTerrainBlocks.SOUL_SILT:upper.equals("cinder_hills")?NetherTerrainBlocks.CINDERSTONE:NetherTerrainBlocks.ASH_SOIL).get().defaultBlockState();
                    return NetherTerrainBlocks.SULFUR_CRUST.get().defaultBlockState();
                }
                if(name.equals("getFluidState"))return ((WorldGenLevel)proxy).getBlockState((BlockPos)args[0]).getFluidState();
                if(name.equals("setBlock")) {
                    var p=((BlockPos)args[0]).immutable();
                    if((p.getX()>>4)!=chunk.x||(p.getZ()>>4)!=chunk.z||!DuskrootGrowth.inLayer(p))throw new AssertionError("Owner/layer violation "+p);
                    if(calls++==failAt)return false;
                    writes.put(p,(BlockState)args[1]);return true;
                }
                if(name.equals("getBiome"))return ((BlockPos)args[0]).getY()<128?low:high;
                if(name.equals("getLevel"))return nether;
                if(name.equals("getMinBuildHeight"))return 0;
                if(name.equals("getHeight")&&args==null||name.equals("getMaxBuildHeight"))return 256;
                if(name.equals("hasChunkAt")||name.equals("hasChunk"))return true;
                if(method.isDefault())return InvocationHandler.invokeDefault(proxy,method,args==null?new Object[0]:args);
                throw new AssertionError("Unexpected vegetation fixture operation "+method);
            };
            world=(WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},handler);
        }
        BlockPos origin(){return new BlockPos(chunk.getMinBlockX()+8,149,chunk.getMinBlockZ()+8);}
        int run(boolean trees,long seed,List<NetherEcologyReservations.Mask> masks){return NetherVegetationFeature.placeInChunk(world,chunk,RandomSource.create(seed),masks,trees);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11cBoundedChunkGenerationAndReservationRejection(GameTestHelper h) {
        int logs=0,flowers=0;
        for(long seed:new long[]{0,17,-19,20261112}) {
            var f=new Fixture(h,"duskroot_woodland");
            int trees=f.run(true,seed,List.of());h.assertTrue(trees>=1&&trees<=2,"Tree budget/success");
            logs+=(int)f.writes.values().stream().filter(s->s.is(NetherVegetation.DUSKROOT_LOG.get())).count();
            h.assertTrue(f.writes.keySet().stream().allMatch(p->p.getY()>=149&&p.getY()<=157),"Tree height");
            for(String biome:List.of("ashen_meadow","soullight_hollows","cinder_hills")) {
                f=new Fixture(h,biome);int plants=f.run(false,seed,List.of());h.assertTrue(plants>=0&&plants<=46,"Grass and rare flower budgets");
                h.assertTrue(f.writes.keySet().stream().allMatch(p->p.getY()==33||p.getY()==149),"Flora actual anchor");flowers+=plants;
            }
            for(boolean treeMode:new boolean[]{false,true}) {
                f=new Fixture(h,"duskroot_woodland");var c=f.chunk;
                var mask=new NetherEcologyReservations.Mask(new NetherLandmarkPlanner.Area(c.getMinBlockX(),c.getMinBlockZ(),c.getMinBlockX()+16,c.getMinBlockZ()+16),0,255);
                h.assertTrue(f.run(treeMode,seed,List.of(mask))==0&&f.writes.isEmpty(),"Reserved writes");
                f=new Fixture(h,"duskroot_woodland");f.wrongHost=true;h.assertTrue(f.run(treeMode,seed,List.of())==0&&f.writes.isEmpty(),"Wrong host");
                f=new Fixture(h,"duskroot_woodland");f.flooded=true;h.assertTrue(f.run(treeMode,seed,List.of())==0&&f.writes.isEmpty(),"Fluid replaced");
            }
        }
        pass(h,"negative owner chunk; four seeds; tree logs="+logs+" plants="+flowers+"; reservations/host/fluid zero-write");
    }

    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g11cResourceScarcityDecorativeGrassAndNoConversionCrops(GameTestHelper h) {
        int grass=0,soul=0,sulfur=0,upperFlowerChunks=0,lowerFlowerChunks=0;
        for(long seed=0;seed<256;seed++) {
            for(String biome:List.of("ashen_meadow","soullight_hollows")) {
                var f=new Fixture(h,biome);f.run(false,seed,List.of());
                var grasses=f.writes.entrySet().stream().filter(e->e.getValue().is(NetherVegetation.ASH_GRASS.get())).toList();
                var upper=f.writes.entrySet().stream().filter(e->e.getKey().getY()>=128&&e.getValue().is(NetherVegetation.SOUL_BELL.get())).toList();
                var lower=f.writes.entrySet().stream().filter(e->e.getKey().getY()<128&&e.getValue().is(NetherVegetation.SULFUR_BLOOM.get())).toList();
                h.assertTrue(grasses.size()<=40&&upper.size()<=3&&lower.size()<=3,"Useful plants inherited grass coverage budget");
                for(var patch:List.of(upper,lower))if(!patch.isEmpty()) {
                    int minX=patch.stream().mapToInt(e->e.getKey().getX()).min().orElseThrow(),maxX=patch.stream().mapToInt(e->e.getKey().getX()).max().orElseThrow();
                    int minZ=patch.stream().mapToInt(e->e.getKey().getZ()).min().orElseThrow(),maxZ=patch.stream().mapToInt(e->e.getKey().getZ()).max().orElseThrow();
                    h.assertTrue(maxX-minX<=2&&maxZ-minZ<=2,"Flower patch spread across a field");
                }
                grass+=grasses.size();soul+=upper.size();sulfur+=lower.size();
                if(biome.equals("soullight_hollows")){if(!upper.isEmpty())upperFlowerChunks++;if(!lower.isEmpty())lowerFlowerChunks++;}
            }
            for(String biome:List.of("ashen_meadow","duskroot_woodland","cinder_hills","soullight_hollows","obsidian_tables","ash_caverns","rootbound_caves","sulfur_rifts")) {
                var f=new NetherPatchGameTests.Fixture(h,biome,biome,false,false,false);
                int count=f.run(LayeredNetherPatchFeature.Mode.FLOOR,0x9E3779B97F4A7C15L*(seed+1),List.of());
                h.assertTrue(count<=4&&f.writes.values().stream().noneMatch(s->s.getBlock() instanceof net.minecraft.world.level.block.CropBlock),"Natural conversion crop or mushroom field "+biome);
            }
        }
        h.assertTrue(grass>7000&&upperFlowerChunks>=40&&upperFlowerChunks<=96&&lowerFlowerChunks>=40&&lowerFlowerChunks<=96,"Scattered flowers/rich grass distribution "+grass+" "+upperFlowerChunks+" "+lowerFlowerChunks);
        pass(h,"density256 seeds / eight legacy biome pairs / grass="+grass+" soul="+soul+" sulfur="+sulfur+" upperFlowerChunks="+upperFlowerChunks+" lowerFlowerChunks="+lowerFlowerChunks+" conversionCrops=0");
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11cWholeTreePreflightConnectivityAndRollback(GameTestHelper h) {
        int leaves=0;
        for(long seed=0;seed<32;seed++) {
            var f=new Fixture(h,"duskroot_woodland");var origin=f.origin();var plan=DuskrootGrowth.plan(origin,RandomSource.create(seed));
            var logs=plan.entrySet().stream().filter(e->e.getValue().is(NetherVegetation.DUSKROOT_LOG.get())).map(Map.Entry::getKey).toList();
            for(var e:plan.entrySet())if(e.getValue().is(NetherVegetation.DUSKROOT_FOLIAGE.get())) {
                int distance=logs.stream().mapToInt(p->p.distManhattan(e.getKey())).min().orElseThrow();
                h.assertTrue(distance<=6&&e.getValue().getValue(LeavesBlock.DISTANCE)==distance&&!e.getValue().getValue(LeavesBlock.PERSISTENT),"Disconnected crown");leaves++;
            }
            h.assertTrue(DuskrootGrowth.place(f.world,origin,RandomSource.create(seed),p->true),"Open tree failed");
            for(var obstacle:List.of(Blocks.STONE_BRICKS.defaultBlockState(),Blocks.LAVA.defaultBlockState(),NetherVegetation.ASH_GRASS.get().defaultBlockState(),NetherVegetation.DUSKROOT_SAPLING.get().defaultBlockState())) {
                f=new Fixture(h,"duskroot_woodland");f.overrides.put(origin.above(2),obstacle);
                h.assertTrue(!DuskrootGrowth.place(f.world,origin,RandomSource.create(seed),p->true)&&f.writes.isEmpty(),"Partial tree through obstacle");
            }
            f=new Fixture(h,"duskroot_woodland");h.assertTrue(!DuskrootGrowth.place(f.world,origin,RandomSource.create(seed),p->p.getY()<151)&&f.writes.isEmpty(),"Mask partial tree");
            f=new Fixture(h,"duskroot_woodland");f.overrides.put(origin,NetherVegetation.DUSKROOT_SAPLING.get().defaultBlockState());f.failAt=3;
            h.assertTrue(!DuskrootGrowth.place(f.world,origin,RandomSource.create(seed),p->true),"Write failure ignored");
            h.assertTrue(f.world.getBlockState(origin).is(NetherVegetation.DUSKROOT_SAPLING.get())&&f.writes.entrySet().stream().allMatch(e->e.getKey().equals(origin)?e.getValue().is(NetherVegetation.DUSKROOT_SAPLING.get()):e.getValue().isAir()),"Rollback lost sapling/blocks");
            for(int y:new int[]{7,122,123,127,250,255}) {
                f=new Fixture(h,"duskroot_woodland");var at=origin.atY(y);f.overrides.put(at.below(),NetherTerrainBlocks.ASH_SOIL.get().defaultBlockState());
                h.assertTrue(!DuskrootGrowth.place(f.world,at,RandomSource.create(seed),p->true)&&f.writes.isEmpty(),"Tree crossed layer/world limit "+y);
            }
        }
        pass(h,"32 tree plans; connected leaves="+leaves+"; full preflight, obstacle/mask/boundary rejection, write-failure rollback");
    }

    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g11cRealPlantingDarkGrowthHarvestAndMaterials(GameTestHelper h) {
        var level=Objects.requireNonNull(h.getLevel().getServer().getLevel(Level.NETHER));
        var origin=new BlockPos(8,210,8);level.getChunk(0,0);Map<BlockPos,BlockState> previous=new HashMap<>();
        for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)for(int y=-1;y<=10;y++){var p=origin.offset(x,y,z);previous.put(p,level.getBlockState(p));level.setBlock(p,y==-1?NetherTerrainBlocks.ASH_SOIL.get().defaultBlockState():Blocks.AIR.defaultBlockState(),2);}
        try {
            var planter=net.minecraftforge.common.util.FakePlayerFactory.get(level,new com.mojang.authlib.GameProfile(UUID.fromString("7063ea82-8a78-410a-b37f-79f7c2555311"),"g11c-planter"));
            planter.setGameMode(GameType.SURVIVAL);var saplings=new ItemStack(NetherVegetation.DUSKROOT_SAPLING.get(),4);
            planter.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,saplings);
            var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(origin.below()).add(0,.5,0),Direction.UP,origin.below(),false);
            h.assertTrue(saplings.useOn(new net.minecraft.world.item.context.UseOnContext(planter,net.minecraft.world.InteractionHand.MAIN_HAND,hit)).consumesAction()&&saplings.getCount()==3,"Sapling placement/consumption");
            var sapling=(DuskrootSaplingBlock)NetherVegetation.DUSKROOT_SAPLING.get();var random=RandomSource.create(20261112);
            for(int i=0;i<512&&level.getBlockState(origin).is(sapling);i++)sapling.randomTick(level.getBlockState(origin),level,origin,random);
            h.assertTrue(level.getBlockState(origin).is(NetherVegetation.DUSKROOT_LOG.get()),"Dark Nether sapling failed to grow");
            var axe=new ItemStack(Items.IRON_AXE);planter.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,axe);
            for(Direction.Axis axis:Direction.Axis.values()) {
                var state=NetherVegetation.DUSKROOT_LOG.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,axis);level.setBlock(origin,state,2);
                var context=new net.minecraft.world.item.context.UseOnContext(planter,net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(origin),Direction.UP,origin,false));
                var stripped=state.getToolModifiedState(context,net.minecraftforge.common.ToolActions.AXE_STRIP,true);
                h.assertTrue(stripped!=null&&stripped.is(NetherVegetation.STRIPPED_DUSKROOT_LOG.get())&&stripped.getValue(RotatedPillarBlock.AXIS)==axis&&level.getBlockState(origin).equals(state),"Strip simulation/axis");
                h.assertTrue(axe.useOn(context).consumesAction()&&level.getBlockState(origin).equals(stripped),"Real axe stripping");
            }
            var leaf=NetherVegetation.DUSKROOT_FOLIAGE.get().defaultBlockState();
            var sheared=Block.getDrops(leaf,level,origin,null,null,new ItemStack(Items.SHEARS));
            h.assertTrue(sheared.size()==1&&sheared.get(0).is(leaf.getBlock().asItem()),"Sheared leaf drop");
            int seeds=0,sticks=0;
            for(int i=0;i<2048;i++)for(var drop:Block.getDrops(leaf,level,origin,null,null,ItemStack.EMPTY)){if(drop.is(sapling.asItem()))seeds+=drop.getCount();if(drop.is(Items.STICK))sticks+=drop.getCount();}
            h.assertTrue(seeds>50&&seeds<240&&sticks>5&&sticks<100,"Leaf renewable drops "+seeds+"/"+sticks);
            var decay=leaf.setValue(LeavesBlock.DISTANCE,7).setValue(LeavesBlock.PERSISTENT,false);level.setBlock(origin,decay,2);
            ((LeavesBlock)leaf.getBlock()).randomTick(decay,level,origin,random);h.assertTrue(level.isEmptyBlock(origin),"Disconnected leaves did not decay");
            for(var flower:List.of(NetherVegetation.SOUL_BELL.get(),NetherVegetation.SULFUR_BLOOM.get())) {
                for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++) {level.setBlock(origin.offset(x,0,z),Blocks.AIR.defaultBlockState(),2);level.setBlock(origin.offset(x,-1,z),(flower==NetherVegetation.SOUL_BELL.get()?NetherTerrainBlocks.SOUL_SILT:NetherTerrainBlocks.SULFUR_CRUST).get().defaultBlockState(),2);}
                level.setBlock(origin,flower.defaultBlockState(),2);
                for(int i=0;i<32;i++)((BonemealableBlock)flower).performBonemeal(level,random,origin,flower.defaultBlockState());
                long count=java.util.stream.IntStream.rangeClosed(-2,2).boxed().flatMap(x->java.util.stream.IntStream.rangeClosed(-2,2).mapToObj(z->origin.offset(x,0,z))).filter(p->level.getBlockState(p).is(flower)).count();
                h.assertTrue(count>1,"Flower bone meal replication");
                h.assertTrue(Block.getDrops(flower.defaultBlockState(),level,origin,null,null,ItemStack.EMPTY).stream().anyMatch(s->s.is(flower.asItem())),"Flower drop");
            }
            h.assertTrue(NetherVegetation.SOUL_BELL.get().defaultBlockState().getLightEmission()==7,"Soul bell light");
            h.assertTrue(net.minecraftforge.common.ForgeHooks.getBurnTime(new ItemStack(NetherVegetation.DUSKROOT_LOG.get()),net.minecraft.world.item.crafting.RecipeType.SMELTING)==300
                    &&net.minecraftforge.common.ForgeHooks.getBurnTime(new ItemStack(sapling),net.minecraft.world.item.crafting.RecipeType.SMELTING)==100,"Wood/sapling fuel");
            craft(h,NetherVegetation.DUSKROOT_LOG.get().asItem(),NetherVegetation.DUSKROOT_PLANKS.get().asItem(),4,false);
            craft(h,NetherVegetation.STRIPPED_DUSKROOT_LOG.get().asItem(),NetherVegetation.DUSKROOT_PLANKS.get().asItem(),4,false);
            craft(h,NetherVegetation.DUSKROOT_PLANKS.get().asItem(),Items.STICK,4,true);
            h.assertTrue(NetherVegetation.DUSKROOT_LOG.get().defaultBlockState().getFlammability(level,origin,Direction.UP)>0,"Wood fire property");
            pass(h,"survival planting; dark random growth; real axe three axes; leaf drops sample2048 seeds="+seeds+" sticks="+sticks+"; decay; two flowers bone meal; recipes/fuel/light");
        } finally {previous.forEach((p,s)->level.setBlock(p,s,2));}
    }
    private static void craft(GameTestHelper h,Item input,Item output,int count,boolean vertical) {
        var menu=new net.minecraft.world.inventory.AbstractContainerMenu(null,-1){public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player p,int slot){return ItemStack.EMPTY;}public boolean stillValid(net.minecraft.world.entity.player.Player p){return true;}};
        var grid=new net.minecraft.world.inventory.TransientCraftingContainer(menu,2,2);grid.setItem(0,new ItemStack(input));if(vertical)grid.setItem(2,new ItemStack(input));
        var recipe=h.getLevel().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,grid,h.getLevel()).orElseThrow();var result=recipe.assemble(grid,h.getLevel().registryAccess());
        h.assertTrue(result.is(output)&&result.getCount()==count,"Wood recipe output");
    }
    private static void pass(GameTestHelper h,String detail){org.slf4j.LoggerFactory.getLogger(NetherVegetationGameTests.class).info("NETHER_G11C_GAME_PASS {}",detail);h.succeed();}
}
