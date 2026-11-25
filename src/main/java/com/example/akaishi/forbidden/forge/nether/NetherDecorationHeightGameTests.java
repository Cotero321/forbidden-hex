package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.LowerNetherDecoration;
import com.example.akaishi.forbidden.nether.worldgen.PlannedNetherBiomeSource;
import com.mojang.serialization.JsonOps;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherDecorationHeightGameTests {
    private NetherDecorationHeightGameTests() { }
    static NoiseBasedChunkGenerator generator(GameTestHelper h) throws Exception {
        return (NoiseBasedChunkGenerator) NetherPrototypeGameTests.preset(h,
                new ResourceLocation("forbidden_hex", "worldgen/world_preset/dual_layer_nether_g11b_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11bDefaultCodecAndLegacyOptOut(GameTestHelper h) throws Exception {
        var fresh=generator(h); var old=NetherPatchGameTests.generator(h);
        h.assertTrue(LowerNetherDecoration.enabled(fresh)&&!LowerNetherDecoration.enabled(old),"Legacy G11a changed");
        h.assertTrue(!((PlannedNetherBiomeSource)old.getBiomeSource()).lowerFeatureHeight128(),"Missing field must default false");
        var normal=(NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,
                new ResourceLocation("minecraft","worldgen/world_preset/normal.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
        h.assertTrue(LowerNetherDecoration.enabled(normal),"Normal preset did not enable G11b by default");
        var ops=RegistryOps.create(JsonOps.INSTANCE,h.getLevel().registryAccess());
        var encoded=ChunkGenerator.CODEC.encodeStart(ops,fresh).getOrThrow(false,m->{});
        var copy=ChunkGenerator.CODEC.parse(ops,encoded).getOrThrow(false,m->{});
        h.assertTrue(LowerNetherDecoration.enabled(copy),"Serialized G11b lost flag");
        h.assertTrue(fresh.getGenDepth()==256&&old.getGenDepth()==256,"Whole generator height changed");
        h.assertTrue(!LowerNetherDecoration.enabled(NetherPrototypeGameTests.vanilla(h)),"Vanilla changed");
        h.assertTrue(!LowerNetherDecoration.enabled(new NoiseBasedChunkGenerator(fresh.getBiomeSource(),
                NetherPrototypeGameTests.vanilla(h).generatorSettings())),"Source flag alone enabled correction");
        pass(h,"codec/default/legacy256/vanilla128");
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11bActualLowerPlacementAnchorsAndUpperExclusions(GameTestHelper h) throws Exception {
        var fresh=generator(h); var old=NetherPatchGameTests.generator(h); var vanilla=NetherPrototypeGameTests.vanilla(h);
        var fixture=new Fixture(h,BlockPos.ZERO,Blocks.NETHERRACK.defaultBlockState());
        var registry=h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        var features=new HashSet<PlacedFeature>();
        for(var key:List.of(Biomes.NETHER_WASTES,Biomes.SOUL_SAND_VALLEY,Biomes.CRIMSON_FOREST,Biomes.WARPED_FOREST,Biomes.BASALT_DELTAS))
            for(var step:registry.getOrThrow(key).getGenerationSettings().features())
                step.forEach(holder->features.add(holder.value()));
        int ranges=0,samples=0;
        for(var feature:features){
            var next=new PlacementContext(fixture.world,fresh,Optional.of(feature));
            var previous=new PlacementContext(fixture.world,old,Optional.of(feature));
            var control=new PlacementContext(fixture.world,vanilla,Optional.of(feature));
            h.assertTrue(next.getGenDepth()==128&&previous.getGenDepth()==256&&control.getGenDepth()==128,"Incorrect feature height context");
            h.assertTrue(VerticalAnchor.belowTop(1).resolveY(next)==126&&VerticalAnchor.belowTop(1).resolveY(previous)==254,"Top anchor not corrected");
            for(var modifier:feature.placement())if(modifier instanceof HeightRangePlacement){
                ranges++;
                for(int seed=0;seed<64;seed++){
                    var actual=modifier.getPositions(next,RandomSource.create(seed),BlockPos.ZERO).toList();
                    var expected=modifier.getPositions(control,RandomSource.create(seed),BlockPos.ZERO).toList();
                    h.assertTrue(actual.equals(expected)&&actual.stream().allMatch(p->p.getY()>=0&&p.getY()<128),"Real height modifier differs from vanilla128");
                    samples+=actual.size();
                }
            }
        }
        var placed=h.getLevel().registryAccess().registryOrThrow(Registries.PLACED_FEATURE);
        var upper=placed.get(new ResourceLocation("forbidden_hex","nether/g11_v1/floor"));
        h.assertTrue(new PlacementContext(fixture.world,fresh,Optional.of(upper)).getGenDepth()==256,"Upper patch height was clipped");
        var overworld=placed.get(new ResourceLocation("minecraft","ore_coal_upper"));
        h.assertTrue(new PlacementContext(fixture.world,fresh,Optional.of(overworld)).getGenDepth()==256,"Unrelated vanilla feature clipped");
        h.assertTrue(new PlacementContext(fixture.world,fresh,Optional.empty()).getGenDepth()==256,"Inline feature clipped");
        h.assertTrue(features.size()>20&&ranges>10&&samples>640,"Empty placement coverage");
        pass(h,"lowerFeatures="+features.size()+" actualHeightModifiers="+ranges+" samples="+samples+" upper/inline/unrelated unchanged");
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11bNaturalFungusCeilingAndPlantedRegression(GameTestHelper h) throws Exception {
        var fresh=generator(h); var old=NetherPatchGameTests.generator(h); var vanilla=NetherPrototypeGameTests.vanilla(h);
        var registry=h.getLevel().registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        int oldTall=0,checks=0;
        for(var species:List.of("crimson","warped")){
            var natural=registry.get(new ResourceLocation("minecraft",species+"_fungus"));
            var planted=registry.get(new ResourceLocation("minecraft",species+"_fungus_planted"));
            var base=species.equals("crimson")?Blocks.CRIMSON_NYLIUM:Blocks.WARPED_NYLIUM;
            var origin=new BlockPos(-32,113,-32);
            for(int seed=0;seed<64;seed++){
                var a=new Fixture(h,origin,base.defaultBlockState());
                var b=new Fixture(h,origin,base.defaultBlockState());
                var c=new Fixture(h,origin,base.defaultBlockState());
                boolean got=natural.place(a.world,fresh,RandomSource.create(seed),origin);
                boolean expected=natural.place(b.world,vanilla,RandomSource.create(seed),origin);
                natural.place(c.world,old,RandomSource.create(seed),origin);
                h.assertTrue(got==expected&&a.writes.equals(b.writes),"Natural fungus differs from original128");
                h.assertTrue(a.writes.keySet().stream().noneMatch(p->p.getY()>=127),"Natural fungus reached divider");
                if(c.writes.keySet().stream().anyMatch(p->p.getY()>=127))oldTall++;
                if(seed<8){
                    var d=new Fixture(h,origin,base.defaultBlockState());
                    var e=new Fixture(h,origin,base.defaultBlockState());
                    boolean pd=planted.place(d.world,fresh,RandomSource.create(seed),origin);
                    boolean pe=planted.place(e.world,old,RandomSource.create(seed),origin);
                    h.assertTrue(pd==pe&&d.writes.equals(e.writes),"Player-planted fungus changed");
                    var upperOrigin=new BlockPos(-32,145,-32);
                    var f=new Fixture(h,upperOrigin,base.defaultBlockState());
                    var g=new Fixture(h,upperOrigin,base.defaultBlockState());
                    boolean uf=natural.place(f.world,fresh,RandomSource.create(seed),upperOrigin);
                    boolean ug=natural.place(g.world,old,RandomSource.create(seed),upperOrigin);
                    h.assertTrue(uf==ug&&f.writes.equals(g.writes)&&uf,"Natural upper fungus changed or empty comparison");
                }
                checks++;
            }
        }
        h.assertTrue(oldTall>0,"Missing height-expansion counterexample");
        pass(h,"naturalFungus="+checks+" oldTallCounterexamples="+oldTall+" plantedComparisons=16 upperComparisons=16");
    }

    static final class Fixture {
        final Map<BlockPos,BlockState> writes=new HashMap<>();
        final WorldGenLevel world;
        Fixture(GameTestHelper h,BlockPos origin,BlockState base){
            InvocationHandler handler=(proxy,method,args)->{
                String name=method.getName();
                if(name.equals("getBlockState"))return writes.getOrDefault((BlockPos)args[0],args[0].equals(origin.below())?base:Blocks.AIR.defaultBlockState());
                if(name.equals("setBlock")){writes.put(((BlockPos)args[0]).immutable(),(BlockState)args[1]);return true;}
                if(name.equals("destroyBlock")){writes.put(((BlockPos)args[0]).immutable(),Blocks.AIR.defaultBlockState());return true;}
                if(name.equals("registryAccess"))return h.getLevel().registryAccess();
                if(name.equals("getMinBuildHeight"))return 0;
                if(name.equals("getHeight")&&args==null||name.equals("getMaxBuildHeight"))return 256;
                if(name.equals("getFluidState"))return ((WorldGenLevel)proxy).getBlockState((BlockPos)args[0]).getFluidState();
                if(name.equals("isStateAtPosition")){
                    @SuppressWarnings("unchecked") var predicate=(java.util.function.Predicate<BlockState>)args[1];
                    return predicate.test(((WorldGenLevel)proxy).getBlockState((BlockPos)args[0]));
                }
                if(method.isDefault())return InvocationHandler.invokeDefault(proxy,method,args==null?new Object[0]:args);
                throw new AssertionError("Unexpected height fixture operation "+method);
            };
            world=(WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},handler);
        }
    }
    private static void pass(GameTestHelper h,String detail){
        org.slf4j.LoggerFactory.getLogger(NetherDecorationHeightGameTests.class).info("NETHER_G11B_GAME_PASS {}",detail);h.succeed();
    }
}
