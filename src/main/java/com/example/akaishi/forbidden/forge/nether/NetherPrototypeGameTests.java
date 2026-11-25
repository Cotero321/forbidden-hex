package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.LayeredNetherBiomeSource;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Real codecs, RandomState, noise fill and surface rules; no writes to player worlds. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class NetherPrototypeGameTests {
    private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(0, 256);
    private static final long SEED = 20261112L;
    private static final long[] BASELINE_SEEDS = {SEED, -771901L, 0L, 8675309L, -9223372036854775791L};

    private NetherPrototypeGameTests() { }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void upperHabitatDoesNotExemptOldRoofsOrOtherDimensions(GameTestHelper helper) throws Exception {
        var layered = generator(helper);
        var vanilla = vanilla(helper);
        for (int y : new int[]{128, 147, 200, 255}) {
            helper.assertTrue(com.example.akaishi.forbidden.nether.NetherSurvivalRules.isUpperHabitat(
                    net.minecraft.world.level.Level.NETHER, layered, y), "Layered upper habitat was not recognized");
            helper.assertTrue(!com.example.akaishi.forbidden.nether.NetherSurvivalRules.isUpperHabitat(
                    net.minecraft.world.level.Level.NETHER, vanilla, y), "Existing vanilla roof gained an exemption");
            helper.assertTrue(!com.example.akaishi.forbidden.nether.NetherSurvivalRules.isUpperHabitat(
                    net.minecraft.world.level.Level.OVERWORLD, layered, y), "Exemption escaped the Nether dimension");
        }
        helper.assertTrue(!com.example.akaishi.forbidden.nether.NetherSurvivalRules.isUpperHabitat(
                net.minecraft.world.level.Level.NETHER, layered, 127), "Lower layer gained an exemption");
        var mismatched = new NoiseBasedChunkGenerator(vanilla.getBiomeSource(), layered.generatorSettings());
        helper.assertTrue(!com.example.akaishi.forbidden.nether.NetherSurvivalRules.isUpperHabitat(
                net.minecraft.world.level.Level.NETHER, mismatched, 150), "Settings alone granted an exemption");
        var reverseMismatch = new NoiseBasedChunkGenerator(layered.getBiomeSource(), vanilla.generatorSettings());
        helper.assertTrue(!com.example.akaishi.forbidden.nether.NetherSurvivalRules.isUpperHabitat(
                net.minecraft.world.level.Level.NETHER, reverseMismatch, 150), "Biome source alone granted an exemption");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void normalPresetAutomaticallyUsesLayeredNether(GameTestHelper helper) throws Exception {
        var dimensions = preset(helper, new ResourceLocation("minecraft", "worldgen/world_preset/normal.json"))
                .createWorldDimensions();
        helper.assertTrue(dimensions.levels().size() == 3, "Normal preset lost vanilla dimensions");
        helper.assertTrue(dimensions.get(LevelStem.NETHER).orElseThrow().generator()
                instanceof NoiseBasedChunkGenerator nether && nether.stable(NetherWorldgen.G11F_SETTINGS)
                && nether.getBiomeSource() instanceof com.example.akaishi.forbidden.nether.worldgen.PlannedNetherBiomeSource && nether.getGenDepth() == 256,
                "Default normal preset did not automatically enable layered Nether");
        helper.assertTrue(dimensions.get(LevelStem.OVERWORLD).orElseThrow().generator()
                instanceof NoiseBasedChunkGenerator overworld && overworld.stable(NoiseGeneratorSettings.OVERWORLD),
                "Normal overworld settings changed");
        helper.assertTrue(dimensions.get(LevelStem.END).orElseThrow().generator()
                instanceof NoiseBasedChunkGenerator end && end.stable(NoiseGeneratorSettings.END),
                "Normal End settings changed");
        var vanilla = vanilla(helper);
        helper.assertTrue(vanilla.getGenDepth() == 128
                && !(vanilla.getBiomeSource() instanceof LayeredNetherBiomeSource),
                "Vanilla settings used by existing saves were replaced");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void presetAndGeneratorCodecRoundTrip(GameTestHelper helper) throws Exception {
        WorldPreset preset = preset(helper);
        var dimensions = preset.createWorldDimensions();
        helper.assertTrue(dimensions.levels().size() == 3, "Preset must contain exactly the three vanilla dimensions");
        helper.assertTrue(dimensions.get(LevelStem.OVERWORLD).orElseThrow().generator()
                instanceof NoiseBasedChunkGenerator overworld && overworld.stable(NoiseGeneratorSettings.OVERWORLD),
                "Preset changed the overworld generator");
        helper.assertTrue(dimensions.get(LevelStem.END).orElseThrow().generator()
                instanceof NoiseBasedChunkGenerator end && end.stable(NoiseGeneratorSettings.END),
                "Preset changed the End generator");
        NoiseBasedChunkGenerator generator = generator(helper);
        var ops = RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess());
        JsonElement encoded = ChunkGenerator.CODEC.encodeStart(ops, generator).getOrThrow(false, error -> { });
        ChunkGenerator decoded = ChunkGenerator.CODEC.parse(ops, encoded).getOrThrow(false, error -> { });
        helper.assertTrue(decoded instanceof NoiseBasedChunkGenerator noise && noise.stable(NetherWorldgen.P0_SETTINGS)
                && noise.getBiomeSource() instanceof LayeredNetherBiomeSource && noise.getGenDepth() == 256,
                "Generator lost its settings or layered biome source after codec round trip");
        helper.assertTrue(generator.getBiomeSource().possibleBiomes().size() == 7,
                "possibleBiomes must contain five lower and two upper biomes");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void lowerCarvingContextDoesNotChangeVanillaWorlds(GameTestHelper helper) throws Exception {
        NoiseBasedChunkGenerator generator = generator(helper);
        var lower = NetherWorldgen.lowerCarvingHeight(generator, HEIGHT);
        helper.assertTrue(lower.getMinBuildHeight() == 0 && lower.getHeight() == 128,
                "Layered Nether must retain the original lower carving height");
        helper.assertTrue(NetherWorldgen.lowerCarvingHeight(vanilla(helper), HEIGHT) == HEIGHT,
                "Carving guard modified an ordinary Nether world");
        var context = new net.minecraft.world.level.levelgen.carver.CarvingContext(generator,
                helper.getLevel().registryAccess(), lower, null, random(helper, SEED, NetherWorldgen.P0_SETTINGS),
                generator.generatorSettings().value().surfaceRule());
        helper.assertTrue(context.getGenDepth() == 128
                        && net.minecraft.world.level.levelgen.VerticalAnchor.belowTop(1).resolveY(context) == 126,
                "Original Nether carver center-height semantics were not restored");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void verticalBiomesAndUnchangedLowerSelection(GameTestHelper helper) throws Exception {
        NoiseBasedChunkGenerator generator = generator(helper);
        NoiseBasedChunkGenerator vanilla = vanilla(helper);
        boolean plain = false, hills = false;
        for (long seed : BASELINE_SEEDS) {
            RandomState state = random(helper, seed, NetherWorldgen.P0_SETTINGS);
            RandomState oldState = random(helper, seed, NoiseGeneratorSettings.NETHER);
            for (int x = -512; x <= 512; x += 32) {
                for (int z = -512; z <= 512; z += 32) {
                    for (int y : new int[]{0, 8, 24, 31}) {
                        helper.assertTrue(generator.getBiomeSource().getNoiseBiome(x, y, z, state.sampler()).equals(
                                        vanilla.getBiomeSource().getNoiseBiome(x, y, z, oldState.sampler())),
                                "Upper climate fields changed lower biome selection");
                    }
                    var upper = generator.getBiomeSource().getNoiseBiome(x, 32, z, state.sampler());
                    plain |= upper.is(NetherWorldgen.P0_PLAIN);
                    hills |= upper.is(NetherWorldgen.P0_HILLS);
                    helper.assertTrue(upper.is(NetherWorldgen.P0_PLAIN) || upper.is(NetherWorldgen.P0_HILLS),
                            "Lower biome leaked into upper quart storage");
                    helper.assertTrue(upper.equals(generator.getBiomeSource().getNoiseBiome(x, 63, z, state.sampler())),
                            "Upper biome unexpectedly changes with Y");
                }
            }
        }
        helper.assertTrue(plain && hills, "Both upper prototype biomes must be reachable");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void actualNoiseColumnsAndAbsoluteBedrockRoof(GameTestHelper helper) throws Exception {
        NoiseBasedChunkGenerator generator = generator(helper);
        RandomState state = random(helper, SEED, NetherWorldgen.P0_SETTINGS);
        for (ChunkPos pos : new ChunkPos[]{new ChunkPos(0, 0), new ChunkPos(-1, -1), new ChunkPos(5, -3)}) {
            ChunkAccess chunk = fill(helper, generator, state, pos);
            // Compare BEFORE surface: base columns predict noise, not later surface/decoration materials.
            for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x += 3) {
                for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z += 3) {
                    var column = generator.getBaseColumn(x, z, HEIGHT, state);
                    int firstAir = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, state);
                    helper.assertTrue(firstAir >= 140 && firstAir <= 177, "P0 upper surface outside design range: " + firstAir);
                    for (int y = 0; y < 256; y++) {
                        var actual = chunk.getBlockState(new BlockPos(x, y, z));
                        helper.assertTrue(actual.equals(column.getBlock(y)), "Noise/base-column mismatch at " + x + "," + y + "," + z);
                    }
                    helper.assertTrue(chunk.getBlockState(new BlockPos(x, firstAir, z)).isAir()
                                    && !chunk.getBlockState(new BlockPos(x, firstAir - 1, z)).isAir(),
                            "Base height must be first air, not last solid");
                }
            }
            surface(helper, generator, state, chunk);
            for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
                for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                    helper.assertTrue(chunk.getBlockState(new BlockPos(x, 0, z)).is(Blocks.BEDROCK), "Missing bottom bedrock");
                    helper.assertTrue(chunk.getBlockState(new BlockPos(x, 127, z)).is(Blocks.BEDROCK), "Roof hole at Y127");
                    helper.assertTrue(chunk.getBlockState(new BlockPos(x, 128, z)).is(Blocks.BASALT), "Upper deep-rock fallback missing");
                    helper.assertTrue(chunk.getBlockState(new BlockPos(x, 255, z)).isAir(), "Unexpected second ceiling");
                    int top = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, state) - 1;
                    var block = chunk.getBlockState(new BlockPos(x, top, z));
                    helper.assertTrue(block.is(Blocks.SOUL_SOIL) || block.is(Blocks.BLACKSTONE), "Upper surface material missing");
                    for (int y = 128; y < 256; y++) {
                        var material = chunk.getBlockState(new BlockPos(x, y, z));
                        helper.assertTrue(!material.is(Blocks.BEDROCK) && material.getFluidState().isEmpty(),
                                "Bedrock/lava leaked into upper terrain");
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void seedOrderAndLowerNoiseRegression(GameTestHelper helper) throws Exception {
        NoiseBasedChunkGenerator generator = generator(helper);
        NoiseBasedChunkGenerator vanilla = vanilla(helper);
        RandomState state = random(helper, SEED, NetherWorldgen.P0_SETTINGS);
        RandomState same = random(helper, SEED, NetherWorldgen.P0_SETTINGS);
        RandomState other = random(helper, SEED + 1, NetherWorldgen.P0_SETTINGS);
        RandomState old = random(helper, SEED, NoiseGeneratorSettings.NETHER);
        int changed = 0;
        for (int i = 0; i < 96; i++) {
            int x = (i - 48) * 37, z = (i % 13 - 6) * 83;
            var column = generator.getBaseColumn(x, z, HEIGHT, state);
            var oldColumn = vanilla.getBaseColumn(x, z, HEIGHT, old);
            var repeat = generator.getBaseColumn(x, z, HEIGHT, same);
            int h = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, state);
            changed += h != generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, other) ? 1 : 0;
            for (int y = 0; y < 120; y++) {
                helper.assertTrue(column.getBlock(y).equals(oldColumn.getBlock(y)), "Lower noise changed below protective band");
            }
            for (int y = 0; y < 256; y++) {
                helper.assertTrue(column.getBlock(y).equals(repeat.getBlock(y)), "Same-seed column changed after sampler recreation");
            }
        }
        helper.assertTrue(changed > 16, "Changing seed did not meaningfully change upper terrain");
        var first = fill(helper, generator, state, new ChunkPos(-2, 1));
        fill(helper, generator, state, new ChunkPos(-1, 1));
        var repeated = fill(helper, generator, random(helper, SEED, NetherWorldgen.P0_SETTINGS), new ChunkPos(-2, 1));
        for (int x = -32; x < -16; x++) for (int z = 16; z < 32; z++) for (int y = 0; y < 256; y++) {
            BlockPos p = new BlockPos(x, y, z);
            helper.assertTrue(first.getBlockState(p).equals(repeated.getBlockState(p)), "Noise fill depends on generation order");
        }
        helper.succeed();
    }

    private static WorldPreset preset(GameTestHelper helper) throws Exception {
        return preset(helper, new ResourceLocation("forbidden_hex", "worldgen/world_preset/dual_layer_nether_p0.json"));
    }

    static WorldPreset preset(GameTestHelper helper, ResourceLocation location) throws Exception {
        try (var reader = helper.getLevel().getServer().getResourceManager().getResource(location).orElseThrow().openAsReader()) {
            return WorldPreset.DIRECT_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess()),
                    JsonParser.parseReader(reader)).getOrThrow(false, error -> { });
        }
    }

    private static NoiseBasedChunkGenerator generator(GameTestHelper helper) throws Exception {
        return (NoiseBasedChunkGenerator) preset(helper).createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }

    static NoiseBasedChunkGenerator vanilla(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var lower = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(registries.registryOrThrow(
                Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getHolderOrThrow(
                net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.NETHER));
        return new NoiseBasedChunkGenerator(lower, registries.registryOrThrow(Registries.NOISE_SETTINGS)
                .getHolderOrThrow(NoiseGeneratorSettings.NETHER));
    }

    static RandomState random(GameTestHelper helper, long seed, net.minecraft.resources.ResourceKey<NoiseGeneratorSettings> key) {
        var registries = helper.getLevel().registryAccess();
        return RandomState.create(registries.registryOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key),
                registries.lookupOrThrow(Registries.NOISE), seed);
    }

    static ChunkAccess fill(GameTestHelper helper, NoiseBasedChunkGenerator generator, RandomState state, ChunkPos pos) {
        ChunkAccess chunk = new ProtoChunk(pos, UpgradeData.EMPTY, HEIGHT,
                helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME), null);
        // Detached noise fixtures have no starts. Never let background Beardifier ask the live level
        // for a chunk while this test's server thread is waiting for the noise future.
        StructureManager structures = new StructureManager(helper.getLevel(), new WorldOptions(SEED, false, false), null) {
            @Override
            public java.util.List<net.minecraft.world.level.levelgen.structure.StructureStart> startsForStructure(
                    ChunkPos chunkPos, java.util.function.Predicate<net.minecraft.world.level.levelgen.structure.Structure> predicate) {
                return java.util.List.of();
            }
        };
        generator.createBiomes(Runnable::run, state, Blender.empty(), structures, chunk).join();
        return generator.fillFromNoise(Runnable::run, Blender.empty(), state, structures, chunk).join();
    }

    static void surface(GameTestHelper helper, NoiseBasedChunkGenerator generator, RandomState state, ChunkAccess chunk) {
        BiomeManager manager = new BiomeManager((x, y, z) -> generator.getBiomeSource().getNoiseBiome(x, y, z, state.sampler()),
                BiomeManager.obfuscateSeed(SEED));
        generator.buildSurface(chunk, new WorldGenerationContext(generator, HEIGHT), state, helper.getLevel().structureManager(),
                manager, helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME), Blender.empty());
    }
}
