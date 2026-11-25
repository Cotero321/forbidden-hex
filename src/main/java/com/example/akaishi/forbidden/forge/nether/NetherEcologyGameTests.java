package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.worldgen.EcologicalNetherBiomeSource;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class NetherEcologyGameTests {
    private NetherEcologyGameTests() { }

    static NoiseBasedChunkGenerator generator(GameTestHelper helper) throws Exception {
        return (NoiseBasedChunkGenerator) NetherPrototypeGameTests.preset(helper,
                new ResourceLocation("forbidden_hex", "worldgen/world_preset/dual_layer_nether_g06_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void versionedCodecAndStrictSourcePairing(GameTestHelper helper) throws Exception {
        var generator = generator(helper);
        var ops = RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess());
        var json = ChunkGenerator.CODEC.encodeStart(ops, generator).getOrThrow(false, message -> { });
        var copy = (NoiseBasedChunkGenerator) ChunkGenerator.CODEC.parse(ops, json).getOrThrow(false, message -> { });
        helper.assertTrue(copy.stable(NetherWorldgen.G06_SETTINGS) && copy.getBiomeSource() instanceof EcologicalNetherBiomeSource,
                "G06 codec did not preserve its explicit version/source");
        helper.assertTrue(copy.getBiomeSource().possibleBiomes().size() == 13, "G06 possibleBiomes must contain 5 upper and 8 lower");
        helper.assertTrue(NetherWorldgen.isLayered(copy)
                && NetherWorldgen.lowerCarvingHeight(copy, NetherTerrainGameTests.HEIGHT).getHeight() == 128,
                "G06 did not keep lower carving context");
        var old = NetherTerrainGameTests.generator(helper);
        helper.assertTrue(NetherWorldgen.isLayered(old), "G05 saved generator lost its compatibility guard");
        helper.assertTrue(!NetherWorldgen.isLayered(new NoiseBasedChunkGenerator(copy.getBiomeSource(), old.generatorSettings()))
                && !NetherWorldgen.isLayered(new NoiseBasedChunkGenerator(old.getBiomeSource(), copy.generatorSettings())),
                "Cross-version source/settings mismatch gained carving/SAN privileges");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void climateCoverageLayerBoundaryAndLowerProjection(GameTestHelper helper) throws Exception {
        var source = (EcologicalNetherBiomeSource) generator(helper).getBiomeSource();
        Map<String, Integer> upper = new java.util.TreeMap<>(), lower = new java.util.TreeMap<>();
        for (long seed : NetherTerrainGameTests.SEEDS) {
            var state = NetherPrototypeGameTests.random(helper, seed, NetherWorldgen.G06_SETTINGS);
            var old = NetherPrototypeGameTests.random(helper, seed, NetherWorldgen.G05_SETTINGS);
            for (int x = -4096; x <= 4096; x += 64) for (int z = -4096; z <= 4096; z += 64) {
                var p = state.sampler().sample(x >> 2, 32, z >> 2);
                var high = source.select(32, p);
                var low = source.select(31, p);
                String hi = high.unwrapKey().orElseThrow().location().toString();
                String lo = low.unwrapKey().orElseThrow().location().toString();
                helper.assertTrue(!hi.startsWith("minecraft:") && !hi.endsWith("caverns") && !hi.endsWith("rifts") && !hi.endsWith("caves"), "Lower biome above quartY32");
                helper.assertTrue(!lo.equals(hi), "Upper biome below quartY32");
                helper.assertTrue(low.equals(source.select(31, new Climate.TargetPoint(p.temperature(), p.humidity(),
                        Long.MAX_VALUE, Long.MIN_VALUE, 123456789L, -123456789L))), "Upper climate channels changed lower selection");
                helper.assertTrue(high.equals(source.getNoiseBiome(x >> 2, 63, z >> 2, state.sampler())), "Upper selection changes with altitude");
                upper.merge(hi, 1, Integer::sum); lower.merge(lo, 1, Integer::sum);
                var context = new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x, 160, z);
                helper.assertTrue(state.router().depth().compute(context) == old.router().depth().compute(context)
                        && state.router().finalDensity().compute(context) == old.router().finalDensity().compute(context), "G06 changed frozen G05 terrain fields");
            }
        }
        helper.assertTrue(upper.size() == 5 && lower.size() == 8, "Unreachable G06 biome: " + upper + " / " + lower);
        org.slf4j.LoggerFactory.getLogger(NetherEcologyGameTests.class).info("G06_CLIMATE upper={} lower={}", upper, lower);
        helper.succeed();
    }

    /** Coarse site search is noise-only; final material checks below use actual surfaced chunks. */
    static Map<String, BlockPos> sites(EcologicalNetherBiomeSource source, net.minecraft.world.level.levelgen.RandomState state) {
        Map<String, BlockPos> result = new LinkedHashMap<>();
        for (int x = -4096; x <= 4096 && result.size() < 13; x += 64) for (int z = -4096; z <= 4096; z += 64) {
            for (int qy : new int[]{16, 40}) {
                var b = source.getNoiseBiome(x >> 2, qy, z >> 2, state.sampler());
                String id = b.unwrapKey().orElseThrow().location().toString();
                if (result.containsKey(id)) continue;
                boolean interior = true;
                for (int dx : new int[]{-8, 8}) for (int dz : new int[]{-8, 8}) {
                    interior &= b.equals(source.getNoiseBiome((x + dx) >> 2, qy, (z + dz) >> 2, state.sampler()));
                }
                if (interior) result.put(id, new BlockPos(x, qy << 2, z));
            }
        }
        return result;
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 1200)
    public static void surfacedSoilThicknessDeepRockAndProtectedDivider(GameTestHelper helper) throws Exception {
        var gen = generator(helper);
        var state = NetherPrototypeGameTests.random(helper, NetherTerrainGameTests.SEED, NetherWorldgen.G06_SETTINGS);
        var sites = sites((EcologicalNetherBiomeSource) gen.getBiomeSource(), state);
        helper.assertTrue(sites.size() == 13, "Missing interior biome sites");
        Map<String, Integer> materials = new java.util.TreeMap<>();
        int soilColumns = 0;
        for (var site : sites.entrySet()) {
            if (site.getKey().startsWith("minecraft:")) continue;
            var chunk = NetherPrototypeGameTests.fill(helper, gen, state, new ChunkPos(site.getValue()));
            NetherPrototypeGameTests.surface(helper, gen, state, chunk);
            var pos = chunk.getPos();
            for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                helper.assertTrue(chunk.getBlockState(new BlockPos(x, 127, z)).is(Blocks.BEDROCK), "G06 divider breached");
                helper.assertTrue(chunk.getBlockState(new BlockPos(x, 128, z)).is(NetherTerrainBlocks.CINDERSTONE.get()), "Deep upper rock is not cinderstone");
                helper.assertTrue(chunk.getBlockState(new BlockPos(x, 255, z)).isAir(), "G06 second ceiling");
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                var surface = chunk.getBlockState(new BlockPos(x, top, z));
                // ProtoChunk heightmap may be lazily initialized; obtain the noise height on demand.
                if (surface.isAir()) top = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, NetherTerrainGameTests.HEIGHT, state) - 1;
                surface = chunk.getBlockState(new BlockPos(x, top, z));
                if (surface.is(NetherTerrainBlocks.ASHEN_TURF.get())) {
                    int depth = 0;
                    while (chunk.getBlockState(new BlockPos(x, top - depth - 1, z)).is(NetherTerrainBlocks.ASH_SOIL.get())) depth++;
                    helper.assertTrue(depth >= 3 && depth <= 6, "Grass soil thickness outside 3..6: " + depth);
                    soilColumns++;
                }
                for (int y = 5; y < 256; y++) {
                    var b = chunk.getBlockState(new BlockPos(x, y, z));
                    if (y >= 128 && !b.isAir()) helper.assertTrue(b.is(BlockTags.create(new ResourceLocation("forbidden_hex", "nether_terrain")))
                            && b.getFluidState().isEmpty(), "Unexpected upper material " + b);
                    String id = BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString();
                    if (id.startsWith("forbidden_hex:")) materials.merge(id, 1, Integer::sum);
                }
            }
        }
        helper.assertTrue(soilColumns > 100, "No substantial real turf/soil sample");
        for (var block : NetherTerrainBlocks.all()) if (block != NetherTerrainBlocks.CINDER_SAND) {
            helper.assertTrue(materials.getOrDefault(BuiltInRegistries.BLOCK.getKey(block.get()).toString(), 0) > 0,
                    "Terrain block never surfaced: " + block.getId());
        }
        org.slf4j.LoggerFactory.getLogger(NetherEcologyGameTests.class).info("G06_SURFACE turfColumns={} materials={}", soilColumns, materials);
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 200)
    public static void terrainToolsTurfLootAndNoAncientDebrisHostLeak(GameTestHelper helper) {
        var silk = new ItemStack(Items.DIAMOND_SHOVEL); silk.enchant(Enchantments.SILK_TOUCH, 1);
        var turf = NetherTerrainBlocks.ASHEN_TURF.get().defaultBlockState();
        var normal = Block.getDrops(turf, helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null, null, new ItemStack(Items.IRON_SHOVEL));
        var special = Block.getDrops(turf, helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null, null, silk);
        helper.assertTrue(normal.size() == 1 && normal.get(0).is(NetherTerrainBlocks.ASH_SOIL.get().asItem())
                && special.size() == 1 && special.get(0).is(NetherTerrainBlocks.ASHEN_TURF.get().asItem()), "Turf silk/ordinary loot differs from contract");
        helper.assertTrue(!new ItemStack(Items.WOODEN_PICKAXE).isCorrectToolForDrops(NetherTerrainBlocks.PALE_SOULSTONE.get().defaultBlockState())
                && new ItemStack(Items.STONE_PICKAXE).isCorrectToolForDrops(NetherTerrainBlocks.PALE_SOULSTONE.get().defaultBlockState()), "Pale soulstone tier incorrect");
        helper.assertTrue(!new ItemStack(Items.STONE_PICKAXE).isCorrectToolForDrops(NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState())
                && new ItemStack(Items.IRON_PICKAXE).isCorrectToolForDrops(NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState()), "Scree tier incorrect");
        for (var block : NetherTerrainBlocks.all()) {
            helper.assertTrue(!block.get().defaultBlockState().is(BlockTags.BASE_STONE_NETHER), "Terrain became an unbounded ancient debris host");
            helper.assertTrue(block.get().defaultBlockState().is(BlockTags.create(new ResourceLocation("minecraft", "nether_carver_replaceables"))), "Carver cannot replace new lower rock");
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 1200)
    public static void soilAtBiomeTransitionsAndThinCaveRoofs(GameTestHelper helper) throws Exception {
        var gen = generator(helper);
        var state = NetherPrototypeGameTests.random(helper, NetherTerrainGameTests.SEED, NetherWorldgen.G06_SETTINGS);
        var source = gen.getBiomeSource();
        var manager = new net.minecraft.world.level.biome.BiomeManager(
                (x, y, z) -> source.getNoiseBiome(x, y, z, state.sampler()),
                net.minecraft.world.level.biome.BiomeManager.obfuscateSeed(NetherTerrainGameTests.SEED));
        java.util.Set<ChunkPos> boundaryChunks = new java.util.LinkedHashSet<>();
        search: for (int x = -2048; x <= 2048; x += 16) for (int z = -2048; z <= 2048; z += 32) {
            var b = source.getNoiseBiome(x >> 2, 40, z >> 2, state.sampler());
            if (!b.equals(source.getNoiseBiome((x + 8) >> 2, 40, (z + 8) >> 2, state.sampler()))) {
                boundaryChunks.add(new ChunkPos(x >> 4, z >> 4));
                if (boundaryChunks.size() == 16) break search;
            }
        }
        helper.assertTrue(boundaryChunks.size() == 16, "No biome transition fixture");
        int grass = 0, transitionSoil = 0, thinRockColumns = 0;
        for (var cp : boundaryChunks) {
            var chunk = NetherPrototypeGameTests.fill(helper, gen, state, cp);
            NetherPrototypeGameTests.surface(helper, gen, state, chunk);
            for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) for (int z = cp.getMinBlockZ(); z <= cp.getMaxBlockZ(); z++) {
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                var p = new BlockPos(x, top, z);
                if (chunk.getBlockState(p).isAir()) continue;
                int solids = 0;
                while (top - solids >= 128 && !chunk.getBlockState(p.below(solids)).isAir()) solids++;
                if (solids < 4) {
                    thinRockColumns++;
                    helper.assertTrue(!chunk.getBlockState(p).is(NetherTerrainBlocks.ASHEN_TURF.get()), "Turf on a roof thinner than four solids");
                }
                if (!chunk.getBlockState(p).is(NetherTerrainBlocks.ASHEN_TURF.get())) continue;
                grass++;
                int soil = 0;
                while (chunk.getBlockState(p.below(soil + 1)).is(NetherTerrainBlocks.ASH_SOIL.get())) soil++;
                if (soil >= 3 && soil <= 6) continue;
                boolean changed = false;
                for (int dy = 1; dy <= 7; dy++) changed |= !manager.getBiome(p).equals(manager.getBiome(p.below(dy)));
                helper.assertTrue(changed, "Non-boundary grass has truncated soil: " + p + " depth=" + soil);
                transitionSoil++;
            }
        }
        helper.assertTrue(grass > 100, "Transition sample has insufficient real grass");
        org.slf4j.LoggerFactory.getLogger(NetherEcologyGameTests.class).info(
                "G06_BOUNDARY chunks={} grass={} changedSoilAt3DBiomeEdges={} thinRockColumns={}", boundaryChunks.size(), grass, transitionSoil, thinRockColumns);
        helper.succeed();
    }
}
