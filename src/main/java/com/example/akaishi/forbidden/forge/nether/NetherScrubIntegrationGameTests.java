package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.RegistryOps;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Candidate-only version/default integration checks; existing D contracts remain unchanged. */
@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherScrubIntegrationGameTests {
    private NetherScrubIntegrationGameTests() { }

    @GameTest(template="brewing_empty", timeoutTicks=600)
    public static void g11eDefaultCodecFeatureSortAndStructureVersionIsolation(GameTestHelper h) throws Exception {
        var gen=(NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("forbidden_hex",
                "worldgen/world_preset/dual_layer_nether_g11e_v1.json")).createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
        var ops=RegistryOps.create(JsonOps.INSTANCE,h.getLevel().registryAccess());
        var copy=(NoiseBasedChunkGenerator)ChunkGenerator.CODEC.parse(ops,ChunkGenerator.CODEC.encodeStart(ops,gen)
                .getOrThrow(false,m->{})).getOrThrow(false,m->{});
        h.assertTrue(copy.stable(NetherWorldgen.G11E_SETTINGS)&&NetherWorldgen.isLayered(copy)
                &&LowerNetherDecoration.enabled(copy),"E default/codec/lower-height identity");
        FeatureSorter.buildFeaturesPerStep(List.copyOf(copy.getBiomeSource().possibleBiomes()),
                b->b.value().getGenerationSettings().features(),true);
        for(var biome:copy.getBiomeSource().possibleBiomes()) {
            var id=biome.unwrapKey().orElseThrow().location();
            var features=biome.value().getGenerationSettings().features().stream().flatMap(HolderSet::stream)
                    .map(f->f.unwrapKey().orElseThrow().location().toString()).toList();
            boolean custom=id.getNamespace().equals("forbidden_hex");
            h.assertTrue(features.contains("forbidden_hex:nether/g11e_v1/groundcover")==custom
                    &&features.contains("forbidden_hex:nether/g11e_v1/outcrop")==custom
                    &&features.contains("forbidden_hex:nether/g11e_v1/scrub")==custom,"E habitat scope "+id);
            if(custom)h.assertTrue(id.getPath().startsWith("nether/g11e_v1/")
                    &&features.contains("forbidden_hex:nether/g11e_v1/trees")
                    &&features.contains("forbidden_hex:nether/g11e_v1/flora")
                    &&features.indexOf("forbidden_hex:nether/g11e_v1/outcrop")<features.indexOf("forbidden_hex:nether/g11e_v1/groundcover")
                    &&features.indexOf("forbidden_hex:nether/g11e_v1/scrub")>features.indexOf("forbidden_hex:nether/g11e_v1/flora"),"E feature order/vegetation "+id);
        }
        var old=(NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("forbidden_hex","worldgen/world_preset/dual_layer_nether_g11d_v1.json")).createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
        for(var biome:old.getBiomeSource().possibleBiomes())
            h.assertTrue(biome.value().getGenerationSettings().features().stream().flatMap(HolderSet::stream)
                    .noneMatch(f->f.unwrapKey().orElseThrow().location().getPath().contains("g11e")),"D gained E decorations");
        var registry=h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        var state=NetherPrototypeGameTests.random(h,20261112,NetherWorldgen.G11E_SETTINGS);
        var oldState=NetherPrototypeGameTests.random(h,20261112,NetherWorldgen.G11D_SETTINGS);
        var palace=NetherPlanningContext.forG11(copy,state).palace(0,0);
        for(var part:palace.partitions()) {
            var cp=new net.minecraft.world.level.ChunkPos(part.startX() >> 4,part.startZ() >> 4);
            var ctx=NetherPalaceGameTests.context(h,copy,state,cp,b->true);
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex","palace_partition_g11e"))
                    .findValidGenerationPoint(ctx).isPresent(),"E palace disappeared");
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex","palace_partition_g11d"))
                    .findValidGenerationPoint(ctx).isEmpty(),"D palace duplicated in E");
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex","palace_partition_g11e"))
                    .findValidGenerationPoint(NetherPalaceGameTests.context(h,old,oldState,cp,b->true)).isEmpty(),"E palace leaked into D");
        }
        for(var supplier:NetherGroundcover.all()) {
            var block=supplier.get();var blockState=block.defaultBlockState();
            h.assertTrue(!blockState.isRandomlyTicking()&&!(block instanceof BonemealableBlock)
                    &&!(block instanceof EntityBlock)&&ForgeHooks.getBurnTime(new ItemStack(block),RecipeType.SMELTING)==0,
                    "Decoration acquired ticking/bonemeal/block entity/fuel behavior "+block);
        }
        org.slf4j.LoggerFactory.getLogger(NetherScrubIntegrationGameTests.class)
                .info("NETHER_G11E_GAME_PASS default codec, feature sort, old D opt-out, version14 palace, static no-resource decorations");
        h.succeed();
    }
}
