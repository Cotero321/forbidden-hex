package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.LowerNetherDecoration;
import com.example.akaishi.forbidden.nether.worldgen.LowerNetherWriteCeiling;
import com.example.akaishi.forbidden.nether.worldgen.PlannedNetherBiomeSource;
import com.mojang.serialization.JsonOps;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Lower vanilla features (and inline features nested in them) never write into the upper layer. */
@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherWriteCeilingGameTests {
    private NetherWriteCeilingGameTests() { }

    static NoiseBasedChunkGenerator preset(GameTestHelper h, String ns, String path) throws Exception {
        return (NoiseBasedChunkGenerator) NetherPrototypeGameTests.preset(h, new ResourceLocation(ns, path))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void writeCeilingOptInCodecAndLegacyOptOut(GameTestHelper h) throws Exception {
        var g10=preset(h,"forbidden_hex","worldgen/world_preset/dual_layer_nether_g10_v1.json");
        var g14=preset(h,"forbidden_hex","worldgen/world_preset/dual_layer_nether_g14_v1.json");
        var normal=preset(h,"minecraft","worldgen/world_preset/normal.json");
        h.assertTrue(LowerNetherDecoration.writeCeilingEnabled(g10)&&LowerNetherDecoration.writeCeilingEnabled(g14)
                &&LowerNetherDecoration.writeCeilingEnabled(normal),"New-world presets did not opt in");
        // Saved sources without the field must keep their original output.
        for(var legacy:List.of("dual_layer_nether_g11_v1","dual_layer_nether_g11b_v1","dual_layer_nether_g11c_v1",
                "dual_layer_nether_g11d_v1","dual_layer_nether_g11e_v1","dual_layer_nether_g11f_v1")){
            var old=preset(h,"forbidden_hex","worldgen/world_preset/"+legacy+".json");
            h.assertTrue(!LowerNetherDecoration.writeCeilingEnabled(old)
                    &&!((PlannedNetherBiomeSource)old.getBiomeSource()).lowerWriteCeiling128(),"Legacy preset opted in "+legacy);
        }
        // G10 gains only the new field; the older anchor clamp stays off there.
        h.assertTrue(!LowerNetherDecoration.enabled(g10)&&LowerNetherDecoration.enabled(g14),"Anchor clamp flag changed");
        var ops=RegistryOps.create(JsonOps.INSTANCE,h.getLevel().registryAccess());
        for(var gen:List.of(g10,g14)){
            var copy=ChunkGenerator.CODEC.parse(ops,ChunkGenerator.CODEC.encodeStart(ops,gen).getOrThrow(false,m->{})).getOrThrow(false,m->{});
            h.assertTrue(LowerNetherDecoration.writeCeilingEnabled(copy),"Serialized source lost write ceiling");
        }
        h.assertTrue(!LowerNetherDecoration.writeCeilingEnabled(NetherPrototypeGameTests.vanilla(h)),"Vanilla changed");
        h.assertTrue(!LowerNetherDecoration.writeCeilingEnabled(new NoiseBasedChunkGenerator(g10.getBiomeSource(),
                NetherPrototypeGameTests.vanilla(h).generatorSettings())),"Source flag alone enabled ceiling");
        pass(h,"optIn=g10/g14/normal legacy6=off codec=kept vanilla=off");
    }

    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void lowerScopeBlocksUpperWritesAndNestedInherits(GameTestHelper h) throws Exception {
        var fresh=preset(h,"forbidden_hex","worldgen/world_preset/dual_layer_nether_g10_v1.json");
        var old=preset(h,"forbidden_hex","worldgen/world_preset/dual_layer_nether_g11_v1.json");
        var placed=h.getLevel().registryAccess().registryOrThrow(Registries.PLACED_FEATURE);
        var mushroom=placed.get(new ResourceLocation("minecraft","red_mushroom_nether"));
        var upper=placed.get(new ResourceLocation("forbidden_hex","nether/g11_v1/floor"));
        h.assertTrue(mushroom!=null&&upper!=null,"Missing reference features");
        var inline=new PlacedFeature(Holder.direct(new ConfiguredFeature<>(Feature.SIMPLE_BLOCK,
                new SimpleBlockConfiguration(BlockStateProvider.simple(Blocks.NETHERRACK)))),List.of());

        var lower=run(h,fresh,mushroom,inline);
        h.assertTrue(lower.keySet().stream().allMatch(p->p.getY()<128)&&lower.size()==8,"Lower scope wrote upper layer "+lower.keySet());
        var legacy=run(h,old,mushroom,inline);
        h.assertTrue(legacy.size()==16&&legacy.keySet().stream().anyMatch(p->p.getY()>=128),"Missing legacy counterexample");
        var up=run(h,fresh,upper,inline);
        h.assertTrue(up.size()==16,"Upper feature was clipped");
        var none=run(h,fresh,null,inline);
        h.assertTrue(none.size()==16,"Inline-only placement was clipped");

        // A placement that never returned must not leak scope into the next chunk.
        LowerNetherWriteCeiling.enter(new PlacementContext(fixture(h,new HashMap<>()),fresh,Optional.of(mushroom)));
        h.assertTrue(LowerNetherWriteCeiling.active(),"Scope did not open");
        LowerNetherWriteCeiling.reset();
        h.assertTrue(!LowerNetherWriteCeiling.active(),"Reset left scope open");
        pass(h,"lower=8/16 legacy=16 upper=16 inline=16 reset=closed");
    }

    /** Writes y=120..135 through a real nested PlacedFeature inside the given top-level scope. */
    private static Map<BlockPos,BlockState> run(GameTestHelper h, ChunkGenerator gen, PlacedFeature top, PlacedFeature inline) {
        var writes=new HashMap<BlockPos,BlockState>();
        var world=fixture(h,writes);
        LowerNetherWriteCeiling.reset();
        if(top!=null)LowerNetherWriteCeiling.enter(new PlacementContext(world,gen,Optional.of(top)));
        boolean scoped=LowerNetherWriteCeiling.active();
        for(int y=120;y<136;y++){
            inline.place(world,gen,RandomSource.create(y),new BlockPos(3,y,3));
            h.assertTrue(LowerNetherWriteCeiling.active()==scoped,"Nested placement changed scope");
        }
        if(top!=null)LowerNetherWriteCeiling.exit();
        h.assertTrue(!LowerNetherWriteCeiling.active(),"Scope leaked after exit");
        return writes;
    }

    /** Mirrors WorldGenRegion: Feature.place consults ensureCanWrite before any setBlock. */
    private static WorldGenLevel fixture(GameTestHelper h, Map<BlockPos,BlockState> writes) {
        InvocationHandler handler=(proxy,method,args)->{
            String name=method.getName();
            if(name.equals("ensureCanWrite"))return !LowerNetherWriteCeiling.blocks((BlockPos)args[0]);
            if(name.equals("setBlock")){writes.put(((BlockPos)args[0]).immutable(),(BlockState)args[1]);return true;}
            if(name.equals("getBlockState"))return writes.getOrDefault((BlockPos)args[0],Blocks.AIR.defaultBlockState());
            if(name.equals("registryAccess"))return h.getLevel().registryAccess();
            if(name.equals("getMinBuildHeight"))return 0;
            if(name.equals("getHeight")&&args==null||name.equals("getMaxBuildHeight"))return 256;
            if(name.equals("getFluidState"))return ((WorldGenLevel)proxy).getBlockState((BlockPos)args[0]).getFluidState();
            if(method.isDefault())return InvocationHandler.invokeDefault(proxy,method,args==null?new Object[0]:args);
            throw new AssertionError("Unexpected write-ceiling fixture operation "+method);
        };
        return (WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},handler);
    }

    private static void pass(GameTestHelper h,String detail){
        org.slf4j.LoggerFactory.getLogger(NetherWriteCeilingGameTests.class).info("NETHER_WRITE_CEILING_GAME_PASS {}",detail);h.succeed();
    }
}
