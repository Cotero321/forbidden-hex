package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.worldgen.NetherEcologyReservations;
import com.example.akaishi.forbidden.nether.worldgen.NetherGroundcoverFeature;
import com.example.akaishi.forbidden.nether.worldgen.NetherLandmarkPlanner;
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
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherGroundcoverGameTests {
    private NetherGroundcoverGameTests() { }

    private static final class Fixture {
        final ChunkPos chunk = new ChunkPos(-3, -5);
        final Map<BlockPos, BlockState> writes = new LinkedHashMap<>(), overrides = new HashMap<>();
        final WorldGenLevel world;
        boolean flooded, wrongHost, foreignHalf, mutateOnFailure, rejectRollback;
        int failAt = -1, calls;

        Fixture(GameTestHelper helper, String upper, String lower) {
            var registry = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
            var high = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", "nether/g11d_v1/" + upper)));
            var low = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", "nether/g11d_v1/" + lower)));
            var foreign = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("minecraft", "nether_wastes")));
            var level = helper.getLevel().getServer().getLevel(Level.NETHER);
            InvocationHandler handler = (proxy, method, args) -> {
                String name = method.getName();
                if (name.equals("getBlockState")) {
                    var pos = (BlockPos) args[0]; checkOwner(pos);
                    if (writes.containsKey(pos)) return writes.get(pos);
                    if (overrides.containsKey(pos)) return overrides.get(pos);
                    int y = pos.getY();
                    if (y >= 123 && y <= 127) return Blocks.BEDROCK.defaultBlockState();
                    if (y > 148 || y >= 33 && y < 50) return (flooded ? Blocks.LAVA : Blocks.AIR).defaultBlockState();
                    if (wrongHost) return Blocks.STONE_BRICKS.defaultBlockState();
                    if (y == 148) return switch (upper) {
                        case "ashen_meadow" -> NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState();
                        case "soullight_hollows" -> NetherTerrainBlocks.SOUL_SILT.get().defaultBlockState();
                        case "cinder_hills" -> NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
                        default -> NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState();
                    };
                    return (lower.equals("sulfur_rifts") ? NetherTerrainBlocks.SULFUR_CRUST : NetherTerrainBlocks.ASH_SOIL).get().defaultBlockState();
                }
                if (name.equals("getFluidState")) return ((WorldGenLevel) proxy).getBlockState((BlockPos) args[0]).getFluidState();
                if (name.equals("getBiome")) {
                    var pos = (BlockPos) args[0]; checkOwner(pos);
                    return foreignHalf && pos.getX() > origin(false).getX() ? foreign : pos.getY() < 128 ? low : high;
                }
                if (name.equals("setBlock")) {
                    var pos = ((BlockPos) args[0]).immutable(); checkOwner(pos);
                    if (pos.getY() < 8 || pos.getY() > 255 || pos.getY() >= 123 && pos.getY() <= 127)
                        throw new AssertionError("G11d layer violation " + pos);
                    if (rejectRollback && ((BlockState)args[1]).isAir() && writes.containsKey(pos)) return false;
                    if (calls++ == failAt) {
                        if (mutateOnFailure) writes.put(pos, (BlockState)args[1]);
                        return false;
                    }
                    writes.put(pos, (BlockState) args[1]); return true;
                }
                if (name.equals("getLevel")) return level;
                if (name.equals("getMinBuildHeight")) return 0;
                if (name.equals("getHeight") && args == null || name.equals("getMaxBuildHeight")) return 256;
                if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args == null ? new Object[0] : args);
                throw new AssertionError("Unexpected G11d fixture operation " + method);
            };
            world = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class}, handler);
        }

        void checkOwner(BlockPos pos) {
            if ((pos.getX() >> 4) != chunk.x || (pos.getZ() >> 4) != chunk.z)
                throw new AssertionError("G11d neighboring chunk access " + pos);
        }
        BlockPos origin(boolean lower) { return new BlockPos(chunk.getMinBlockX() + 8, lower ? 33 : 149, chunk.getMinBlockZ() + 8); }
        int patch(boolean lower, long seed, List<NetherEcologyReservations.Mask> masks) {
            return NetherGroundcoverFeature.placePatch(world, chunk, origin(lower), RandomSource.create(seed), masks);
        }
        int run(long seed) { return NetherGroundcoverFeature.placeInChunk(world, chunk, RandomSource.create(seed), List.of()); }
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11dStaticDecorativeBlocksAndCollisionContract(GameTestHelper helper) {
        helper.assertTrue(NetherGroundcover.all().size() == 4, "Expected four G11d blocks");
        for (var supplier : NetherGroundcover.all()) {
            var block = supplier.get(); var state = block.defaultBlockState();
            helper.assertTrue(block instanceof GroundcoverBlock && !(block instanceof BonemealableBlock)
                    && !(block instanceof CropBlock) && !state.isRandomlyTicking(), "G11d acquired crop/growth behavior");
        }
        var context = CollisionContext.empty(); var getter = EmptyBlockGetter.INSTANCE; var pos = BlockPos.ZERO;
        var ash = NetherGroundcover.THIN_ASH_LAYER.get().defaultBlockState();
        var rubble = NetherGroundcover.SCREE_RUBBLE.get().defaultBlockState();
        helper.assertTrue(ash.getShape(getter, pos).max(Direction.Axis.Y) == 2D / 16
                && ash.getCollisionShape(getter, pos, context).max(Direction.Axis.Y) == 2D / 16, "Ash fixed thin shape");
        helper.assertTrue(rubble.getCollisionShape(getter, pos, context).max(Direction.Axis.Y) == 4D / 16, "Rubble step height");
        for (var supplier : List.of(NetherGroundcover.DARK_CRUST_LICHEN, NetherGroundcover.DRY_GRASS_TUFT))
            helper.assertTrue(supplier.get().defaultBlockState().getCollisionShape(getter, pos, context).isEmpty(), "Decorative plant collision");
        var fixture = new Fixture(helper, "obsidian_tables", "ash_caverns");
        for (var supplier : NetherGroundcover.all()) helper.assertTrue(supplier.get().defaultBlockState().canSurvive(fixture.world, fixture.origin(false)), "Rock support");
        fixture.overrides.put(fixture.origin(false).below(), Blocks.STONE_BRICKS.defaultBlockState());
        for (var supplier : NetherGroundcover.all()) helper.assertTrue(!supplier.get().defaultBlockState().canSurvive(fixture.world, fixture.origin(false)), "Artificial support accepted");
        pass(helper, "four static decorative blocks; no random tick/bonemeal/crop; collision and substrate contracts");
    }

    @GameTest(template="brewing_empty", timeoutTicks=600)
    public static void g11dBoundedDeterministicHabitatsAndBareGround(GameTestHelper helper) {
        int upperChunks = 0, lowerChunks = 0, total = 0;
        for (long seed = 0; seed < 128; seed++) {
            var a = new Fixture(helper, "obsidian_tables", "ash_caverns");
            var b = new Fixture(helper, "obsidian_tables", "ash_caverns");
            int placed = a.run(seed);
            helper.assertTrue(placed == b.run(seed) && a.writes.equals(b.writes), "Same seed changed habitat");
            helper.assertTrue(placed <= NetherGroundcoverFeature.MAX_BLOCKS_PER_CHUNK, "Chunk budget exceeded");
            var upper = a.writes.entrySet().stream().filter(e -> e.getKey().getY() >= 128).toList();
            var lower = a.writes.entrySet().stream().filter(e -> e.getKey().getY() < 128).toList();
            for (var patch : List.of(upper, lower)) if (!patch.isEmpty()) {
                helper.assertTrue(patch.size() <= NetherGroundcoverFeature.MAX_PATCH_BLOCKS, "Per-layer budget exceeded");
                int minX = patch.stream().mapToInt(e -> e.getKey().getX()).min().orElseThrow();
                int maxX = patch.stream().mapToInt(e -> e.getKey().getX()).max().orElseThrow();
                int minZ = patch.stream().mapToInt(e -> e.getKey().getZ()).min().orElseThrow();
                int maxZ = patch.stream().mapToInt(e -> e.getKey().getZ()).max().orElseThrow();
                helper.assertTrue(maxX - minX <= 8 && maxZ - minZ <= 8, "Habitat spread across field");
                helper.assertTrue(patch.size() < 256 / 3, "Bare rock majority lost");
            }
            for (var entry : a.writes.entrySet()) helper.assertTrue(NetherGroundcoverFeature.isGroundcover(entry.getValue())
                    && entry.getValue().canSurvive(a.world, entry.getKey()), "Nondecorative/unsupported worldgen output");
            if (!upper.isEmpty()) upperChunks++;
            if (!lower.isEmpty()) lowerChunks++;
            total += placed;
        }
        helper.assertTrue(upperChunks > 30 && upperChunks < 125 && lowerChunks > 15 && lowerChunks < 80,
                "Habitat distribution missing or ubiquitous " + upperChunks + "/" + lowerChunks);
        pass(helper, "128 seeds; negative owner chunk; deterministic; upper=" + upperChunks + " lower=" + lowerChunks + " blocks=" + total + "; bounded bare-ground patches");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11dWholePatchMasksObstaclesFluidsAndBiomeEdges(GameTestHelper helper) {
        for (boolean lower : new boolean[]{false, true}) {
            var good = new Fixture(helper, "obsidian_tables", "sulfur_rifts");
            int placed = good.patch(lower, 20261112, List.of());
            helper.assertTrue(placed > 5, "Positive habitat control missing");
            var block = good.writes.keySet().stream().filter(p -> !p.equals(good.origin(lower))).findFirst().orElseThrow();
            var partial = new NetherEcologyReservations.Mask(new NetherLandmarkPlanner.Area(block.getX(), block.getZ(), block.getX() + 1, block.getZ() + 1), block.getY(), block.getY());
            var full = new NetherEcologyReservations.Mask(new NetherLandmarkPlanner.Area(good.chunk.getMinBlockX(), good.chunk.getMinBlockZ(), good.chunk.getMinBlockX() + 16, good.chunk.getMinBlockZ() + 16), 0, 255);
            for (var mask : List.of(partial, full)) {
                var f = new Fixture(helper, "obsidian_tables", "sulfur_rifts");
                helper.assertTrue(f.patch(lower, 20261112, List.of(mask)) == 0 && f.calls == 0, "Masked footprint was clipped/partially written");
            }
            for (var obstacle : List.of(Blocks.STONE_BRICKS.defaultBlockState(), Blocks.LAVA.defaultBlockState(), NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState())) {
                var f = new Fixture(helper, "obsidian_tables", "sulfur_rifts"); f.overrides.put(block, obstacle);
                helper.assertTrue(f.patch(lower, 20261112, List.of()) == 0 && f.calls == 0, "Partial habitat through obstacle");
            }
            var f = new Fixture(helper, "obsidian_tables", "sulfur_rifts"); f.flooded = true;
            helper.assertTrue(f.patch(lower, 20261112, List.of()) == 0 && f.calls == 0, "Flooded habitat");
            f = new Fixture(helper, "obsidian_tables", "sulfur_rifts"); f.wrongHost = true;
            helper.assertTrue(f.patch(lower, 20261112, List.of()) == 0 && f.calls == 0, "Artificial host habitat");
            f = new Fixture(helper, "obsidian_tables", "sulfur_rifts"); f.foreignHalf = true;
            helper.assertTrue(f.patch(lower, 20261112, List.of()) == 0 && f.calls == 0, "Cross-biome clipped habitat");
        }
        pass(helper, "upper/lower complete preflight; full/partial masks, obstacles, fluids, artificial support, actual biome edge zero writes");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11dRollbackAndDividerOwnerBoundary(GameTestHelper helper) {
        for (boolean lower : new boolean[]{false, true}) {
            var f = new Fixture(helper, "obsidian_tables", "sulfur_rifts"); f.failAt = 3;
            helper.assertTrue(f.patch(lower, 17, List.of()) == 0 && f.calls > 3, "Partial write failure ignored/no rollback");
            helper.assertTrue(f.writes.values().stream().allMatch(BlockState::isAir), "Failed habitat left blocks behind");
            f = new Fixture(helper, "obsidian_tables", "sulfur_rifts"); f.failAt = 3; f.mutateOnFailure = true;
            helper.assertTrue(f.patch(lower, 17, List.of()) == 0
                    && f.writes.values().stream().allMatch(BlockState::isAir), "Mutating failure was not fully restored");
            f = new Fixture(helper, "obsidian_tables", "sulfur_rifts"); f.failAt = 3; f.rejectRollback = true;
            boolean rejected = false;
            try { f.patch(lower, 17, List.of()); }
            catch (IllegalStateException expected) { rejected = expected.getMessage().startsWith("Could not restore rejected G11d habitat"); }
            helper.assertTrue(rejected, "Failed rollback silently reported clean zero writes");
        }
        for (int y : new int[]{7, 123, 124, 127, 256}) {
            var f = new Fixture(helper, "obsidian_tables", "sulfur_rifts");
            helper.assertTrue(NetherGroundcoverFeature.placePatch(f.world, f.chunk, f.origin(false).atY(y), RandomSource.create(0), List.of()) == 0
                    && f.calls == 0, "Divider/world boundary write " + y);
        }
        var f = new Fixture(helper, "obsidian_tables", "sulfur_rifts");
        var edge = new BlockPos(f.chunk.getMinBlockX(), f.origin(false).getY(), f.origin(false).getZ());
        helper.assertTrue(NetherGroundcoverFeature.placePatch(f.world, f.chunk, edge, RandomSource.create(0), List.of()) == 0 && f.calls == 0, "Owner edge was clipped");
        pass(helper, "failed writer restores air; owner edge and Y7/123/124/127/256 zero-write rejection");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void g11dHabitatWhitelistAndResourceExclusion(GameTestHelper helper) {
        for (String upper : List.of("obsidian_tables", "ashen_meadow", "cinder_hills", "soullight_hollows"))
            for (String lower : List.of("ash_caverns", "rootbound_caves", "sulfur_rifts")) {
                var f = new Fixture(helper, upper, lower);
                helper.assertTrue(f.patch(false, 7, List.of()) > 0 && f.patch(true, 19, List.of()) > 0, "Missing habitat " + upper + "/" + lower);
                helper.assertTrue(f.writes.values().stream().allMatch(NetherGroundcoverFeature::isGroundcover)
                        && f.writes.values().stream().noneMatch(s -> s.getBlock() instanceof CropBlock || s.getBlock() instanceof BonemealableBlock), "Resource plant entered decorative budget");
            }
        var forest = new Fixture(helper, "duskroot_woodland", "ash_caverns");
        helper.assertTrue(forest.patch(false, 7, List.of()) == 0 && forest.calls == 0, "Forest became barren-land habitat");
        var vanilla = new Fixture(helper, "obsidian_tables", "sulfur_rifts"); vanilla.foreignHalf = true;
        var foreignAnchor = vanilla.origin(false).offset(2, 0, 0);
        helper.assertTrue(NetherGroundcoverFeature.placePatch(vanilla.world, vanilla.chunk, foreignAnchor, RandomSource.create(7), List.of()) == 0 && vanilla.calls == 0, "Vanilla biome received custom patch");
        pass(helper, "four upper/three lower habitats; forest and vanilla rejected; no crop, flower, fuel or bonemeal output");
    }

    @GameTest(template="brewing_empty", timeoutTicks=400)
    public static void batch2cAshLayerStacksDropsAndRecipe(GameTestHelper helper) {
        var ash = NetherGroundcover.THIN_ASH_LAYER.get();
        var layers = com.example.akaishi.forbidden.nether.groundcover.AshLayerBlock.LAYERS;
        helper.assertTrue(ash instanceof com.example.akaishi.forbidden.nether.groundcover.AshLayerBlock && ash instanceof GroundcoverBlock
                && ash.defaultBlockState().getValue(layers) == 1 && ash.getStateDefinition().getPossibleStates().size() == 8, "Ash layer states");
        for (var supplier : List.of(NetherGroundcover.SCREE_RUBBLE, NetherGroundcover.DARK_CRUST_LICHEN, NetherGroundcover.DRY_GRASS_TUFT))
            helper.assertTrue(supplier.get().getStateDefinition().getPossibleStates().size() == 1, "Other groundcover gained states " + supplier.getId());
        var context = CollisionContext.empty(); var getter = EmptyBlockGetter.INSTANCE; var level = helper.getLevel();
        var dropAt = helper.absolutePos(new BlockPos(3, 2, 3));
        for (int n = 1; n <= 8; n++) {
            var state = ash.defaultBlockState().setValue(layers, n);
            helper.assertTrue(state.getShape(getter, BlockPos.ZERO).max(Direction.Axis.Y) == n * 2D / 16
                    && state.getCollisionShape(getter, BlockPos.ZERO, context).max(Direction.Axis.Y) == n * 2D / 16, "Ash height layers=" + n);
            var drops = net.minecraft.world.level.block.Block.getDrops(state, level, dropAt, null);
            helper.assertTrue(drops.size() == 1 && drops.get(0).is(ash.asItem()) && drops.get(0).getCount() == n, "Ash drops layers=" + n + " " + drops);
        }
        var floor = new BlockPos(1, 1, 1); var cell = floor.above();
        helper.setBlock(floor, NetherTerrainBlocks.CINDERSTONE.get());
        helper.setBlock(cell, ash.defaultBlockState());
        var abs = helper.absolutePos(cell); var player = helper.makeMockPlayer();
        for (int n = 2; n <= 9; n++) {
            var stack = new net.minecraft.world.item.ItemStack(ash.asItem());
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(abs), Direction.UP, abs, false);
            stack.useOn(new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
            var now = level.getBlockState(abs);
            helper.assertTrue(now.is(ash) && now.getValue(layers) == Math.min(n, 8), "Ash stacking step " + n + " " + now);
        }
        helper.assertTrue(level.getBlockState(abs.above()).isAir(), "Ash stacked past 8 layers");
        var recipe = level.getRecipeManager().byKey(new ResourceLocation("forbidden_hex", "thin_ash_layer_from_packed_ash"));
        helper.assertTrue(recipe.isPresent(), "Packed ash split recipe missing");
        var out = recipe.get().getResultItem(level.registryAccess()); var inputs = recipe.get().getIngredients();
        helper.assertTrue(out.is(ash.asItem()) && out.getCount() == 8, "Packed ash split result " + out);
        helper.assertTrue(inputs.size() == 1 && inputs.get(0).test(new net.minecraft.world.item.ItemStack(NetherTerrainBlocks.PACKED_ASH.get())), "Packed ash split input");
        pass(helper, "batch2c ash layer: 8 states, 2px/layer shape+collision, n layers drop n, hand stacking stops at 8, other groundcover single-state, packed ash -> 8");
    }

    private static void pass(GameTestHelper helper, String message) {
        com.mojang.logging.LogUtils.getLogger().info("NETHER_G11D_GAME_PASS {}", message);
        helper.succeed();
    }
}
