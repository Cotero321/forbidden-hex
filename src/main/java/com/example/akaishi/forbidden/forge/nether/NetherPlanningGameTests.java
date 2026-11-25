package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.NetherLandmarkPlanner;
import com.example.akaishi.forbidden.nether.worldgen.NetherPlanningContext;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static com.example.akaishi.forbidden.nether.worldgen.NetherLandmarkPlanner.Status;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class NetherPlanningGameTests {
    private NetherPlanningGameTests() { }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void seededPlanningRepeatabilityAndIndependentNoiseKeys(GameTestHelper helper) throws Exception {
        var generator = NetherEcologyGameTests.generator(helper);
        List<List<String>> seeds = new ArrayList<>();
        for (long seed : NetherTerrainGameTests.SEEDS) {
            var state = NetherPrototypeGameTests.random(helper, seed, NetherWorldgen.G06_SETTINGS);
            var copy = NetherPrototypeGameTests.random(helper, seed, NetherWorldgen.G06_SETTINGS);
            var planner = NetherPlanningContext.forG06(generator, state);
            var repeated = NetherPlanningContext.forG06(generator, copy);
            List<String> records = new ArrayList<>();
            for (int z = -2; z <= 2; z++) for (int x = -2; x <= 2; x++) {
                var palace = planner.palace(x, z);
                var passages = planner.passages(x, z);
                helper.assertTrue(palace.equals(repeated.palace(x, z)) && passages.equals(repeated.passages(x, z)),
                        "Same seed/profile changed planning decisions");
                // Exercise another existing noise and candidate rejection without consuming any planning RNG.
                NetherTerrainGameTests.entranceAllowed(state, x * 157, z * 211);
                planner.passages(x + 9, z - 7);
                helper.assertTrue(palace.equals(planner.palace(x, z)) && passages.equals(planner.passages(x, z)),
                        "Unrelated calls or rejected candidates shifted later plans");
                records.add(palace + "/" + passages);
            }
            seeds.add(List.copyOf(records));
            helper.assertTrue(state.getOrCreateNoise(NetherPlanningContext.PALACE_X)
                    != state.getOrCreateNoise(NetherPlanningContext.PALACE_Z), "Palace X/Z keys were aliased");
        }
        helper.assertTrue(new HashSet<>(seeds).size() == NetherTerrainGameTests.SEEDS.length, "Seed changes did not change layout");
        passed(helper, "seeded", "seeds=" + seeds.size() + " palaceRegions=125 passageCandidates=2000");
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void palacePartitionGeometryNegativeCoordinatesAndSeparation(GameTestHelper helper) {
        var planner = synthetic(.2, 151);
        helper.assertTrue(NetherLandmarkPlanner.palaceRegionAt(-1) == -1
                && NetherLandmarkPlanner.palaceRegionAt(-6144) == -1
                && NetherLandmarkPlanner.palaceRegionAt(-6145) == -2
                && NetherLandmarkPlanner.passageRegionAt(-1) == -1, "Negative cell division truncated toward zero");
        int partitions = 0, rejected = 0;
        for (int z = -3; z <= 3; z++) for (int x = -3; x <= 3; x++) {
            var plan = planner.palace(x, z);
            if (x != 0 || z != 0) {
                // 2026-11-24: one palace per world, only region (0,0).
                helper.assertTrue(plan.status() == Status.REJECTED_SINGLE_PALACE && plan.partitions().isEmpty(),
                        "Non-origin region produced a palace");
                rejected++;
                continue;
            }
            helper.assertTrue(plan.status() == Status.PENDING_TERRAIN, "Synthetic valid palace unexpectedly rejected");
            helper.assertTrue(plan.core().minX() == NetherLandmarkPlanner.SINGLE_PALACE_CORE_X
                    && plan.core().minZ() == NetherLandmarkPlanner.SINGLE_PALACE_CORE_Z, "Single palace left its fixed position");
            helper.assertTrue(plan.core().minX() + 256 == 992 && plan.core().minZ() + 256 == 992, "Palace centre is not (992,992)");
            var parts = plan.partitions();
            helper.assertTrue(parts.size() == 16 && plan.quarterTurns() >= 0 && plan.quarterTurns() < 4, "Invalid palace partition/rotation");
            long area = 0;
            for (var part : parts) {
                area += (part.area().maxX() - part.area().minX()) * (part.area().maxZ() - part.area().minZ());
                helper.assertTrue(part.palaceId().equals(plan.id()) && part.quarterTurns() == plan.quarterTurns()
                        && plan.core().contains(part.area().minX(), part.area().minZ()), "Partition lost shared anchor identity");
                helper.assertTrue(part.area().contains(part.startX(), part.startZ()) && Math.floorMod(part.startX(), 128) == 0
                        && Math.floorMod(part.startZ(), 128) == 0
                        && planner.partitionAt(part.startX(), part.startZ()).orElseThrow().equals(part),
                        "128-block structure slot disagrees with planner");
                helper.assertTrue(planner.partitionAt(part.startX() + 1, part.startZ()).isEmpty()
                        && planner.partitionAt((int) part.area().minX(), (int) part.area().minZ()).isEmpty(),
                        "Unaligned position created a partition start");
                for (var other : parts) if (!other.id().equals(part.id())) helper.assertTrue(!part.area().overlaps(other.area()), "Partitions overlap");
                partitions++;
            }
            helper.assertTrue(area == 512L * 512, "Partitions do not cover palace exactly");
            helper.assertTrue(!plan.core().contains(plan.core().maxX(), plan.core().minZ()), "Half-open eastern boundary included twice");
        }
        helper.assertTrue(partitions == 16 && rejected == 48, "Expected exactly one palace in 49 regions");
        passed(helper, "partitions", "palaces=1 rejected=" + rejected + " partitions=" + partitions + " fixedCore=" + NetherLandmarkPlanner.SINGLE_PALACE_CORE_X + "," + NetherLandmarkPlanner.SINGLE_PALACE_CORE_Z);
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void passageModesBudgetsUniquenessAndPalaceReservation(GameTestHelper helper) {
        var planner = synthetic(.37, 150);
        int pending = 0, blocked = 0;
        for (int z = -8; z <= 8; z++) for (int x = -8; x <= 8; x++) {
            var candidates = planner.passages(x, z);
            helper.assertTrue(candidates.size() == 16, "Incorrect finite candidate bound");
            HashSet<String> positions = new HashSet<>();
            var reservations = planner.nearbyPalaces(x * 1536 + 768, z * 1536 + 768);
            helper.assertTrue(reservations.size() == 9, "Unbounded or incomplete palace neighborhood");
            for (var c : candidates) {
                helper.assertTrue(positions.add(c.x() + "/" + c.z()), "Duplicate passage candidate");
                helper.assertTrue(Math.floorDiv(c.x(), 1536) == x && Math.floorDiv(c.z(), 1536) == z
                        && Math.floorMod(c.x(), 16) == 8 && Math.floorMod(c.z(), 16) == 8, "Passage left its cell/chunk center");
                helper.assertTrue(c.mode() == (c.ordinal() < 8 ? NetherLandmarkPlanner.PassageMode.DIRECT : NetherLandmarkPlanner.PassageMode.CONNECTOR), "Passage mode order changed");
                helper.assertTrue(c.permitsHorizontalConnection(0) && !c.permitsHorizontalConnection(-1)
                        && !c.permitsHorizontalConnection(33), "Invalid connector budget boundary");
                helper.assertTrue(c.permitsHorizontalConnection(32) == (c.ordinal() >= 8), "32-block connector budget changed");
                var envelope = new NetherLandmarkPlanner.Area(c.x() - 8 - c.horizontalBudget(), c.z() - 8 - c.horizontalBudget(),
                        c.x() + 9 + c.horizontalBudget(), c.z() + 9 + c.horizontalBudget());
                boolean overlap = reservations.stream().anyMatch(p -> p.status() == Status.PENDING_TERRAIN && p.reservation().overlaps(envelope));
                helper.assertTrue(overlap == (c.status() == Status.REJECTED_PALACE_RESERVATION), "Passage reservation decision disagrees with geometry");
                if (overlap) { helper.assertTrue(!c.blockingPlanId().isEmpty(), "Missing blocking plan ID"); blocked++; }
                else { helper.assertTrue(c.status() == Status.PENDING_TERRAIN, "Candidate must remain pending real terrain"); pending++; }
            }
        }
        helper.assertTrue(blocked > 0 && pending > 0, "Reservation test never exercised both decisions");
        // 2026-11-24: the only palace sits at a fixed core (736,736), centre (992,992); its reservation must still block
        // passage candidates in the region that contains it. (The former diagonal-corner fixture relied on
        // per-region jitter, which no longer exists.)
        boolean singleBlocked = false;
        for (int i = 0; i < 256 && !singleBlocked; i++) {
            double passageField = i / 17.0;
            var fixed = new NetherLandmarkPlanner((a, b) -> .2, (a, b) -> .2, (a, b) -> .2,
                    (a, b) -> passageField, (a, b) -> 150);
            helper.assertTrue(fixed.palace(0, 0).core().minX() == NetherLandmarkPlanner.SINGLE_PALACE_CORE_X,
                    "Single palace fixture moved");
            singleBlocked = fixed.passages(0, 0).stream().anyMatch(c -> c.status() == Status.REJECTED_PALACE_RESERVATION
                    && c.blockingPlanId().equals("g07_v1/palace/0/0"));
        }
        helper.assertTrue(singleBlocked, "Single palace reservation was never honored");
        passed(helper, "passages", "regions=289 candidates=4624 pending=" + pending + " blocked=" + blocked);
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 200)
    public static void extremeInputsFailClosedWithoutRemoteSampling(GameTestHelper helper) {
        AtomicInteger samples = new AtomicInteger();
        NetherLandmarkPlanner.PlanningField field = (x, z) -> { samples.incrementAndGet(); return Double.MAX_VALUE; };
        var planner = new NetherLandmarkPlanner(field, field, field, field, (x, z) -> 150);
        for (int region : new int[]{Integer.MIN_VALUE, Integer.MAX_VALUE, -5000, 5000}) {
            helper.assertTrue(planner.palace(region, region).status() == Status.REJECTED_WORLD_LIMIT, "Out-of-world palace not rejected");
        }
        for (int region : new int[]{Integer.MIN_VALUE, Integer.MAX_VALUE, -20000, 20000}) {
            for (var c : planner.passages(region, region)) helper.assertTrue(c.status() == Status.REJECTED_WORLD_LIMIT, "Out-of-world passage not rejected");
        }
        long limit = NetherLandmarkPlanner.WORLD_LIMIT;
        var legal = new NetherLandmarkPlanner.Area(-limit, -limit, limit + 1, limit + 1);
        helper.assertTrue(legal.insideWorld() && !legal.expand(1).insideWorld(), "World-boundary inclusive/exclusive convention changed");
        samples.set(0);
        planner.palace(Integer.MAX_VALUE, Integer.MIN_VALUE);
        planner.passages(Integer.MAX_VALUE, Integer.MIN_VALUE);
        helper.assertTrue(samples.get() == 0, "Invalid remote cell invoked planning noise");
        helper.assertTrue(planner.palace(0, 0).status() == Status.PENDING_TERRAIN, "Finite extreme noise escaped bounded indexing");
        var nonfinite = new NetherLandmarkPlanner((x, z) -> Double.NaN, field, field, field, (x, z) -> 150);
        helper.assertTrue(nonfinite.palace(0, 0).status() == Status.REJECTED_PLANNING_NOISE, "NaN planning noise accepted");
        var badPassage = new NetherLandmarkPlanner(field, field, field, (x, z) -> Double.POSITIVE_INFINITY, (x, z) -> 150);
        for (var c : badPassage.passages(0, 0)) helper.assertTrue(c.status() == Status.REJECTED_PLANNING_NOISE, "Nonfinite passage noise accepted");
        for (double height : new double[]{Double.NaN, Double.POSITIVE_INFINITY, 134, 185}) {
            helper.assertTrue(synthetic(.2, height).palace(0, 0).status() == Status.REJECTED_RAW_HEIGHT, "Invalid raw height accepted");
            for (var c : synthetic(.2, height).passages(0, 0)) helper.assertTrue(c.status() == Status.REJECTED_RAW_HEIGHT, "Invalid passage raw height accepted");
        }
        passed(helper, "bounds", "negative/extreme/nonfinite coordinates/noise/raw-height checked");
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 600)
    public static void parallelQueriesAndDensityRemainStableWithoutChunkLoads(GameTestHelper helper) throws Exception {
        var generator = NetherEcologyGameTests.generator(helper);
        var state = NetherPrototypeGameTests.random(helper, NetherTerrainGameTests.SEED, NetherWorldgen.G06_SETTINGS);
        var planner = NetherPlanningContext.forG06(generator, state);
        List<Long> before = densitySignature(state);
        int chunks = helper.getLevel().getChunkSource().getLoadedChunksCount();
        List<CompletableFuture<List<NetherLandmarkPlanner.PassageCandidate>>> futures = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            int x = i % 8 - 4, z = i / 8 - 2;
            futures.add(CompletableFuture.supplyAsync(() -> planner.passages(x, z)));
        }
        for (int i = 31; i >= 0; i--) helper.assertTrue(futures.get(i).join().equals(planner.passages(i % 8 - 4, i / 8 - 2)), "Concurrent/reverse-order planning changed result");
        helper.assertTrue(before.equals(densitySignature(state)), "G07 query altered G06 base density/raw height");
        helper.assertTrue(chunks == helper.getLevel().getChunkSource().getLoadedChunksCount(), "Planning query requested world chunks");
        passed(helper, "parallel", "queries=32 densitySamples=128 chunkCountUnchanged=" + chunks);
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 200)
    public static void planningBindingRejectsOldAndMismatchedProfiles(GameTestHelper helper) throws Exception {
        var g06 = NetherEcologyGameTests.generator(helper);
        var old = NetherTerrainGameTests.generator(helper);
        var state = NetherPrototypeGameTests.random(helper, NetherTerrainGameTests.SEED, NetherWorldgen.G06_SETTINGS);
        for (var generator : List.of(old, new NoiseBasedChunkGenerator(old.getBiomeSource(), g06.generatorSettings()),
                new NoiseBasedChunkGenerator(g06.getBiomeSource(), old.generatorSettings()))) {
            boolean rejected = false;
            try { NetherPlanningContext.forG06(generator, state); } catch (IllegalArgumentException expected) { rejected = true; }
            helper.assertTrue(rejected, "G07 binding silently interpreted another saved generation profile");
        }
        passed(helper, "profiles", "G05/source-settings mismatches rejected; no automatic saved-world migration");
    }

    private static NetherLandmarkPlanner synthetic(double field, double height) {
        return new NetherLandmarkPlanner((x, z) -> field, (x, z) -> field, (x, z) -> field, (x, z) -> field, (x, z) -> height);
    }

    private static double cornerField(boolean xAxis) {
        for (int i = 0; i < 2048; i++) {
            double field = i / 17.0;
            var plan = new NetherLandmarkPlanner((x, z) -> xAxis ? field : .2,
                    (x, z) -> xAxis ? .2 : field, (x, z) -> .2, (x, z) -> .2, (x, z) -> 150).palace(0, 0);
            if ((xAxis ? plan.core().minX() : plan.core().minZ()) == 0) return field;
        }
        throw new AssertionError("Could not construct deterministic palace-corner fixture");
    }

    private static List<Long> densitySignature(net.minecraft.world.level.levelgen.RandomState state) {
        List<Long> result = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            var p = new DensityFunction.SinglePointContext(i * 97 - 3000, 80 + i * 2, i * -113 + 2000);
            result.add(Double.doubleToLongBits(state.router().finalDensity().compute(p)));
            result.add(Double.doubleToLongBits(state.router().depth().compute(p)));
        }
        return result;
    }

    private static void passed(GameTestHelper helper, String check, String details) {
        org.slf4j.LoggerFactory.getLogger(NetherPlanningGameTests.class).info("G07_CHECK_PASS {} {}", check, details);
        helper.succeed();
    }
}
