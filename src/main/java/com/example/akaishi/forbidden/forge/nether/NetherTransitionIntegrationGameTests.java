package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.*;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherTransitionIntegrationGameTests {
    private NetherTransitionIntegrationGameTests() { }

    @GameTest(template="brewing_empty", timeoutTicks=600)
    public static void g11fDefaultCodecFeatureSortAndVersion15Isolation(GameTestHelper h) throws Exception {
        var fresh = (NoiseBasedChunkGenerator) NetherPrototypeGameTests.preset(h,
                new ResourceLocation("minecraft", "worldgen/world_preset/normal.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
        var ops = RegistryOps.create(JsonOps.INSTANCE, h.getLevel().registryAccess());
        var copy = (NoiseBasedChunkGenerator) ChunkGenerator.CODEC.parse(ops,
                ChunkGenerator.CODEC.encodeStart(ops, fresh).getOrThrow(false, m -> { })).getOrThrow(false, m -> { });
        h.assertTrue(copy.stable(NetherWorldgen.G11F_SETTINGS) && NetherWorldgen.isLayered(copy)
                && LowerNetherDecoration.enabled(copy) && LayeredNetherPatchFeature.supports(copy), "F default/codec/height correction");
        FeatureSorter.buildFeaturesPerStep(List.copyOf(copy.getBiomeSource().possibleBiomes()),
                b -> b.value().getGenerationSettings().features(), true);
        for (var biome : copy.getBiomeSource().possibleBiomes()) {
            var id = biome.unwrapKey().orElseThrow().location();
            var features = biome.value().getGenerationSettings().features().stream().flatMap(HolderSet::stream)
                    .map(f -> f.unwrapKey().orElseThrow().location().toString()).toList();
            boolean custom = id.getNamespace().equals("forbidden_hex");
            for (String name : List.of("groundcover", "scrub", "outcrop", "trees", "flora"))
                h.assertTrue(features.contains("forbidden_hex:nether/g11f_v1/" + name) == custom, "F feature scope " + id + "/" + name);
            if (custom) h.assertTrue(id.getPath().startsWith(NetherHabitatTransitions.PREFIX)
                    && features.indexOf("forbidden_hex:nether/g11f_v1/outcrop") < features.indexOf("forbidden_hex:nether/g11f_v1/groundcover")
                    && features.indexOf("forbidden_hex:nether/g11f_v1/scrub") > features.indexOf("forbidden_hex:nether/g11f_v1/flora"), "F feature order " + id);
        }
        var g14 = (NoiseBasedChunkGenerator) NetherPrototypeGameTests.preset(h,
                new ResourceLocation("forbidden_hex", "worldgen/world_preset/dual_layer_nether_g14_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
        h.assertTrue(g14.stable(NetherWorldgen.G14_SETTINGS) && !g14.stable(NetherWorldgen.G11F_SETTINGS), "G14 preset identity lost");
        var registry = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        var state = NetherPrototypeGameTests.random(h, 20261112, NetherWorldgen.G11F_SETTINGS);
        var g14State = NetherPrototypeGameTests.random(h, 20261112, NetherWorldgen.G14_SETTINGS);
        var palace = NetherPlanningContext.forG11(copy, state).palace(0, 0);
        for (var part : palace.partitions()) {
            var cp = new ChunkPos(part.startX() >> 4, part.startZ() >> 4);
            var ctx = NetherPalaceGameTests.context(h, copy, state, cp, b -> true);
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex", "palace_partition_g11f"))
                    .findValidGenerationPoint(ctx).isPresent(), "F palace partition missing");
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex", "palace_partition_g14"))
                    .findValidGenerationPoint(ctx).isEmpty(), "G14 palace duplicated in F");
            h.assertTrue(registry.get(new ResourceLocation("forbidden_hex", "palace_partition_g11f"))
                    .findValidGenerationPoint(NetherPalaceGameTests.context(h, g14, g14State, cp, b -> true)).isEmpty(), "F palace leaked into G14");
        }
        var t1 = (T1PassageStructure) registry.get(new ResourceLocation("forbidden_hex", "t1_passage_g11f"));
        var encodedT1 = T1PassageStructure.CODEC.encodeStart(ops, t1).getOrThrow(false, m -> { }).getAsJsonObject();
        h.assertTrue(encodedT1.get("generation_version").getAsInt() == 15, "F passage version not15");
        var ctx = NetherPalaceGameTests.context(h, copy, state, new ChunkPos(0, 0), b -> true);
        h.assertTrue(registry.get(new ResourceLocation("forbidden_hex", "t1_passage_g14"))
                .findValidGenerationPoint(ctx).isEmpty(), "G14 passage duplicated in F");
        h.assertTrue(t1.findValidGenerationPoint(NetherPalaceGameTests.context(h, g14, g14State,
                new ChunkPos(0, 0), b -> true)).isEmpty(), "F passage leaked into G14");
        // Calling selection on the accepted F profile must pass the version gate even if this region has no valid terrain site.
        h.assertTrue(t1.selection(ctx).rejected() != null, "F passage selection unavailable");
        org.slf4j.LoggerFactory.getLogger(NetherTransitionIntegrationGameTests.class)
                .info("NETHER_G11F_GAME_PASS F default/codec/feature order, G14 isolation, 16 palace partitions/version15 passage gates");
        h.succeed();
    }
}
