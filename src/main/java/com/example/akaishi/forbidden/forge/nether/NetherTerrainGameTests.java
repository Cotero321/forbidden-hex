package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** G05 tests retain the original P0 suite and compare actual noise columns, not only formula bounds. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class NetherTerrainGameTests {
    static final long SEED = 20261112L;
    static final long[] SEEDS = {SEED, -771901L, 0L, 8675309L, -9223372036854775791L};
    static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(0, 256);

    private NetherTerrainGameTests() { }

    static NoiseBasedChunkGenerator generator(GameTestHelper helper) throws Exception {
        return (NoiseBasedChunkGenerator) NetherPrototypeGameTests.preset(helper,
                new ResourceLocation("forbidden_hex", "worldgen/world_preset/dual_layer_nether_g05_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void versionedCodecAndCompatibilityGuards(GameTestHelper helper) throws Exception {
        var generator = generator(helper);
        var ops = RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess());
        JsonElement json = ChunkGenerator.CODEC.encodeStart(ops, generator).getOrThrow(false, error -> { });
        var decoded = (NoiseBasedChunkGenerator) ChunkGenerator.CODEC.parse(ops, json).getOrThrow(false, error -> { });
        helper.assertTrue(decoded.stable(NetherWorldgen.G05_SETTINGS) && decoded.getGenDepth() == 256,
                "G05 settings were lost by save codec");
        helper.assertTrue(NetherWorldgen.lowerCarvingHeight(decoded, HEIGHT).getHeight() == 128,
                "G05 lower carvers expanded with total height");
        helper.assertTrue(NetherSurvivalRules.isUpperHabitat(Level.NETHER, decoded, 128)
                && !NetherSurvivalRules.isUpperHabitat(Level.NETHER, decoded, 127)
                && !NetherSurvivalRules.isUpperHabitat(Level.OVERWORLD, decoded, 150), "G05 SAN layer boundary changed");
        var vanilla = NetherPrototypeGameTests.vanilla(helper);
        var mismatch = new NoiseBasedChunkGenerator(vanilla.getBiomeSource(), decoded.generatorSettings());
        helper.assertTrue(!NetherWorldgen.isLayered(mismatch), "Settings alone changed another source's carving/SAN");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void fiveSeedLandscapeCoverageAndSlopes(GameTestHelper helper) {
        long plain = 0, hill = 0, table = 0, valley = 0, samples = 0, gentle = 0;
        double minimum = 256, maximum = 0, steepest = 0;
        for (long seed : SEEDS) {
            var state = NetherPrototypeGameTests.random(helper, seed, NetherWorldgen.G05_SETTINGS);
            for (int x = -4096; x <= 4096; x += 64) for (int z = -4096; z <= 4096; z += 64) {
                var point = new DensityFunction.SinglePointContext(x, 160, z);
                double h = state.router().depth().compute(point);
                double c = state.router().continents().compute(point), e = state.router().erosion().compute(point);
                double drop = state.router().ridges().compute(point);
                helper.assertTrue(h >= 140 && h <= 184 && drop >= 0 && drop <= 5,
                        "Unbounded G05 height/dry-valley field");
                plain += c <= -.1 && e <= .38 ? 1 : 0;
                hill += c >= .35 && e <= .38 ? 1 : 0;
                table += e >= .68 ? 1 : 0;
                valley += drop >= 2 ? 1 : 0;
                double slope = Math.max(Math.abs(h - state.router().depth().compute(new DensityFunction.SinglePointContext(x + 4, 160, z))),
                        Math.abs(h - state.router().depth().compute(new DensityFunction.SinglePointContext(x, 160, z + 4))));
                gentle += slope <= 1 ? 1 : 0;
                steepest = Math.max(steepest, slope);
                minimum = Math.min(minimum, h); maximum = Math.max(maximum, h); samples++;
            }
        }
        helper.assertTrue(plain > 100 && hill > 100 && table > 100 && valley > 100,
                "A required landform is unreachable in five fixed seeds: " + plain + "/" + hill + "/" + table + "/" + valley);
        helper.assertTrue(gentle > samples * .90, "Most sampled upper slopes are no longer gentle");
        org.slf4j.LoggerFactory.getLogger(NetherTerrainGameTests.class).info(
                "G05_LANDSCAPE samples={} plain={} hill={} table={} valley={} gentle={} min={} max={} maxRisePer4={}",
                samples, plain, hill, table, valley, gentle, minimum, maximum, steepest);
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void lowerColumnsBiomesSeedAndOrderStayStable(GameTestHelper helper) throws Exception {
        var generator = generator(helper);
        var vanilla = NetherPrototypeGameTests.vanilla(helper);
        int changed = 0;
        for (long seed : SEEDS) {
            var state = NetherPrototypeGameTests.random(helper, seed, NetherWorldgen.G05_SETTINGS);
            var old = NetherPrototypeGameTests.random(helper, seed, NoiseGeneratorSettings.NETHER);
            var repeat = NetherPrototypeGameTests.random(helper, seed, NetherWorldgen.G05_SETTINGS);
            var other = NetherPrototypeGameTests.random(helper, seed + 1, NetherWorldgen.G05_SETTINGS);
            for (int i = 0; i < 32; i++) {
                int x = (i - 16) * 79, z = (i % 9 - 4) * 113;
                var column = generator.getBaseColumn(x, z, HEIGHT, state);
                var original = vanilla.getBaseColumn(x, z, HEIGHT, old);
                var repeated = generator.getBaseColumn(x, z, HEIGHT, repeat);
                for (int y = 0; y < 120; y++) helper.assertTrue(column.getBlock(y).equals(original.getBlock(y)), "G05 changed lower noise");
                for (int y = 0; y < 256; y++) helper.assertTrue(column.getBlock(y).equals(repeated.getBlock(y)), "Seed rebinding changed G05 column");
                for (int qy : new int[]{0, 16, 31}) helper.assertTrue(
                        generator.getBiomeSource().getNoiseBiome(x >> 2, qy, z >> 2, state.sampler()).equals(
                                vanilla.getBiomeSource().getNoiseBiome(x >> 2, qy, z >> 2, old.sampler())), "G05 climate changed lower biome");
                changed += Math.abs(state.router().depth().compute(new DensityFunction.SinglePointContext(x, 160, z))
                        - other.router().depth().compute(new DensityFunction.SinglePointContext(x, 160, z))) > 1 ? 1 : 0;
            }
        }
        helper.assertTrue(changed > 80, "Changing seed did not change upper landforms");
        var state = NetherPrototypeGameTests.random(helper, SEED, NetherWorldgen.G05_SETTINGS);
        var first = NetherPrototypeGameTests.fill(helper, generator, state, new ChunkPos(-2, 1));
        NetherPrototypeGameTests.fill(helper, generator, state, new ChunkPos(-1, 1));
        var again = NetherPrototypeGameTests.fill(helper, generator,
                NetherPrototypeGameTests.random(helper, SEED, NetherWorldgen.G05_SETTINGS), new ChunkPos(-2, 1));
        for (int x = -32; x < -16; x++) for (int z = 16; z < 32; z++) for (int y = 0; y < 256; y++) {
            var p = new BlockPos(x, y, z);
            helper.assertTrue(first.getBlockState(p).equals(again.getBlockState(p)), "G05 fill depends on generation order");
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void actualShallowCavesBedrockRoofAndDryAir(GameTestHelper helper) throws Exception {
        var generator = generator(helper);
        var state = NetherPrototypeGameTests.random(helper, SEED, NetherWorldgen.G05_SETTINGS);
        BlockPos cave = findCave(generator, state);
        helper.assertTrue(cave != null, "No actual shallow cave found in deterministic search");
        int cavities = 0;
        int roofColumns = 0;
        double rawHeightError = 0;
        for (ChunkPos pos : new ChunkPos[]{new ChunkPos(cave), new ChunkPos(0, 0), new ChunkPos(-1, -1)}) {
            var chunk = NetherPrototypeGameTests.fill(helper, generator, state, pos);
            for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                var column = generator.getBaseColumn(x, z, HEIGHT, state);
                int top = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, state);
                helper.assertTrue(top >= 135 && top <= 185, "Surface height outside G05 bounds");
                for (int y = 0; y < 256; y++) helper.assertTrue(chunk.getBlockState(new BlockPos(x, y, z)).equals(column.getBlock(y)), "G05 base column/fill mismatch");
                for (int y = 128; y <= 134; y++) helper.assertTrue(!column.getBlock(y).isAir(), "Cave breached its solid floor guard");
                for (int y = 135; y < top; y++) cavities += column.getBlock(y).isAir() ? 1 : 0;
                if (!entranceAllowed(state, x, z)) {
                    double h = state.router().depth().compute(new DensityFunction.SinglePointContext(x, 160, z));
                    rawHeightError = Math.max(rawHeightError, Math.abs(h - top));
                    int highestCave = -1;
                    for (int y = 135; y < top; y++) if (column.getBlock(y).isAir()) highestCave = y;
                    if (highestCave >= 0) {
                        helper.assertTrue(top - highestCave - 1 >= 3, "Actual cave roof thinner than three solid blocks");
                        roofColumns++;
                    }
                }
            }
            NetherPrototypeGameTests.surface(helper, generator, state, chunk);
            for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                helper.assertTrue(chunk.getBlockState(new BlockPos(x, 127, z)).is(Blocks.BEDROCK), "G05 breached Y127");
                helper.assertTrue(chunk.getBlockState(new BlockPos(x, 255, z)).isAir(), "G05 has another ceiling");
                for (int y = 128; y < 256; y++) helper.assertTrue(chunk.getBlockState(new BlockPos(x, y, z)).getFluidState().isEmpty()
                        && !chunk.getBlockState(new BlockPos(x, y, z)).is(Blocks.BEDROCK), "G05 upper cave filled with fluid/bedrock");
            }
        }
        helper.assertTrue(cavities > 0 && roofColumns > 0, "Raw cave signal did not survive actual noise fill/roof validation");
        org.slf4j.LoggerFactory.getLogger(NetherTerrainGameTests.class).info(
                "G05_CAVES fixture={} airCells={} roofColumns={} rawHeightFirstAirError={}", cave, cavities, roofColumns, rawHeightError);
        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void boundedEntrancesActuallyOpenToSurface(GameTestHelper helper) throws Exception {
        var generator = generator(helper);
        var state = NetherPrototypeGameTests.random(helper, SEED, NetherWorldgen.G05_SETTINGS);
        var walk = findWalkableEntrance(generator, state, pos -> NetherPrototypeGameTests.fill(helper, generator, state, pos));
        helper.assertTrue(walk != null, "No supported two-block-high walking route from open ground into a roofed cave");
        BlockPos entrance = walk.mouth();
        var chunk = NetherPrototypeGameTests.fill(helper, generator, state, new ChunkPos(entrance));
        for (int y = entrance.getY(); y < 256; y++) helper.assertTrue(chunk.getBlockState(
                new BlockPos(entrance.getX(), y, entrance.getZ())).isAir(), "Entrance does not open to the surface");
        for (int y = 128; y < 135; y++) helper.assertTrue(!chunk.getBlockState(
                new BlockPos(entrance.getX(), y, entrance.getZ())).isAir(), "Entrance breached the floor guard");
        org.slf4j.LoggerFactory.getLogger(NetherTerrainGameTests.class).info("G05_ENTRANCE fixture={} walkSteps={}", entrance, walk.path().size());
        helper.succeed();
    }

    static boolean entranceAllowed(RandomState state, int x, int z) {
        // Same registered/bound 2D noise. Only the finite ramp band may replace the ordinary roof.
        double e = state.getOrCreateNoise(ResourceKey.create(Registries.NOISE,
                new ResourceLocation("forbidden_hex", "nether/g05_v1/entrance_noise"))).getValue(x, 0, z) * 1.5;
        return e >= .1 && e < .65;
    }

    static BlockPos findEntrance(NoiseBasedChunkGenerator generator, RandomState state) {
        for (int x = -2048; x <= 2048; x += 16) for (int z = -2048; z <= 2048; z += 16) {
            if (!entranceAllowed(state, x, z)) continue;
            double h = state.router().depth().compute(new DensityFunction.SinglePointContext(x, 160, z));
            int top = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, state);
            if (top >= 140 && top < h - 2) return new BlockPos(x, top, z);
        }
        return null;
    }

    record Walk(BlockPos mouth, java.util.List<BlockPos> path) { }

    static Walk findWalkableEntrance(NoiseBasedChunkGenerator generator, RandomState state,
            java.util.function.Function<ChunkPos, net.minecraft.world.level.chunk.ChunkAccess> chunks) {
        int candidates = 0;
        for (int x = -2048; x <= 2048; x += 16) for (int z = -2048; z <= 2048; z += 16) {
            if (!entranceAllowed(state, x, z)) continue;
            double h = state.router().depth().compute(new DensityFunction.SinglePointContext(x, 160, z));
            if (state.router().finalDensity().compute(new DensityFunction.SinglePointContext(x, (int) h - 3, z)) >= 0) continue;
            int top = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, state);
            if (top < 135 || top >= h - 2) continue;
            if (++candidates > 64) return null;
            var mouth = new BlockPos(x, top, z);
            var walk = walkFromMouth(chunks, state, mouth);
            if (walk != null) return walk;
        }
        return null;
    }

    private static Walk walkFromMouth(java.util.function.Function<ChunkPos, net.minecraft.world.level.chunk.ChunkAccess> chunks,
            RandomState state, BlockPos mouth) {
        // Finite 97x97 horizontal window, caller-owned chunks and no persistent coordinate cache.
        // The caller supplies detached noise chunks in GameTests, final real chunks in the opt-in server fixture.
        var chunkCache = new java.util.HashMap<ChunkPos, net.minecraft.world.level.chunk.ChunkAccess>();
        var columns = new java.util.HashMap<Long, net.minecraft.world.level.NoiseColumn>();
        java.util.function.BiFunction<Integer, Integer, net.minecraft.world.level.NoiseColumn> column = (x, z) ->
                columns.computeIfAbsent(ChunkPos.asLong(x, z), ignored -> {
                    var chunk = chunkCache.computeIfAbsent(new ChunkPos(x >> 4, z >> 4), chunks);
                    var blocks = new net.minecraft.world.level.block.state.BlockState[128];
                    for (int y = 128; y < 256; y++) blocks[y - 128] = chunk.getBlockState(new BlockPos(x, y, z));
                    return new net.minecraft.world.level.NoiseColumn(128, blocks);
                });
        java.util.function.Predicate<BlockPos> clear = p -> {
            var c = column.apply(p.getX(), p.getZ());
            return p.getY() >= 135 && p.getY() < 185 && c.getBlock(p.getY() - 1).getFluidState().isEmpty()
                    && c.getBlock(p.getY() - 1).isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, p.below())
                    && c.getBlock(p.getY()).isAir() && c.getBlock(p.getY() + 1).isAir();
        };
        if (!clear.test(mouth)) return null;
        var parents = new java.util.HashMap<BlockPos, BlockPos>();
        var queue = new java.util.ArrayDeque<BlockPos>();
        parents.put(mouth, mouth); queue.add(mouth);
        BlockPos surface = null, interior = null;
        while (!queue.isEmpty()) {
            BlockPos p = queue.removeFirst();
            var c = column.apply(p.getX(), p.getZ());
            boolean sky = true;
            for (int y = p.getY() + 2; y < 256; y++) if (!c.getBlock(y).isAir()) { sky = false; break; }
            if (sky && !entranceAllowed(state, p.getX(), p.getZ())) surface = p;
            if (!sky && !entranceAllowed(state, p.getX(), p.getZ()) && p.getY() <= mouth.getY() + 2) interior = p;
            if (surface != null && interior != null) {
                var first = pathTo(parents, surface);
                // pathTo is surface -> mouth. Second is mouth -> roofed interior.
                var second = pathTo(parents, interior);
                java.util.Collections.reverse(second);
                first.addAll(second.subList(1, second.size()));
                return new Walk(mouth, java.util.List.copyOf(first));
            }
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int dy : new int[]{0, -1, 1}) {
                BlockPos next = p.offset(d[0], dy, d[1]);
                if (Math.abs(next.getX() - mouth.getX()) > 48 || Math.abs(next.getZ() - mouth.getZ()) > 48
                        || parents.containsKey(next) || !clear.test(next)) continue;
                // A one-block step up also needs head clearance over the original foot position.
                if (dy > 0 && !c.getBlock(p.getY() + 2).isAir()) continue;
                if (dy < 0 && !column.apply(next.getX(), next.getZ()).getBlock(next.getY() + 2).isAir()) continue;
                parents.put(next, p); queue.addLast(next);
            }
        }
        org.slf4j.LoggerFactory.getLogger(NetherTerrainGameTests.class).debug(
                "G05_WALK_REJECT mouth={} nodes={} surface={} interior={}", mouth, parents.size(), surface, interior);
        return null;
    }

    private static java.util.ArrayList<BlockPos> pathTo(java.util.Map<BlockPos, BlockPos> parents, BlockPos goal) {
        var path = new java.util.ArrayList<BlockPos>();
        for (BlockPos p = goal;; p = parents.get(p)) {
            path.add(p);
            if (p.equals(parents.get(p))) return path;
        }
    }

    static BlockPos findCave(NoiseBasedChunkGenerator generator, RandomState state) {
        for (int x = -1024; x <= 1024; x += 16) for (int z = -1024; z <= 1024; z += 16) {
            double h = state.router().depth().compute(new DensityFunction.SinglePointContext(x, 160, z));
            for (int y = Math.max(135, (int) h - 11); y <= h - 4; y++) {
                if (state.router().finalDensity().compute(new DensityFunction.SinglePointContext(x, y, z)) < 0) {
                    var column = generator.getBaseColumn(x, z, HEIGHT, state);
                    if (column.getBlock(y).isAir() && column.getBlock(y + 1).isAir()) return new BlockPos(x, y, z);
                }
            }
        }
        return null;
    }
}
