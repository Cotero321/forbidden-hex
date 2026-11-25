package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.worldgen.NetherEcologyReservations;
import com.example.akaishi.forbidden.nether.worldgen.NetherLandmarkPlanner;
import com.example.akaishi.forbidden.nether.worldgen.NetherOutcropFeature;
import com.example.akaishi.forbidden.nether.worldgen.NetherOutcropFeature.Kind;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Fault-injected owner-chunk fixture; these tests exercise the production outcrop transaction. */
@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherOutcropGameTests {
    private NetherOutcropGameTests() { }

    private static final class Fixture {
        final ChunkPos owner = new ChunkPos(-3, -5);
        final Map<BlockPos, BlockState> writes = new LinkedHashMap<>(), overrides = new HashMap<>();
        final WorldGenLevel world;
        int upperY = 149, lowerY = 33, calls, failAt = -1;
        boolean foreignHalf, mutateOnFailure, throwOnFailure, rejectRollback, throwRollback;

        Fixture(GameTestHelper helper, String upper, String lower) {
            var registry = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
            var high = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", "nether/g11e_v1/" + upper)));
            var low = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", "nether/g11e_v1/" + lower)));
            var foreign = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("minecraft", "nether_wastes")));
            var level = helper.getLevel().getServer().getLevel(Level.NETHER);
            InvocationHandler handler = (proxy, method, args) -> {
                String name = method.getName();
                if (name.equals("getBlockState")) {
                    var at = (BlockPos) args[0]; checkOwner(at);
                    if (writes.containsKey(at)) return writes.get(at);
                    if (overrides.containsKey(at)) return overrides.get(at);
                    int y = at.getY();
                    if (y >= 123 && y <= 127) return Blocks.BEDROCK.defaultBlockState();
                    if (y >= upperY || y >= lowerY && y < Math.max(60, lowerY + 8)) return Blocks.AIR.defaultBlockState();
                    if (y >= 128) return (upper.equals("obsidian_tables") ? NetherTerrainBlocks.OBSIDIAN_SCREE
                            : NetherTerrainBlocks.CINDERSTONE).get().defaultBlockState();
                    return (lower.equals("sulfur_rifts") ? NetherTerrainBlocks.SULFUR_CRUST
                            : NetherTerrainBlocks.ASH_SOIL).get().defaultBlockState();
                }
                if (name.equals("getFluidState")) return ((WorldGenLevel)proxy).getBlockState((BlockPos)args[0]).getFluidState();
                if (name.equals("getBiome")) {
                    var at = (BlockPos)args[0]; checkOwner(at);
                    return foreignHalf && at.getX() > anchor(false).getX() ? foreign : at.getY() < 128 ? low : high;
                }
                if (name.equals("setBlock")) {
                    var at = ((BlockPos)args[0]).immutable(); checkOwner(at);
                    var state = (BlockState)args[1];
                    if (at.getY() < 8 || at.getY() > 254 || at.getY() >= 123 && at.getY() <= 127)
                        throw new AssertionError("G11e layer violation " + at);
                    if (state.isAir() && writes.containsKey(at)) {
                        if (throwRollback) throw new IllegalArgumentException("injected rollback exception");
                        if (rejectRollback) return false;
                    }
                    if (calls++ == failAt) {
                        if (mutateOnFailure) writes.put(at, state);
                        if (throwOnFailure) throw new IllegalArgumentException("injected outcrop exception");
                        return false;
                    }
                    writes.put(at, state); return true;
                }
                if (name.equals("getLevel")) return level;
                if (name.equals("getMinBuildHeight")) return 0;
                if (name.equals("getHeight") && args == null || name.equals("getMaxBuildHeight")) return 256;
                if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args == null ? new Object[0] : args);
                throw new AssertionError("Unexpected outcrop fixture operation " + method);
            };
            world = (WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                    new Class<?>[]{WorldGenLevel.class}, handler);
        }
        void checkOwner(BlockPos at) {
            if ((at.getX() >> 4) != owner.x || (at.getZ() >> 4) != owner.z)
                throw new AssertionError("Neighboring chunk accessed " + at);
        }
        BlockPos anchor(boolean lower) { return new BlockPos(owner.getMinBlockX() + 8, lower ? lowerY : upperY, owner.getMinBlockZ() + 8); }
        int place(boolean lower, Kind kind, long seed, List<NetherEcologyReservations.Mask> masks) {
            return NetherOutcropFeature.placeOutcrop(world, owner, anchor(lower), kind, RandomSource.create(seed), masks);
        }
        int run(long seed) { return NetherOutcropFeature.placeInChunk(world, owner, RandomSource.create(seed), List.of()); }
    }

    @GameTest(template="brewing_empty", timeoutTicks=600)
    public static void g11eOutcropDeterminismLayerBudgetsAndSparseSampling(GameTestHelper h) {
        int upper = 0, lower = 0;
        for (long seed = 0; seed < 128; seed++) {
            String high = (seed & 1) == 0 ? "obsidian_tables" : "cinder_hills";
            var a = new Fixture(h, high, "ash_caverns"); var b = new Fixture(h, high, "ash_caverns");
            int count = a.run(seed);
            h.assertTrue(count == b.run(seed) && a.writes.equals(b.writes), "Outcrop changed with identical random source");
            long upperCount = a.writes.keySet().stream().filter(p -> p.getY() >= 128).count();
            long lowerCount = a.writes.size() - upperCount;
            h.assertTrue(count == a.writes.size() && count <= NetherOutcropFeature.MAX_BLOCKS_PER_CHUNK
                    && upperCount <= NetherOutcropFeature.MAX_BLOCKS_PER_LAYER
                    && lowerCount <= NetherOutcropFeature.MAX_BLOCKS_PER_LAYER, "Outcrop write budget/count mismatch");
            for (boolean low : new boolean[]{false, true}) {
                var positions = a.writes.keySet().stream().filter(p -> (p.getY() < 128) == low).toList();
                if (!positions.isEmpty()) {
                    int minX = positions.stream().mapToInt(BlockPos::getX).min().orElseThrow();
                    int maxX = positions.stream().mapToInt(BlockPos::getX).max().orElseThrow();
                    int minZ = positions.stream().mapToInt(BlockPos::getZ).min().orElseThrow();
                    int maxZ = positions.stream().mapToInt(BlockPos::getZ).max().orElseThrow();
                    h.assertTrue(maxX - minX <= 8 && maxZ - minZ <= 8, "More than one landform envelope per layer");
                    if (low) lower++; else upper++;
                }
            }
        }
        h.assertTrue(upper > 0 && upper < 40 && lower > 0 && lower < 30, "Missing or ubiquitous landforms " + upper + "/" + lower);
        pass(h, "128 seeds deterministic; sparse upper=" + upper + " lower=" + lower + "; owner/layer/write budgets");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11eOutcropMaterialsProfilesAndWalkableApproach(GameTestHelper h) {
        for (long seed = 0; seed < 16; seed++) for (Kind kind : Kind.values()) {
            var f = new Fixture(h, kind == Kind.OBSIDIAN_KNOLL ? "obsidian_tables" : "cinder_hills", "sulfur_rifts");
            int count = f.place(false, kind, seed, List.of());
            h.assertTrue(count > 20 && count <= 160, "Missing positive landform control");
            int highest = f.writes.keySet().stream().mapToInt(BlockPos::getY).max().orElseThrow();
            h.assertTrue(highest - f.upperY + 1 == (kind == Kind.OBSIDIAN_KNOLL ? 3 : 2), "Height cap/profile");
            h.assertTrue(f.writes.values().stream().allMatch(s -> kind == Kind.OBSIDIAN_KNOLL
                    ? s.is(NetherTerrainBlocks.OBSIDIAN_SCREE.get()) : s.is(NetherTerrainBlocks.CINDERSTONE.get())
                    || s.is(NetherTerrainBlocks.BANDED_CINDERSTONE.get())), "Wrong rock output");
            if (kind == Kind.CINDER_RIDGE) h.assertTrue(f.writes.values().stream()
                    .anyMatch(s -> s.is(NetherTerrainBlocks.BANDED_CINDERSTONE.get())), "Missing banded stratum");
            int minX = f.writes.keySet().stream().mapToInt(BlockPos::getX).min().orElseThrow();
            int maxX = f.writes.keySet().stream().mapToInt(BlockPos::getX).max().orElseThrow();
            int minZ = f.writes.keySet().stream().mapToInt(BlockPos::getZ).min().orElseThrow();
            int maxZ = f.writes.keySet().stream().mapToInt(BlockPos::getZ).max().orElseThrow();
            int width = maxX - minX + 1, depth = maxZ - minZ + 1;
            h.assertTrue(kind == Kind.OBSIDIAN_KNOLL ? width <= 7 && depth <= 7
                    : width <= 9 && depth <= 5 || width <= 5 && depth <= 9, "Envelope cap");
            assertApproach(h, f, highest);
        }
        for (String low : List.of("ash_caverns", "sulfur_rifts")) {
            var f = new Fixture(h, "cinder_hills", low);
            h.assertTrue(f.place(true, Kind.CINDER_RIDGE, 7, List.of()) > 20, "Lower ridge absent " + low);
        }
        pass(h, "rotated asymmetric 7x7x3/9x5x2 profiles; three-rock materials; stepped approach and headroom; both lower habitats");
    }

    private static void assertApproach(GameTestHelper h, Fixture f, int highest) {
        // Local final surface BFS, not an air-connectivity assertion. Starts on unchanged terrain.
        Map<BlockPos, Integer> tops = new HashMap<>();
        for (int z = -5; z <= 5; z++) for (int x = -5; x <= 5; x++) {
            var column = f.anchor(false).offset(x, 0, z); int top = f.upperY - 1;
            for (int y = f.upperY; y <= highest; y++)
                if (!f.world.getBlockState(new BlockPos(column.getX(), y, column.getZ())).isAir()) top = y;
            tops.put(new BlockPos(column.getX(), 0, column.getZ()), top);
        }
        var queue = new ArrayDeque<BlockPos>(); var visited = new HashSet<BlockPos>();
        var start = new BlockPos(f.anchor(false).getX() - 5, 0, f.anchor(false).getZ() - 5);
        queue.add(start); visited.add(start); boolean summit = false;
        while (!queue.isEmpty()) {
            var at = queue.removeFirst(); int top = tops.get(at);
            var standing = new BlockPos(at.getX(), top + 1, at.getZ());
            h.assertTrue(f.world.getBlockState(standing).isAir() && f.world.getBlockState(standing.above()).isAir(), "Approach lacks headroom");
            if (top == highest) summit = true;
            for (var direction : Direction.Plane.HORIZONTAL) {
                var next = at.relative(direction);
                if (tops.containsKey(next) && Math.abs(tops.get(next) - top) <= 1 && visited.add(next)) queue.add(next);
            }
        }
        h.assertTrue(summit, "No single-block-step approach from surrounding ground to summit");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11eOutcropWholeEnvelopeRejection(GameTestHelper h) {
        for (boolean low : new boolean[]{false, true}) {
            var good = new Fixture(h, "cinder_hills", "sulfur_rifts");
            h.assertTrue(good.place(low, Kind.CINDER_RIDGE, 17, List.of()) > 0, "Positive ridge control missing");
            var block = good.writes.keySet().stream().filter(p -> !p.equals(good.anchor(low))).findFirst().orElseThrow();
            for (var obstacle : List.of(Blocks.STONE_BRICKS.defaultBlockState(), Blocks.LAVA.defaultBlockState(),
                    Blocks.NETHER_GOLD_ORE.defaultBlockState(), NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState())) {
                var f = new Fixture(h, "cinder_hills", "sulfur_rifts"); f.overrides.put(block, obstacle);
                h.assertTrue(f.place(low, Kind.CINDER_RIDGE, 17, List.of()) == 0 && f.calls == 0, "Obstacle clipped/replaced: " + obstacle);
            }
            // A mask on only one edge/support/headroom point must reject the complete landform.
            for (var masked : List.of(block, block.above(2), good.anchor(low).below())) {
                var mask = new NetherEcologyReservations.Mask(new NetherLandmarkPlanner.Area(masked.getX(), masked.getZ(),
                        masked.getX() + 1, masked.getZ() + 1), masked.getY(), masked.getY());
                var f = new Fixture(h, "cinder_hills", "sulfur_rifts");
                h.assertTrue(f.place(low, Kind.CINDER_RIDGE, 17, List.of(mask)) == 0 && f.calls == 0, "Partial mask ignored");
            }
            var foreign = new Fixture(h, "cinder_hills", "sulfur_rifts"); foreign.foreignHalf = true;
            h.assertTrue(foreign.place(low, Kind.CINDER_RIDGE, 17, List.of()) == 0 && foreign.calls == 0, "Biome boundary clipped");
            for (var host : List.of(Blocks.STONE_BRICKS, Blocks.NETHER_GOLD_ORE, Blocks.LAVA)) {
                var f = new Fixture(h, "cinder_hills", "sulfur_rifts"); f.overrides.put(f.anchor(low).below(), host.defaultBlockState());
                h.assertTrue(f.place(low, Kind.CINDER_RIDGE, 17, List.of()) == 0 && f.calls == 0, "Invalid support accepted");
            }
            var hole = new Fixture(h, "cinder_hills", "sulfur_rifts");
            hole.overrides.put(hole.anchor(low).below(), Blocks.AIR.defaultBlockState());
            hole.overrides.put(hole.anchor(low).below(2), Blocks.AIR.defaultBlockState());
            h.assertTrue(hole.place(low, Kind.CINDER_RIDGE, 17, List.of()) == 0 && hole.calls == 0, "Unsupported footprint");
        }
        pass(h, "both layers: obstacles/plants/ore/fluid/biome/support/headroom/masks rejected before all writes");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11eOutcropOwnerLayerSlopeAndHabitatBoundaries(GameTestHelper h) {
        for (int y : new int[]{7, 123, 124, 125, 126, 127, 255, 256}) {
            var f = new Fixture(h, "obsidian_tables", "ash_caverns");
            h.assertTrue(NetherOutcropFeature.placeOutcrop(f.world, f.owner, f.anchor(false).atY(y),
                    Kind.OBSIDIAN_KNOLL, RandomSource.create(0), List.of()) == 0 && f.calls == 0, "Layer boundary " + y);
        }
        for (int x : new int[]{-1, 0, 1, 15, 16}) {
            var f = new Fixture(h, "obsidian_tables", "ash_caverns");
            var edge = new BlockPos(f.owner.getMinBlockX() + x, f.upperY, f.anchor(false).getZ());
            h.assertTrue(NetherOutcropFeature.placeOutcrop(f.world, f.owner, edge, Kind.OBSIDIAN_KNOLL,
                    RandomSource.create(0), List.of()) == 0 && f.calls == 0, "Owner boundary clipped " + x);
        }
        var ceiling = new Fixture(h, "obsidian_tables", "ash_caverns"); ceiling.upperY = 252;
        h.assertTrue(ceiling.place(false, Kind.OBSIDIAN_KNOLL, 0, List.of()) == 0 && ceiling.calls == 0, "Upper headroom escaped layer");
        ceiling = new Fixture(h, "obsidian_tables", "ash_caverns"); ceiling.lowerY = 121;
        h.assertTrue(ceiling.place(true, Kind.CINDER_RIDGE, 0, List.of()) == 0 && ceiling.calls == 0, "Lower headroom escaped layer");
        var bottom = new Fixture(h, "cinder_hills", "ash_caverns"); bottom.lowerY = 8;
        h.assertTrue(bottom.place(true, Kind.CINDER_RIDGE, 0, List.of()) > 0, "Y8 air with natural Y7 support rejected");
        var slope = new Fixture(h, "obsidian_tables", "ash_caverns");
        slope.overrides.put(slope.anchor(false), NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState());
        h.assertTrue(slope.place(false, Kind.OBSIDIAN_KNOLL, 0, List.of()) > 0
                && slope.writes.keySet().stream().allMatch(p -> p.getY() <= slope.upperY + 2), "One-step slope/profile rejected");
        var steep = new Fixture(h, "obsidian_tables", "ash_caverns");
        steep.overrides.put(steep.anchor(false), NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState());
        steep.overrides.put(steep.anchor(false).above(), NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState());
        h.assertTrue(steep.place(false, Kind.OBSIDIAN_KNOLL, 0, List.of()) == 0 && steep.calls == 0, "Two-step slope accepted");
        var forest = new Fixture(h, "duskroot_woodland", "rootbound_caves");
        h.assertTrue(forest.place(false, Kind.OBSIDIAN_KNOLL, 0, List.of()) == 0
                && forest.place(true, Kind.CINDER_RIDGE, 0, List.of()) == 0 && forest.calls == 0, "Unlisted habitat accepted");
        var mixed = new Fixture(h, "obsidian_tables", "ash_caverns");
        h.assertTrue(mixed.place(false, Kind.CINDER_RIDGE, 0, List.of()) == 0
                && mixed.place(true, Kind.OBSIDIAN_KNOLL, 0, List.of()) == 0, "Wrong kind/layer habitat");
        pass(h, "owner/divider/height/biome/kind boundaries; Y8 positive; one-step slope allowed, two-step rejected");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11eOutcropFailedWritesAndExceptionRollback(GameTestHelper h) {
        for (boolean low : new boolean[]{false, true}) for (boolean mutates : new boolean[]{false, true}) {
            var f = new Fixture(h, "cinder_hills", "ash_caverns"); f.failAt = 4; f.mutateOnFailure = mutates;
            h.assertTrue(f.place(low, Kind.CINDER_RIDGE, 1, List.of()) == 0
                    && f.writes.values().stream().allMatch(BlockState::isAir), "False writer left partial landform");
            var exceptional = new Fixture(h, "cinder_hills", "ash_caverns");
            exceptional.failAt = 4; exceptional.mutateOnFailure = mutates; exceptional.throwOnFailure = true;
            boolean threw = false;
            try { exceptional.place(low, Kind.CINDER_RIDGE, 1, List.of()); }
            catch (IllegalArgumentException expected) { threw = expected.getMessage().equals("injected outcrop exception"); }
            h.assertTrue(threw && exceptional.writes.values().stream().allMatch(BlockState::isAir), "Exception swallowed or transaction not restored");
        }
        for (boolean throwsOnRollback : new boolean[]{false, true}) {
            var f = new Fixture(h, "cinder_hills", "ash_caverns");
            f.failAt = 4; f.mutateOnFailure = true; f.rejectRollback = !throwsOnRollback; f.throwRollback = throwsOnRollback;
            boolean threw = false;
            try { f.place(false, Kind.CINDER_RIDGE, 1, List.of()); }
            catch (IllegalStateException expected) { threw = expected.getMessage().startsWith("Could not restore rejected G11e outcrop"); }
            h.assertTrue(threw, "Failed/throwing rollback silently returned zero");
        }
        var doubleFailure = new Fixture(h, "cinder_hills", "ash_caverns");
        doubleFailure.failAt = 4; doubleFailure.mutateOnFailure = true;
        doubleFailure.throwOnFailure = true; doubleFailure.throwRollback = true;
        boolean originalRetained = false;
        try { doubleFailure.place(false, Kind.CINDER_RIDGE, 1, List.of()); }
        catch (IllegalStateException expected) {
            for (var suppressed : expected.getSuppressed())
                if ("injected outcrop exception".equals(suppressed.getMessage())) originalRetained = true;
        }
        h.assertTrue(originalRetained, "Recovery failure lost the original write exception");
        pass(h, "both layers: false and mutating-false; propagated exceptions after rollback; failed/throwing recovery explicit");
    }

    private static void pass(GameTestHelper h, String message) {
        org.slf4j.LoggerFactory.getLogger(NetherOutcropGameTests.class).info("NETHER_G11E_GAME_PASS {}", message);
        h.succeed();
    }
}
