package com.example.akaishi.forbidden.forge.projection;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.projection.CodexProjectionBinding;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionPlacement;
import com.example.akaishi.forbidden.projection.builtin.BuiltinProjections;
import com.example.akaishi.forbidden.projection.data.DataBlueprint;
import com.example.akaishi.forbidden.projection.data.ProjectionJson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 投影系统服务端回归 GameTest：覆盖内置蓝图注册、坐标规范化与编解码、datapack 双端数据集隔离、
 * 冲突优先权，以及 {@link ProjectionBuildService} 权限/距离/材料/阻挡校验、扣料与快照原子回滚。
 */
@GameTestHolder(AkaishiMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ProjectionGameTests {
    private static final String DATASET_BATCH = "projection_dataset";

    private ProjectionGameTests() {
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void builtinBlueprintsAndCodexBindingsRegistered(GameTestHelper helper) {
        List<ResourceLocation> expected = List.of(
                BuiltinProjections.MOTHER_ALTAR,
                BuiltinProjections.SOURCE_ALTAR,
                BuiltinProjections.RITUAL_CIRCLE,
                BuiltinProjections.SOURCE_ALTAR_ENVIRONMENT,
                BuiltinProjections.LIFE_FURNACE_AREA
        );
        for (ResourceLocation id : expected) {
            helper.assertTrue(ProjectionApi.isRegistered(id), "Missing built-in projection registration: " + id);
            helper.assertTrue(ProjectionApi.blueprint(id, false).isPresent(),
                    "Built-in projection absent from server lookup: " + id);
        }

        ProjectionBlueprint mother = ProjectionApi.blueprint(BuiltinProjections.MOTHER_ALTAR, false).orElseThrow();
        helper.assertTrue(mother.variants() == 3 && !mother.rotatable() && mother.buildable(),
                "Mother altar blueprint contract mismatch");

        ProjectionBlueprint sourceAltar = ProjectionApi.blueprint(BuiltinProjections.SOURCE_ALTAR, false).orElseThrow();
        helper.assertTrue(sourceAltar.rotatable() && !sourceAltar.mirrorable()
                        && sourceAltar.cells(0).size() == 6 && sourceAltar.buildable(),
                "Source altar blueprint contract mismatch");

        ProjectionBlueprint env = ProjectionApi.blueprint(BuiltinProjections.SOURCE_ALTAR_ENVIRONMENT, false).orElseThrow();
        ProjectionBlueprint furnaceArea = ProjectionApi.blueprint(BuiltinProjections.LIFE_FURNACE_AREA, false).orElseThrow();
        helper.assertTrue(env.variants() == 2 && !env.buildable() && !furnaceArea.buildable(),
                "Area-only built-in blueprints must not be buildable");

        // Duplicate code registration must fail loudly.
        boolean rejectedDuplicate = false;
        try {
            ProjectionApi.register(BuiltinProjections.SOURCE_ALTAR, sourceAltar);
        } catch (IllegalStateException expectedError) {
            rejectedDuplicate = true;
        }
        helper.assertTrue(rejectedDuplicate, "Duplicate built-in projection id must be rejected");

        // Built-in codex bindings must resolve to their expected chapters.
        List<CodexProjectionBinding> motherBindings = ProjectionApi.codexBindings(
                new ResourceLocation(AkaishiMod.MOD_ID, "black_goat_mother"), false);
        helper.assertTrue(motherBindings.stream().anyMatch(b -> b.blueprint().equals(BuiltinProjections.MOTHER_ALTAR)),
                "Missing codex binding for black_goat_mother");

        List<CodexProjectionBinding> candleBindings = ProjectionApi.codexBindings(
                new ResourceLocation(AkaishiMod.MOD_ID, "candles"), false);
        helper.assertTrue(candleBindings.stream().anyMatch(b ->
                        b.blueprint().equals(BuiltinProjections.SOURCE_ALTAR_ENVIRONMENT)
                                && b.variantStages().equals(List.of(1, 3))),
                "Missing variantStages codex binding for candles");

        List<CodexProjectionBinding> ritualBindings = ProjectionApi.codexBindings(
                new ResourceLocation(AkaishiMod.MOD_ID, "ritual_layout"), false);
        helper.assertTrue(ritualBindings.stream().anyMatch(b -> b.blueprint().equals(BuiltinProjections.RITUAL_CIRCLE)),
                "Missing codex binding for ritual_layout");

        helper.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void placementNormalizationTransformAndCodecRoundTrip(GameTestHelper helper) {
        BlockPos anchor = new BlockPos(10, 64, -20);

        // Mother altar: 3 variants, non-rotatable, non-mirrorable -> clamp variant & strip transforms.
        ProjectionBlueprint mother = ProjectionApi.blueprint(BuiltinProjections.MOTHER_ALTAR, false).orElseThrow();
        ProjectionPlacement rawMother = new ProjectionPlacement(
                BuiltinProjections.MOTHER_ALTAR, 99, 7, anchor, Rotation.CLOCKWISE_90, Mirror.LEFT_RIGHT);
        ProjectionPlacement normMother = ProjectionApi.normalize(mother, rawMother);
        helper.assertTrue(normMother.variant() == 2 && normMother.stage() == 0
                        && normMother.rotation() == Rotation.NONE && normMother.mirror() == Mirror.NONE,
                "Mother altar normalization failed: " + normMother);

        // Source altar: rotatable, non-mirrorable -> keep rotation, strip mirror.
        ProjectionBlueprint sourceAltar = ProjectionApi.blueprint(BuiltinProjections.SOURCE_ALTAR, false).orElseThrow();
        ProjectionPlacement rawAltar = new ProjectionPlacement(
                BuiltinProjections.SOURCE_ALTAR, 5, 3, anchor, Rotation.CLOCKWISE_90, Mirror.FRONT_BACK);
        ProjectionPlacement normAltar = ProjectionApi.normalize(sourceAltar, rawAltar);
        helper.assertTrue(normAltar.variant() == 0 && normAltar.stage() == 0
                        && normAltar.rotation() == Rotation.CLOCKWISE_90 && normAltar.mirror() == Mirror.NONE,
                "Source altar normalization failed: " + normAltar);

        // World/local state roundtrip across mirror + rotation combinations.
        BlockState furnaceNorth = Blocks.FURNACE.defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
        ProjectionPlacement transformed = new ProjectionPlacement(
                BuiltinProjections.SOURCE_ALTAR, 0, 0, anchor, Rotation.CLOCKWISE_90, Mirror.FRONT_BACK);
        BlockState worldFurnace = transformed.worldState(furnaceNorth);
        helper.assertTrue(transformed.localState(worldFurnace).equals(furnaceNorth),
                "localState(worldState(state)) must round-trip for oriented blocks");

        // World bounds must enclose every transformed cell of SourceAltar.
        AABB bounds = ProjectionApi.worldBounds(sourceAltar, normAltar);
        for (var cell : ProjectionApi.cells(sourceAltar, normAltar)) {
            BlockPos worldPos = normAltar.world(cell.offset());
            helper.assertTrue(bounds.contains(worldPos.getX() + 0.5, worldPos.getY() + 0.5, worldPos.getZ() + 0.5),
                    "worldBounds missed cell " + worldPos + " in " + bounds);
        }

        // Network buffer roundtrip & out-of-range enum guard.
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            transformed.write(buf);
            ProjectionPlacement decoded = ProjectionPlacement.read(buf);
            helper.assertTrue(decoded.equals(transformed) && buf.readableBytes() == 0,
                    "ProjectionPlacement codec roundtrip mismatch: " + decoded);
        } finally {
            buf.release();
        }

        FriendlyByteBuf invalidOrdinals = new FriendlyByteBuf(Unpooled.buffer());
        try {
            invalidOrdinals.writeResourceLocation(BuiltinProjections.SOURCE_ALTAR);
            invalidOrdinals.writeVarInt(0);
            invalidOrdinals.writeVarInt(0);
            invalidOrdinals.writeBlockPos(anchor);
            invalidOrdinals.writeByte(250);
            invalidOrdinals.writeByte(251);
            ProjectionPlacement fallback = ProjectionPlacement.read(invalidOrdinals);
            helper.assertTrue(fallback.rotation() == Rotation.NONE && fallback.mirror() == Mirror.NONE,
                    "Out-of-range rotation/mirror ordinals must fall back to identity: " + fallback);
        } finally {
            invalidOrdinals.release();
        }

        helper.succeed();
    }

    @GameTest(template = "brewing_empty", batch = DATASET_BATCH, timeoutTicks = 40)
    public static void datapackDatasetIsolationAndBuiltinPrecedence(GameTestHelper helper) {
        ProjectionApi.DataSet prevServer = ProjectionApi.data(false);
        ProjectionApi.DataSet prevClient = ProjectionApi.data(true);
        ResourceLocation customId = new ResourceLocation(AkaishiMod.MOD_ID, "gametest_custom_projection");
        ResourceLocation badId = new ResourceLocation(AkaishiMod.MOD_ID, "gametest_malformed_projection");
        ResourceLocation customChapter = new ResourceLocation(AkaishiMod.MOD_ID, "gametest_projection_chapter");
        try {
            ProjectionApi.installData(true, ProjectionApi.DataSet.EMPTY);

            JsonElement validJson = JsonParser.parseString("""
                    {
                      "title": "Test Staged Pillar",
                      "stages": ["Base", "Cap"],
                      "palette": {
                        "A": { "state": "minecraft:stone_bricks", "stage": 0 },
                        "B": { "state": "minecraft:chiseled_stone_bricks", "stage": 1 }
                      },
                      "pattern": [
                        ["A"],
                        ["B"]
                      ],
                      "codex": {
                        "entry": "forbidden_hex:gametest_projection_chapter",
                        "min_stage": 1
                      }
                    }
                    """);
            JsonElement hijackBuiltinJson = JsonParser.parseString("""
                    {
                      "title": "Illegal Override",
                      "palette": { "A": "minecraft:dirt" },
                      "pattern": [["A"]]
                    }
                    """);
            JsonElement malformedJson = JsonParser.parseString("""
                    {
                      "title": "Broken Symbol",
                      "palette": { "A": "minecraft:stone" },
                      "pattern": [["Z"]]
                    }
                    """);

            Map<ResourceLocation, JsonElement> batch = new LinkedHashMap<>();
            batch.put(customId, validJson);
            batch.put(BuiltinProjections.SOURCE_ALTAR, hijackBuiltinJson);
            batch.put(badId, malformedJson);

            ProjectionDataLoader.INSTANCE.apply(batch, helper.getLevel().getServer().getResourceManager(),
                    InactiveProfiler.INSTANCE);

            // Server side must load valid entry, skip malformed & built-in collision, and never leak to client dataset.
            ProjectionBlueprint serverCustom = ProjectionApi.blueprint(customId, false).orElse(null);
            helper.assertTrue(serverCustom != null, "Valid datapack blueprint was not installed on server side");
            helper.assertTrue(ProjectionApi.blueprint(customId, true).isEmpty(),
                    "Server datapack install leaked into client-side dataset");
            helper.assertTrue(ProjectionApi.blueprint(badId, false).isEmpty(),
                    "Malformed datapack blueprint must be skipped");
            helper.assertTrue(!ProjectionApi.data(false).blueprints().containsKey(BuiltinProjections.SOURCE_ALTAR),
                    "Datapack loader must skip ids owned by built-in blueprints");

            // Even if a colliding id is forcibly placed inside a DataSet, code-registered built-in must still win.
            DataBlueprint forcedCollision = ProjectionJson.parse(
                    BuiltinProjections.SOURCE_ALTAR, hijackBuiltinJson,
                    helper.getLevel().getServer().getResourceManager());
            ProjectionApi.installData(false, new ProjectionApi.DataSet(
                    Map.of(BuiltinProjections.SOURCE_ALTAR, forcedCollision, customId, serverCustom),
                    ((DataBlueprint) serverCustom).bindings()));
            ProjectionBlueprint resolvedAltar = ProjectionApi.blueprint(BuiltinProjections.SOURCE_ALTAR, false).orElseThrow();
            helper.assertTrue(resolvedAltar != forcedCollision && resolvedAltar.cells(0).size() == 6,
                    "Built-in blueprint must always take precedence over datapack DataSet");

            // Cumulative stage filtering and side-isolated codex bindings.
            ProjectionPlacement stage0 = new ProjectionPlacement(customId, 0, 0, BlockPos.ZERO, Rotation.NONE, Mirror.NONE);
            ProjectionPlacement stage1 = stage0.withStage(1);
            helper.assertTrue(ProjectionApi.cells(serverCustom, stage0).size() == 1
                            && ProjectionApi.cells(serverCustom, stage1).size() == 2,
                    "Cumulative stage cell filtering mismatch");
            helper.assertTrue(ProjectionApi.codexBindings(customChapter, false).size() == 1
                            && ProjectionApi.codexBindings(customChapter, true).isEmpty(),
                    "Datapack codex binding must stay isolated to server dataset");
            helper.succeed();
        } catch (ProjectionJson.ProjectionDataException unexpected) {
            helper.fail("Unexpected projection JSON parse failure: " + unexpected.getMessage());
        } finally {
            ProjectionApi.installData(false, prevServer);
            ProjectionApi.installData(true, prevClient);
        }
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void buildServiceRejectsInvalidMissingObstructedAndTooFar(GameTestHelper helper) {
        BlockPos anchor = helper.absolutePos(new BlockPos(2, 2, 2));
        ServerPlayer player = createSurvivalPlayer(helper, anchor.offset(-2, 0, 0));
        try {
            // 1. Unknown blueprint -> INVALID.
            ProjectionPlacement unknown = ProjectionPlacement.of(
                    new ResourceLocation(AkaishiMod.MOD_ID, "nonexistent_blueprint"), anchor);
            helper.assertTrue(ProjectionBuildService.build(player, unknown, true) == ProjectionBuildService.Result.INVALID,
                    "Unknown blueprint must return INVALID");

            // 2. Survival player without codex & command=false -> INVALID.
            ProjectionPlacement altarAtAnchor = ProjectionPlacement.of(BuiltinProjections.SOURCE_ALTAR, anchor);
            helper.assertTrue(ProjectionBuildService.build(player, altarAtAnchor, false) == ProjectionBuildService.Result.INVALID,
                    "Non-command build without held codex must return INVALID");

            // Equip codex in main hand for remaining non-command checks.
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AkaishiCodexItems.forbiddenCodex.get()));

            // 3. Non-buildable area blueprint -> NOT_BUILDABLE.
            ProjectionPlacement areaPlacement = ProjectionPlacement.of(BuiltinProjections.LIFE_FURNACE_AREA, anchor);
            helper.assertTrue(ProjectionBuildService.build(player, areaPlacement, false) == ProjectionBuildService.Result.NOT_BUILDABLE,
                    "Area-only blueprint must return NOT_BUILDABLE");

            // 4. Out of 64-block range -> TOO_FAR.
            ProjectionPlacement farPlacement = ProjectionPlacement.of(BuiltinProjections.SOURCE_ALTAR, anchor.offset(120, 0, 0));
            helper.assertTrue(ProjectionBuildService.build(player, farPlacement, false) == ProjectionBuildService.Result.TOO_FAR,
                    "Build beyond 64 blocks must return TOO_FAR");

            // Clear 3x2 footprint around anchor for missing/obstruction checks.
            ProjectionBlueprint sourceAltar = ProjectionApi.blueprint(BuiltinProjections.SOURCE_ALTAR, false).orElseThrow();
            for (var cell : ProjectionApi.cells(sourceAltar, altarAtAnchor)) {
                helper.getLevel().setBlock(altarAtAnchor.world(cell.offset()), Blocks.AIR.defaultBlockState(), 3);
            }

            // 5. Missing materials -> MISSING (and nothing placed).
            helper.assertTrue(ProjectionBuildService.build(player, altarAtAnchor, false) == ProjectionBuildService.Result.MISSING,
                    "Survival build without materials must return MISSING");
            for (var cell : ProjectionApi.cells(sourceAltar, altarAtAnchor)) {
                helper.assertTrue(helper.getLevel().getBlockState(altarAtAnchor.world(cell.offset())).isAir(),
                        "Failed MISSING build must leave target cells untouched");
            }

            // 6. Obstructed cell -> OBSTRUCTED.
            BlockPos obstructedPos = altarAtAnchor.world(ProjectionApi.cells(sourceAltar, altarAtAnchor).get(0).offset());
            helper.getLevel().setBlock(obstructedPos, Blocks.OBSIDIAN.defaultBlockState(), 3);
            helper.assertTrue(ProjectionBuildService.build(player, altarAtAnchor, false) == ProjectionBuildService.Result.OBSTRUCTED,
                    "Non-replaceable block in footprint must return OBSTRUCTED");
            helper.succeed();
        } finally {
            player.discard();
        }
    }

    @GameTest(template = "brewing_empty", batch = DATASET_BATCH, timeoutTicks = 40)
    public static void buildServiceSurvivalBuildConsumesMaterialsAndDetectsComplete(GameTestHelper helper) {
        ProjectionApi.DataSet prevServer = ProjectionApi.data(false);
        ResourceLocation testId = new ResourceLocation(AkaishiMod.MOD_ID, "gametest_build_pair");
        BlockPos anchor = helper.absolutePos(new BlockPos(2, 2, 2));
        ServerPlayer player = createSurvivalPlayer(helper, anchor.offset(-1, 0, -1));
        try {
            JsonElement json = JsonParser.parseString("""
                    {
                      "title": "Two Stone Bricks",
                      "palette": { "S": "minecraft:stone_bricks" },
                      "pattern": [["SS"]]
                    }
                    """);
            DataBlueprint bp = ProjectionJson.parse(testId, json, helper.getLevel().getServer().getResourceManager());
            ProjectionApi.installData(false, new ProjectionApi.DataSet(Map.of(testId, bp), List.of()));

            ServerLevel level = helper.getLevel();
            level.setBlock(anchor, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(anchor.east(), Blocks.AIR.defaultBlockState(), 3);

            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AkaishiCodexItems.forbiddenCodex.get()));
            player.getInventory().add(new ItemStack(Items.STONE_BRICKS, 5));

            ProjectionPlacement placement = ProjectionPlacement.of(testId, anchor);
            ProjectionBuildService.Result first = ProjectionBuildService.build(player, placement, false);
            helper.assertTrue(first == ProjectionBuildService.Result.BUILT, "Expected BUILT, got " + first);
            helper.assertTrue(level.getBlockState(anchor).is(Blocks.STONE_BRICKS)
                            && level.getBlockState(anchor.east()).is(Blocks.STONE_BRICKS),
                    "Built blocks do not match blueprint");
            helper.assertTrue(countItem(player, Items.STONE_BRICKS) == 3,
                    "Expected exactly 2 stone bricks consumed (3 remaining), got " + countItem(player, Items.STONE_BRICKS));

            // Second build on completed footprint must return ALREADY_COMPLETE with zero extra consumption.
            ProjectionBuildService.Result second = ProjectionBuildService.build(player, placement, false);
            helper.assertTrue(second == ProjectionBuildService.Result.ALREADY_COMPLETE,
                    "Completed blueprint must return ALREADY_COMPLETE, got " + second);
            helper.assertTrue(countItem(player, Items.STONE_BRICKS) == 3,
                    "ALREADY_COMPLETE build must not consume additional materials");
            helper.succeed();
        } catch (ProjectionJson.ProjectionDataException unexpected) {
            helper.fail("Unexpected projection JSON parse failure: " + unexpected.getMessage());
        } finally {
            ProjectionApi.installData(false, prevServer);
            player.discard();
        }
    }

    @GameTest(template = "brewing_empty", batch = DATASET_BATCH, timeoutTicks = 40)
    public static void buildServiceRollsBackOnUnsupportedPlacement(GameTestHelper helper) {
        ProjectionApi.DataSet prevServer = ProjectionApi.data(false);
        ResourceLocation testId = new ResourceLocation(AkaishiMod.MOD_ID, "gametest_unsupported_rollback");
        BlockPos anchor = helper.absolutePos(new BlockPos(2, 3, 2));
        ServerPlayer player = createSurvivalPlayer(helper, anchor.offset(-1, 0, -1));
        try {
            // (0,0,0) is solid stone; (2,0,0) is a standing torch over guaranteed air -> fails canSurvive.
            JsonElement json = JsonParser.parseString("""
                    {
                      "title": "Unsupported Torch",
                      "palette": {
                        "S": "minecraft:stone",
                        "T": "minecraft:torch"
                      },
                      "pattern": [["S T"]]
                    }
                    """);
            DataBlueprint bp = ProjectionJson.parse(testId, json, helper.getLevel().getServer().getResourceManager());
            ProjectionApi.installData(false, new ProjectionApi.DataSet(Map.of(testId, bp), List.of()));

            ServerLevel level = helper.getLevel();
            BlockPos stonePos = anchor;
            BlockPos torchPos = anchor.east(2);
            level.setBlock(stonePos, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(torchPos, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(torchPos.below(), Blocks.AIR.defaultBlockState(), 3);

            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AkaishiCodexItems.forbiddenCodex.get()));
            player.getInventory().add(new ItemStack(Items.STONE, 2));
            player.getInventory().add(new ItemStack(Items.TORCH, 2));

            ProjectionPlacement placement = ProjectionPlacement.of(testId, anchor);
            ProjectionBuildService.Result result = ProjectionBuildService.build(player, placement, false);
            helper.assertTrue(result == ProjectionBuildService.Result.UNSUPPORTED,
                    "Floating torch placement must return UNSUPPORTED, got " + result);
            helper.assertTrue(level.getBlockState(stonePos).isAir() && level.getBlockState(torchPos).isAir(),
                    "Failed build must roll back all captured block snapshots");
            helper.assertTrue(countItem(player, Items.STONE) == 2 && countItem(player, Items.TORCH) == 2,
                    "Rolled-back build must leave player inventory untouched");
            helper.succeed();
        } catch (ProjectionJson.ProjectionDataException unexpected) {
            helper.fail("Unexpected projection JSON parse failure: " + unexpected.getMessage());
        } finally {
            ProjectionApi.installData(false, prevServer);
            player.discard();
        }
    }

    private static ServerPlayer createSurvivalPlayer(GameTestHelper helper, BlockPos pos) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "projection-gametest"));
        player.connection = new ServerGamePacketListenerImpl(
                level.getServer(), new Connection(PacketFlow.SERVERBOUND), player) {
            @Override
            public void send(Packet<?> packet) {
            }

            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
            }
        };
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().instabuild = false;
        player.getAbilities().mayBuild = true;
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        return player;
    }

    private static int countItem(ServerPlayer player, Item item) {
        int total = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && stack.is(item)) total += stack.getCount();
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (!stack.isEmpty() && stack.is(item)) total += stack.getCount();
        }
        return total;
    }
}
