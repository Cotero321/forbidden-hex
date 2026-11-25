package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.scrub.DecorativeScrubBlock;
import com.example.akaishi.forbidden.nether.scrub.NetherScrub;
import com.example.akaishi.forbidden.nether.worldgen.*;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherTransitionGameTests {
    private NetherTransitionGameTests() { }

    private static final class Fixture {
        final ChunkPos chunk = new ChunkPos(-3, -5);
        final Map<BlockPos, BlockState> writes = new LinkedHashMap<>(), overrides = new HashMap<>();
        final WorldGenLevel world;
        long worldSeed = 20261112;
        int blockReads, biomeReads, calls, failAt = -1;
        boolean flooded, foreign, meadowEdge, mutateOnFailure, throwOnFailure, rejectRollback;

        Fixture(GameTestHelper h, String version, String upper, String lower) {
            var registry = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
            String prefix = "nether/" + version + "_v1/";
            var high = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", prefix + upper)));
            var low = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", prefix + lower)));
            var meadow = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", prefix + "ashen_meadow")));
            var vanilla = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("minecraft", "nether_wastes")));
            var level = h.getLevel().getServer().getLevel(Level.NETHER);
            InvocationHandler handler = (proxy, method, args) -> {
                String name = method.getName();
                if (name.equals("getBlockState")) {
                    var pos = (BlockPos) args[0]; checkOwner(pos); blockReads++;
                    if (writes.containsKey(pos)) return writes.get(pos);
                    if (overrides.containsKey(pos)) return overrides.get(pos);
                    int y = pos.getY();
                    if (y >= 123 && y <= 127) return Blocks.BEDROCK.defaultBlockState();
                    if (y > 148 || y >= 33 && y < 50) return (flooded ? Blocks.LAVA : Blocks.AIR).defaultBlockState();
                    if (y == 148) return switch (upper) {
                        case "ashen_meadow", "duskroot_woodland" -> NetherTerrainBlocks.ASHEN_TURF.get().defaultBlockState();
                        case "cinder_hills" -> NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
                        case "soullight_hollows" -> NetherTerrainBlocks.SOUL_SILT.get().defaultBlockState();
                        default -> NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState();
                    };
                    return (lower.equals("sulfur_rifts") ? NetherTerrainBlocks.SULFUR_CRUST
                            : NetherTerrainBlocks.ASH_SOIL).get().defaultBlockState();
                }
                if (name.equals("getFluidState")) return ((WorldGenLevel) proxy).getBlockState((BlockPos) args[0]).getFluidState();
                if (name.equals("getBiome")) {
                    var pos = (BlockPos) args[0]; checkOwner(pos); biomeReads++;
                    return foreign ? vanilla : pos.getY() < 128 ? low
                            : meadowEdge && pos.getX() > origin(false).getX() ? meadow : high;
                }
                if (name.equals("getSeed")) {
                    if (!version.equals("g11f")) throw new AssertionError("Legacy E consulted F field/seed");
                    return worldSeed;
                }
                if (name.equals("setBlock")) {
                    var pos = ((BlockPos) args[0]).immutable(); checkOwner(pos);
                    if (pos.getY() < 8 || pos.getY() > 254 || pos.getY() >= 123 && pos.getY() <= 127)
                        throw new AssertionError("F layer violation " + pos);
                    var state = (BlockState) args[1];
                    if (rejectRollback && state.isAir() && writes.containsKey(pos)) return false;
                    if (calls++ == failAt) {
                        if (mutateOnFailure) writes.put(pos, state);
                        if (throwOnFailure) throw new IllegalStateException("fixture writer failed after mutation");
                        return false;
                    }
                    writes.put(pos, state); return true;
                }
                if (name.equals("getLevel")) return level;
                if (name.equals("getMinBuildHeight")) return 0;
                if (name.equals("getHeight") && args == null || name.equals("getMaxBuildHeight")) return 256;
                if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args == null ? new Object[0] : args);
                throw new AssertionError("Unexpected F fixture operation " + method);
            };
            world = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class}, handler);
        }
        void checkOwner(BlockPos p) {
            if ((p.getX() >> 4) != chunk.x || (p.getZ() >> 4) != chunk.z)
                throw new AssertionError("F neighbor chunk read/write " + p);
        }
        BlockPos origin(boolean lower) { return new BlockPos(chunk.getMinBlockX() + 8, lower ? 33 : 149, chunk.getMinBlockZ() + 8); }
        int scrub(boolean lower, long seed, List<NetherEcologyReservations.Mask> masks) {
            return NetherScrubFeature.placeAt(world, chunk, origin(lower), RandomSource.create(seed), masks, new int[]{128});
        }
        int cover(boolean lower, long seed, List<NetherEcologyReservations.Mask> masks) {
            return NetherGroundcoverFeature.placePatch(world, chunk, origin(lower), RandomSource.create(seed), masks);
        }
        long count(Block block) { return writes.values().stream().filter(s -> s.is(block)).count(); }
    }

    private static long seedFor(BlockPos p, boolean high) {
        for (long seed = 0; seed < 10000; seed++) {
            double n = NetherHabitatTransitions.field(seed, p.getX(), p.getZ());
            if (high ? n > .75 : n < .25) return seed;
        }
        throw new AssertionError("No dispersed field seed");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11fSpatialFieldAndBarrenCoreGradient(GameTestHelper h) {
        double min = 1, max = 0;
        for (int z = -65; z <= 65; z++) for (int x = -65; x <= 65; x++) {
            double n = NetherHabitatTransitions.field(20261112, x, z);
            h.assertTrue(n >= 0 && n <= 1 && n == NetherHabitatTransitions.field(20261112, x, z), "Field range/determinism");
            h.assertTrue(Math.abs(n - NetherHabitatTransitions.field(20261112, x + 1, z)) < .05, "Field discontinuity at lattice/chunk border");
            min = Math.min(min, n); max = Math.max(max, n);
        }
        h.assertTrue(max - min > .5 && NetherHabitatTransitions.field(1, -48, -80)
                != NetherHabitatTransitions.field(2, -48, -80), "Field lacks seed/spatial variation");
        var bare = new NetherHabitatTransitions.Site(false, false, 0, 0, .8);
        var edge = new NetherHabitatTransitions.Site(true, false, 0, 0, .8);
        h.assertTrue(!NetherHabitatTransitions.scrubAllowed("obsidian_tables", bare)
                && NetherHabitatTransitions.scrubAllowed("obsidian_tables", edge), "Barren core or sediment edge lost");
        pass(h, "smooth seeded field including negative borders; bare core remains open, sediment edge accepted");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11fLocalSamplingOwnerBudgetAndEcotone(GameTestHelper h) {
        var f = new Fixture(h, "g11f", "duskroot_woodland", "ash_caverns");
        f.meadowEdge = true;
        var p = f.origin(false); int[] budget = {12};
        var host = NetherTerrainBlocks.ASHEN_TURF.get().defaultBlockState();
        var site = NetherHabitatTransitions.sample(f.world, f.chunk, p, Blocks.AIR.defaultBlockState(), host, budget);
        h.assertTrue(budget[0] == 0 && f.blockReads == 8 && f.biomeReads == 4
                && site.meadowNeighbors() == 1 && site.woodlandNeighbors() == 3 && site.sediment(), "Local sample did not honor twelve-read contract/ecotone");
        int before = f.blockReads + f.biomeReads;
        NetherHabitatTransitions.sample(f.world, f.chunk, p, Blocks.AIR.defaultBlockState(), host, new int[]{2});
        NetherHabitatTransitions.sample(f.world, f.chunk, p.offset(16, 0, 0), Blocks.AIR.defaultBlockState(), host, new int[]{128});
        h.assertTrue(f.blockReads + f.biomeReads == before, "Exhausted/foreign sample performed reads");
        int[] shared = {128};
        for (int i = 0; i < 100; i++) NetherHabitatTransitions.sample(f.world, f.chunk, p,
                Blocks.AIR.defaultBlockState(), host, shared);
        h.assertTrue(shared[0] >= 0 && shared[0] < 3 && f.blockReads + f.biomeReads - before <= 128, "Shared neighbor budget exceeded");
        var corner = new BlockPos(f.chunk.getMinBlockX(), 149, f.chunk.getMinBlockZ());
        int[] cornerBudget = {12};
        NetherHabitatTransitions.sample(f.world, f.chunk, corner, Blocks.AIR.defaultBlockState(), host, cornerBudget);
        h.assertTrue(cornerBudget[0] == 6, "Corner should inspect only two owned directions");
        pass(h, "12 additional reads/sample; shared128 ceiling; no external owner reads; woodland/meadow neighbors distinguished");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11fScrubSedimentTransitionAndLegacyIsolation(GameTestHelper h) {
        var bare = new Fixture(h, "g11f", "obsidian_tables", "ash_caverns");
        bare.worldSeed = seedFor(bare.origin(false), true);
        h.assertTrue(bare.scrub(false, 4, List.of()) == 0 && bare.calls == 0, "Bare obsidian core was planted");
        var edge = new Fixture(h, "g11f", "obsidian_tables", "ash_caverns");
        edge.worldSeed = bare.worldSeed;
        edge.overrides.put(edge.origin(false).relative(Direction.EAST, 2).below(), NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState());
        h.assertTrue(edge.scrub(false, 4, List.of()) == 1, "Two-block sediment edge missing");
        var legacy = new Fixture(h, "g11e", "obsidian_tables", "ash_caverns");
        legacy.overrides.put(legacy.origin(false).relative(Direction.EAST, 2).below(), NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState());
        h.assertTrue(legacy.scrub(false, 4, List.of()) == 0 && legacy.calls == 0, "F sediment policy leaked into E");
        for (int y : new int[]{7, 123, 124, 127, 255, 256}) {
            var f = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns");
            h.assertTrue(NetherScrubFeature.placeAt(f.world, f.chunk, f.origin(false).atY(y), RandomSource.create(4), List.of(), new int[]{128}) == 0
                    && f.calls == 0, "F layer write " + y);
        }
        pass(h, "F sediment extends two blocks; E retains one-block policy without consulting seed; divider/ceiling excluded");
    }

    @GameTest(template="brewing_empty", timeoutTicks=600)
    public static void g11fLowerHabitatsAndWoodlandEdge(GameTestHelper h) {
        Map<String, Map<Block, Integer>> species = new HashMap<>();
        for (String habitat : List.of("ash_caverns", "rootbound_caves", "sulfur_rifts")) {
            Map<Block, Integer> counts = new HashMap<>();
            for (int i = 0; i < 96; i++) {
                var f = new Fixture(h, "g11f", "ashen_meadow", habitat);
                f.worldSeed = seedFor(f.origin(true), true);
                if (habitat.equals("sulfur_rifts")) f.overrides.put(f.origin(true), NetherGroundcover.THIN_ASH_LAYER.get().defaultBlockState());
                h.assertTrue(f.scrub(true, i * 341873128712L + 132897987541L, List.of()) == 1, "Lower positive habitat missing " + habitat);
                var state = f.writes.get(f.origin(true));
                h.assertTrue(state.getBlock() instanceof DecorativeScrubBlock && state.canSurvive(f.world, f.origin(true)), "Invalid lower output");
                counts.merge(state.getBlock(), 1, Integer::sum);
            }
            species.put(habitat, counts);
        }
        var ash = species.get("ash_caverns");
        h.assertTrue(ash.size() == 2 && ash.getOrDefault(NetherScrub.ASH_STAR_FLOWER.get(), 0)
                > ash.getOrDefault(NetherScrub.ASH_THORN_SHRUB.get(), 0), "Ash cavern small flowers not dominant");
        h.assertTrue(species.get("rootbound_caves").equals(Map.of(NetherScrub.WEATHERED_ROOT_REMAINS.get(), 96))
                && species.get("sulfur_rifts").equals(Map.of(NetherScrub.CINDER_SCRUB.get(), 96)), "Root/sulfur identity mixed");
        int interiorRoots = 0, edgeRoots = 0;
        for (int i = 0; i < 128; i++) {
            var interior = new Fixture(h, "g11f", "duskroot_woodland", "ash_caverns");
            var edge = new Fixture(h, "g11f", "duskroot_woodland", "ash_caverns"); edge.meadowEdge = true;
            interior.worldSeed = edge.worldSeed = seedFor(interior.origin(false), true);
            long seed = i * 341873128712L + 132897987541L;
            h.assertTrue(interior.scrub(false, seed, List.of()) == 1 && edge.scrub(false, seed, List.of()) == 1, "Woodland control missing");
            interiorRoots += interior.count(NetherScrub.WEATHERED_ROOT_REMAINS.get());
            edgeRoots += edge.count(NetherScrub.WEATHERED_ROOT_REMAINS.get());
        }
        h.assertTrue(interiorRoots > edgeRoots && edgeRoots > 0, "Meadow edge did not blend root/flower distribution");
        pass(h, "ash flowers dominate; root-only/cinder-only lower habitats; woodland meadow edge has fewer roots than interior");
    }

    @GameTest(template="brewing_empty", timeoutTicks=600)
    public static void g11fChunkDeterminismAndUnchangedCeilings(GameTestHelper h) {
        int scrubTotal = 0, empty = 0;
        for (int i = 0; i < 80; i++) {
            long seed = i * 341873128712L + 132897987541L;
            var a = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns");
            var b = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns");
            int count = NetherScrubFeature.placeInChunk(a.world, a.chunk, RandomSource.create(seed), List.of());
            h.assertTrue(count == NetherScrubFeature.placeInChunk(b.world, b.chunk, RandomSource.create(seed), List.of())
                    && a.writes.equals(b.writes) && count <= 16, "F scrub chunk determinism/ceiling");
            for (boolean lower : new boolean[]{false, true}) h.assertTrue(a.writes.keySet().stream()
                    .filter(p -> (p.getY() < 128) == lower).count() <= 8, "F scrub layer ceiling");
            scrubTotal += count; if (count == 0) empty++;
            var c = new Fixture(h, "g11f", "obsidian_tables", "rootbound_caves");
            var d = new Fixture(h, "g11f", "obsidian_tables", "rootbound_caves");
            int cover = NetherGroundcoverFeature.placeInChunk(c.world, c.chunk, RandomSource.create(seed), List.of());
            h.assertTrue(cover == NetherGroundcoverFeature.placeInChunk(d.world, d.chunk, RandomSource.create(seed), List.of())
                    && c.writes.equals(d.writes) && cover <= 162, "F groundcover chunk determinism/ceiling");
        }
        h.assertTrue(scrubTotal > 0 && empty > 0, "F scrub missing or blanket coverage");
        h.assertTrue(NetherVegetationFeature.DECORATIVE_ATTEMPTS == 40
                && NetherVegetationFeature.FLOWER_PATCH_CHANCE == 4
                && NetherVegetationFeature.FLOWER_PATCH_ATTEMPTS == 3, "Existing decorative/resource attempt budgets changed");
        pass(h, "80 dispersed seeds: F scrub/cover deterministic; <=8/layer/16 scrub and162 cover; grass40 flower1/4x3 retained");
    }

    @GameTest(template="brewing_empty", timeoutTicks=600)
    public static void g11fGroundcoverProfilesAndRidgeVariation(GameTestHelper h) {
        Map<String, Fixture> covers = new HashMap<>();
        for (String habitat : List.of("ash_caverns", "rootbound_caves", "sulfur_rifts")) {
            var a = new Fixture(h, "g11f", "obsidian_tables", habitat);
            var b = new Fixture(h, "g11f", "obsidian_tables", habitat);
            a.worldSeed = b.worldSeed = seedFor(a.origin(true), true);
            int n = a.cover(true, 23, List.of());
            h.assertTrue(n > 0 && n <= NetherGroundcoverFeature.MAX_PATCH_BLOCKS && n == b.cover(true, 23, List.of())
                    && a.writes.equals(b.writes), "F cover determinism/budget " + habitat);
            for (var entry : a.writes.entrySet()) h.assertTrue(entry.getValue().getBlock() instanceof GroundcoverBlock
                    && entry.getValue().canSurvive(a.world, entry.getKey()), "Cover host mismatch");
            covers.put(habitat, a);
        }
        h.assertTrue(covers.get("ash_caverns").count(NetherGroundcover.THIN_ASH_LAYER.get())
                > covers.get("sulfur_rifts").count(NetherGroundcover.THIN_ASH_LAYER.get()), "Ash deposition indistinguishable from sulfur valley");
        h.assertTrue(covers.get("rootbound_caves").count(NetherGroundcover.SCREE_RUBBLE.get()) > 0
                && covers.get("rootbound_caves").count(NetherGroundcover.DRY_GRASS_TUFT.get()) > 0, "Root cave debris missing");
        for (boolean high : new boolean[]{false, true}) {
            var f = new Fixture(h, "g11f", "cinder_hills", "sulfur_rifts");
            f.worldSeed = seedFor(f.origin(false), high);
            int n = NetherOutcropFeature.placeOutcrop(f.world, f.chunk, f.origin(false), NetherOutcropFeature.Kind.CINDER_RIDGE,
                    RandomSource.create(7), List.of());
            h.assertTrue(n > 0 && n <= NetherOutcropFeature.MAX_BLOCKS_PER_LAYER, "Ridge positive/budget");
            int width = f.writes.keySet().stream().mapToInt(BlockPos::getX).max().orElseThrow()
                    - f.writes.keySet().stream().mapToInt(BlockPos::getX).min().orElseThrow() + 1;
            int depth = f.writes.keySet().stream().mapToInt(BlockPos::getZ).max().orElseThrow()
                    - f.writes.keySet().stream().mapToInt(BlockPos::getZ).min().orElseThrow() + 1;
            h.assertTrue(Math.max(width, depth) == (high ? 9 : 7), "Short/long ridge profile not selected");
        }
        pass(h, "lower deposition/debris palettes differ, deterministic <=81 patches; seeded 7/9-block cinder ridge profiles within160 writes");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11fProtectedSitesAndTransactionalFailures(GameTestHelper h) {
        for (boolean lower : new boolean[]{false, true}) {
            var control = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns");
            control.worldSeed = seedFor(control.origin(lower), true);
            h.assertTrue(control.cover(lower, 23, List.of()) > 0, "Positive cover control missing");
            var p = control.origin(lower);
            var mask = new NetherEcologyReservations.Mask(new NetherLandmarkPlanner.Area(p.getX(), p.getZ(), p.getX() + 1, p.getZ() + 1), p.getY(), p.getY());
            var masked = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns"); masked.worldSeed = control.worldSeed;
            h.assertTrue(masked.cover(lower, 23, List.of(mask)) == 0 && masked.calls == 0, "Mask written");
            var fluid = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns"); fluid.flooded = true;
            h.assertTrue(fluid.cover(lower, 23, List.of()) == 0 && fluid.calls == 0, "Fluid replaced");
            var foreign = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns"); foreign.foreign = true;
            h.assertTrue(foreign.cover(lower, 23, List.of()) == 0 && foreign.calls == 0, "Foreign biome written");
            for (boolean throwing : new boolean[]{false, true}) {
                var failed = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns"); failed.worldSeed = control.worldSeed;
                failed.failAt = 2; failed.mutateOnFailure = true; failed.throwOnFailure = throwing;
                boolean threw = false; int n = -1;
                try { n = failed.cover(lower, 23, List.of()); }
                catch (IllegalStateException failure) { threw = failure.getMessage().equals("fixture writer failed after mutation"); }
                h.assertTrue(throwing ? threw : n == 0, "Failure result lost");
                h.assertTrue(failed.writes.values().stream().allMatch(BlockState::isAir), "Partial F cover survived failure");
            }
            var unrestorable = new Fixture(h, "g11f", "ashen_meadow", "ash_caverns"); unrestorable.worldSeed = control.worldSeed;
            unrestorable.failAt = 2; unrestorable.mutateOnFailure = true; unrestorable.rejectRollback = true;
            boolean threw = false;
            try { unrestorable.cover(lower, 23, List.of()); }
            catch (IllegalStateException failure) { threw = failure.getMessage().startsWith("Could not restore rejected G11f habitat"); }
            h.assertTrue(threw, "Rollback rejection hidden");
        }
        pass(h, "positive/mask/fluid/foreign controls; false/exception after mutation rollback; recovery rejection explicit in both layers");
    }

    private static void pass(GameTestHelper h, String message) {
        org.slf4j.LoggerFactory.getLogger(NetherTransitionGameTests.class).info("NETHER_G11F_GAME_PASS {}", message);
        h.succeed();
    }
}
