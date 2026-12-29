package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualCoreBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualFxHooks;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualPedestalBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualProperties;
import com.example.akaishi.forbidden.ritual.RitualRun;
import com.example.akaishi.forbidden.ritual.RitualRuntime;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.example.akaishi.forbidden.ritual.RitualStructure;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinitionParser;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * 仪式运行时：成功率公式、完整成功流程（祭品吞噬顺序、源能扣除、传送产出）、预定失败点与 SAN 结算、
 * 源能不足等待/恢复/超时、结构破坏与祭品不足的保留期、生命祭品不致死、开始前拒绝不消耗、运行状态存档。
 * v3：按中心物品与阶段 1 祭品识别、成功消耗中心物品、失败保留、主动中止扣一半 SAN、拆核心掉落中心物品。
 * v4 演出同步：吞噬批次（同 tick 一批、只重播新批次、进区块首包不重播）与结算方块事件（与扣 SAN 同一刻、参数为结算种类）；
 * 只验服务端发出的数据与客户端挂钩的分发，不验渲染。
 * 测试在一次调用里手动推进秒数，不依赖 tick 时序。
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class RitualRuntimeGameTests {
    private static final BlockPos CORE = new BlockPos(12, 3, 12);
    private static final BlockPos RESPAWN = new BlockPos(20, 3, 20);

    private static final String STAGE_A =
            "{\"duration_s\":2,\"energy_per_s\":1,\"offerings\":[{\"type\":\"item\",\"id\":\"minecraft:bone_meal\",\"count\":1}]}";
    private static final String STAGE_B =
            "{\"duration_s\":1,\"energy_per_s\":2,\"offerings\":[{\"type\":\"item\",\"id\":\"minecraft:gold_ingot\",\"count\":1}]}";
    private static final String TELEPORT = "{\"type\":\"teleport\",\"destination\":\"respawn\",\"targets\":\"initiator\",\"policy\":\"fixed\"}";

    private RitualRuntimeGameTests() { }

    // ------------------------------------------------------------------ 工具

    private static RitualDefinition def(String path, String extraTop, String stages) {
        return def(path, "minecraft:bell", extraTop, stages);
    }

    private static RitualDefinition def(String path, String center, String extraTop, String stages) {
        String json = "{\"category\":\"overworld\",\"center_item\":\"" + center + "\",\"success\":{\"base\":0.5},"
                + extraTop + "\"stages\":[" + stages + "],\"outcomes\":[" + TELEPORT + "]}";
        return RitualDefinitionParser.parse(new ResourceLocation("forbidden_hex", "test_" + path), JsonParser.parseString(json),
                RitualDefinitionParser.BUILT_IN);
    }

    /** 原版同色结构 + 8 个空基座，直接判定成型（不等跟踪器）。返回核心的绝对坐标。 */
    private static BlockPos build(GameTestHelper helper) {
        for (int x = 6; x <= 18; x++) for (int z = 6; z <= 18; z++) helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
        helper.setBlock(CORE, RitualContent.CORE.get().defaultBlockState());
        for (int[] o : RitualLayout.CHALK) helper.setBlock(CORE.offset(o[0], 0, o[1]), chalk());
        for (int[] o : RitualLayout.PEDESTALS) helper.setBlock(CORE.offset(o[0], 0, o[1]), RitualContent.PEDESTAL.get());
        BlockPos core = helper.absolutePos(CORE);
        refresh(helper, core);
        helper.assertTrue(helper.getBlockState(CORE).getValue(RitualProperties.FORMED), "Test structure did not form");
        // v3：测试仪式默认以钟为中心物品
        helper.assertTrue(core(helper, core).putCenter(new ItemStack(Items.BELL)), "Could not place the center item");
        return core;
    }

    private static net.minecraft.world.level.block.state.BlockState chalk() {
        return RitualContent.chalkBlock(RitualCategory.OVERWORLD).defaultBlockState()
                .setValue(RitualProperties.CATEGORY, RitualCategory.OVERWORLD);
    }

    private static void refresh(GameTestHelper helper, BlockPos core) {
        RitualStructure.Result result = RitualStructure.evaluate(helper.getLevel(), core);
        helper.assertTrue(result != null, "Structure evaluation returned null");
        RitualStructure.apply(helper.getLevel(), core, result);
    }

    private static RitualCoreBlockEntity core(GameTestHelper helper, BlockPos core) {
        return (RitualCoreBlockEntity) helper.getLevel().getBlockEntity(core);
    }

    private static RitualPedestalBlockEntity pedestal(GameTestHelper helper, BlockPos core, int dx, int dz) {
        return (RitualPedestalBlockEntity) helper.getLevel().getBlockEntity(core.offset(dx, 0, dz));
    }

    /** Forge 假玩家（原版 mock 服务端玩家在 Forge 下加入服务器会因空网络通道崩溃）。假玩家不在实体表里，传送不移动。 */
    private static ServerPlayer player(GameTestHelper helper, BlockPos core) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ritual-test"));
        player.moveTo(core.getX() + 0.5, core.getY() + 1, core.getZ() + 0.5);
        player.setRespawnPosition(helper.getLevel().dimension(), helper.absolutePos(RESPAWN), 0, true, false);
        SanityServices.get().setSan(player, 50);
        SanityServices.get().setProtection(player, 0);
        return player;
    }

    private static void second(GameTestHelper helper, BlockPos core, int times) {
        for (int i = 0; i < times; i++) RitualRuntime.second(helper.getLevel(), core, core(helper, core));
    }

    private static void energy(BlockPos core, boolean available) {
        RitualRuntime.overrideEnergyForTest(core, (level, pos, halfUnits, simulate) -> available);
    }

    private static void done(GameTestHelper helper, BlockPos core, ServerPlayer player) {
        RitualRuntime.overrideEnergyForTest(core, null);
        helper.succeed();
    }

    private static BlockPos buildChimeraRite(GameTestHelper helper) {
        BlockPos core = build(helper);
        RitualCoreBlockEntity entity = core(helper, core);
        entity.takeCenter();
        helper.assertTrue(entity.putCenter(new ItemStack(Items.NETHER_STAR)), "Cannot place the Nether Star");
        stockChimeraOfferings(helper, core);
        return core;
    }

    private static void stockChimeraOfferings(GameTestHelper helper, BlockPos core) {
        var offerings = List.of(Items.LEATHER, Items.LEATHER, Items.BLAZE_POWDER, Items.BLAZE_POWDER,
                Items.FEATHER, Items.FEATHER, Items.PHANTOM_MEMBRANE, Items.PHANTOM_MEMBRANE);
        for (int i = 0; i < offerings.size(); i++) {
            int[] offset = RitualLayout.PEDESTALS.get(i);
            helper.assertTrue(pedestal(helper, core, offset[0], offset[1]).put(new ItemStack(offerings.get(i))),
                    "Cannot stock Chimera offering " + i);
        }
    }

    private static void assertRefusal(GameTestHelper helper, Component result, String key) {
        helper.assertTrue(result != null && result.getContents() instanceof TranslatableContents reason
                && reason.getKey().equals(key), "Expected " + key + ", got " + result);
    }

    @GameTest(template = "source_altar_empty", batch = "chimera_ritual")
    public static void chimeraRiteRequiresKnowledgeAndSummonsOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos core = buildChimeraRite(helper);
        ServerPlayer player = player(helper, core);
        player.moveTo(core.getX() + 3.5, core.getY() + 1, core.getZ() + 0.5);
        var server = level.getServer();
        Difficulty previousDifficulty = level.getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);
        int[] withdrawn = {0};
        RitualRuntime.overrideEnergyForTest(core, (world, pos, halfUnits, simulate) -> {
            if (!simulate) withdrawn[0] += (int) halfUnits;
            return true;
        });
        try {
            assertRefusal(helper, RitualRuntime.begin(level, core, player, true),
                    "message.forbidden_hex.codex.unlock_required");
            SanityServiceImpl.state(player).markCodexUnlock("forbidden_hex:codex/chimera");
            helper.setBlock(CORE.above(4), Blocks.STONE);
            assertRefusal(helper, RitualRuntime.begin(level, core, player, true), "ritual.forbidden_hex.run.chimera_space");
            helper.assertTrue(withdrawn[0] == 0 && core(helper, core).center().is(Items.NETHER_STAR),
                    "Precheck consumed source energy or the star");
            helper.setBlock(CORE.above(4), Blocks.AIR);
            Component start = RitualRuntime.begin(level, core, player, true);
            helper.assertTrue(start == null, "Chimera rite could not start: " + start);
            second(helper, core, 34);
            helper.assertTrue(level.getEntities(AkaishiForbiddenEntities.CHIMERA.get(), mob -> mob.isAlive()).isEmpty(),
                    "Chimera spawned before the last second");
            second(helper, core, 2);
            var bosses = level.getEntities(AkaishiForbiddenEntities.CHIMERA.get(), mob -> mob.isAlive());
            helper.assertTrue(bosses.size() == 1 && bosses.get(0).position().equals(Vec3.atBottomCenterOf(core.above())),
                    "Successful rite should admit one Chimera over the core");
            helper.assertTrue(withdrawn[0] == 240 && !core(helper, core).hasCenter(),
                    "Success must consume the center and exactly 120 source energy");
            helper.assertTrue(core(helper, core).putCenter(new ItemStack(Items.NETHER_STAR)), "Cannot re-stock the center");
            stockChimeraOfferings(helper, core);
            assertRefusal(helper, RitualRuntime.begin(level, core, player, true), "ritual.forbidden_hex.run.chimera_present");
            helper.assertTrue(core(helper, core).center().is(Items.NETHER_STAR) && withdrawn[0] == 240,
                    "A second start consumed the center or energy");
        } finally {
            level.getEntities(AkaishiForbiddenEntities.CHIMERA.get(), mob -> mob.blockPosition().equals(core.above()))
                    .forEach(mob -> mob.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK));
            RitualRuntime.overrideEnergyForTest(core, null);
            server.setDifficulty(previousDifficulty, true);
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", batch = "chimera_ritual")
    public static void chimeraRiteRechecksSpaceBeforeConsumingTheStar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos core = buildChimeraRite(helper);
        ServerPlayer player = player(helper, core);
        player.moveTo(core.getX() + 3.5, core.getY() + 1, core.getZ() + 0.5);
        SanityServiceImpl.state(player).markCodexUnlock("forbidden_hex:codex/chimera");
        var server = level.getServer();
        Difficulty previousDifficulty = level.getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);
        energy(core, true);
        try {
            Component start = RitualRuntime.begin(level, core, player, true);
            helper.assertTrue(start == null, "Chimera rite could not start: " + start);
            second(helper, core, 34);
            helper.setBlock(CORE.above(4), Blocks.STONE);
            second(helper, core, 1);
            helper.assertTrue(level.getEntities(AkaishiForbiddenEntities.CHIMERA.get(), mob -> mob.isAlive()).isEmpty(),
                    "Chimera spawned into obstructed space");
            helper.assertTrue(core(helper, core).run() == null && core(helper, core).center().is(Items.NETHER_STAR),
                    "Failed summon must end the rite and keep the star");
        } finally {
            level.getEntities(AkaishiForbiddenEntities.CHIMERA.get(), mob -> mob.blockPosition().equals(core.above()))
                    .forEach(mob -> mob.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK));
            RitualRuntime.overrideEnergyForTest(core, null);
            server.setDifficulty(previousDifficulty, true);
        }
        helper.succeed();
    }

    /** 与炼金测试相同的 3×2 源能祭坛；它比任何相邻测试的祭坛都更靠近本测试的核心，会被优先扣费。 */
    private static SourceAltarBlockEntity altar(GameTestHelper helper, long halfUnits) {
        BlockPos origin = new BlockPos(2, 3, 2);
        for (int i = 0; i < 6; i++) helper.setBlock(origin.offset(i % 3, 0, i / 3), SourceAltarContent.SOURCE_ALTAR.get());
        BlockPos absolute = helper.absolutePos(origin);
        SourceAltarStructure.refresh(helper.getLevel(), absolute);
        SourceAltarBlockEntity altar = (SourceAltarBlockEntity) helper.getLevel().getBlockEntity(absolute);
        helper.assertTrue(altar != null, "Source altar did not form");
        CompoundTag saved = altar.saveWithoutMetadata();
        saved.putLong("SourceEnergyHalfUnits", halfUnits);
        altar.load(saved);
        for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
        helper.assertTrue(altar.isOperational(), "Source altar did not finish scan");
        SourceEnergyNetwork.add(helper.getLevel(), absolute);
        return altar;
    }

    /**
     * Finishes scan work queued by fixture block changes such as pedestal offerings. The live network spreads one
     * shared budget across every altar in the level, so without this the receiver's readiness at an exact tick
     * depends on test order rather than on the ritual under test.
     */
    private static void settle(GameTestHelper helper, SourceAltarBlockEntity altar) {
        for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
        helper.assertTrue(altar.isOperational(), "Receiver altar did not finish its pending scan");
    }

    private static boolean holding(GameTestHelper helper, BlockPos core, RitualRun.Hold reason) {
        RitualRun run = core(helper, core).run();
        return run != null && run.holding(reason);
    }

    // ------------------------------------------------------------------ 成功率

    @GameTest(template = "source_altar_empty")
    public static void successChanceFormula(GameTestHelper helper) throws Exception {
        RitualDefinition red = RitualDefinitionParser.parse(new ResourceLocation("forbidden_hex", "red_summon_lightning"),
                JsonParser.parseString(new String(RitualRuntimeGameTests.class.getResourceAsStream(
                        "/data/forbidden_hex/rituals/red_summon_lightning.json").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)),
                RitualDefinitionParser.BUILT_IN);
        int[] summary = new int[RitualLayout.STABILIZER_SLOT_COUNT];
        Arrays.fill(summary, -1);
        summary[0] = RitualStabilizerKind.SOUL_CANDLE_CLUSTER.ordinal();
        summary[1] = RitualStabilizerKind.OBSIDIAN_PLINTH.ordinal();
        summary[2] = RitualStabilizerKind.VOID_EYE.ordinal();
        double chance = RitualRuntime.successChance(red, summary);
        // 0.50 + 蜡烛簇(0.04 + max(种类 0.06, 火焰 0.04)) + 黑曜石墩 0.04；末影的虚空之眼不同大类，不计
        helper.assertTrue(Math.abs(chance - 0.64) < 1e-9, "Red ritual chance " + chance);
        Arrays.fill(summary, RitualStabilizerKind.SOUL_CANDLE_CLUSTER.ordinal());
        helper.assertTrue(Math.abs(RitualRuntime.successChance(red, summary) - 0.95) < 1e-9, "Cap not applied");

        String json = "{\"category\":\"overworld\",\"center_item\":\"minecraft:bell\",\"success\":{\"base\":0.5,\"per_stabilizer\":0.02,"
                + "\"avoid_trait\":[{\"trait\":\"water\",\"penalty\":0.05}]},\"stages\":[" + STAGE_A + "],\"outcomes\":[" + TELEPORT + "]}";
        RitualDefinition avoid = RitualDefinitionParser.parse(new ResourceLocation("forbidden_hex", "test_avoid"),
                JsonParser.parseString(json), RitualDefinitionParser.BUILT_IN);
        Arrays.fill(summary, -1);
        summary[5] = RitualStabilizerKind.WATER_BASIN.ordinal();
        double penalized = RitualRuntime.successChance(avoid, summary);
        helper.assertTrue(Math.abs(penalized - 0.47) < 1e-9, "Avoided trait chance " + penalized);
        helper.succeed();
    }

    // ------------------------------------------------------------------ 完整流程

    @GameTest(template = "source_altar_empty")
    public static void fullRunConsumesInOrderAndTeleports(GameTestHelper helper) {
        SourceAltarBlockEntity altar = altar(helper, 100);
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        pedestal(helper, core, 3, 0).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, 0, 3).put(new ItemStack(Items.GOLD_INGOT));
        long before = altar.energyUnits();

        var refusal = RitualRuntime.start(helper.getLevel(), core, player, def("full", "", STAGE_A + "," + STAGE_B), true);
        helper.assertTrue(refusal == null, "Start refused: " + (refusal == null ? "" : refusal.getString()));
        helper.assertTrue(pedestal(helper, core, -2, -2).offering().is(Items.BONE_MEAL), "Start consumed an offering");

        second(helper, core, 1);
        helper.assertTrue(pedestal(helper, core, -2, -2).offering().isEmpty(), "Nearest pedestal (diagonal) was not consumed first");
        helper.assertTrue(pedestal(helper, core, 3, 0).offering().is(Items.BONE_MEAL), "Farther pedestal was consumed");
        helper.assertTrue(pedestal(helper, core, 0, 3).offering().is(Items.GOLD_INGOT), "Stage 2 offering consumed early");
        second(helper, core, 2);
        helper.assertTrue(core(helper, core).run() == null, "Ritual still running after all stages");
        helper.assertTrue(!core(helper, core).hasCenter(), "Success did not consume the center item");
        helper.assertTrue(pedestal(helper, core, 0, 3).offering().isEmpty(), "Stage 2 offering not consumed");
        // 2 秒 × 1 点 + 1 秒 × 2 点 = 4 点 = 8 半点
        helper.assertTrue(before - altar.energyUnits() == 8, "Energy drawn " + (before - altar.energyUnits()) + " half-units");
        // 假玩家的传送是空操作，这里直接核对产出处理器算出的落点（原版强制重生点查找）
        Vec3 expected = Vec3.atBottomCenterOf(helper.absolutePos(RESPAWN));
        RitualRuntime.Destination destination = RitualRuntime.respawn(helper.getLevel().getServer(), player);
        helper.assertTrue(destination.level() == helper.getLevel() && destination.pos().distanceTo(expected) < 1.0,
                "Teleport destination " + destination.pos() + ", expected " + expected);
        done(helper, core, player);
    }

    @GameTest(template = "source_altar_empty")
    public static void rolledFailureStopsAtFailStageAndCostsSan(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, 0, 3).put(new ItemStack(Items.GOLD_INGOT));
        RitualDefinition def = def("fail", "\"fail_at_stage\":2,\"san_loss\":5,", STAGE_A + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, false) == null, "Start refused");
        second(helper, core, 2);
        helper.assertTrue(core(helper, core).run() != null, "Failed before reaching the fail stage");
        second(helper, core, 1);
        helper.assertTrue(core(helper, core).run() == null, "Did not fail at stage 2");
        helper.assertTrue(pedestal(helper, core, 0, 3).offering().is(Items.GOLD_INGOT), "Unconsumed offering was taken on failure");
        helper.assertTrue(core(helper, core).center().is(Items.BELL), "Failure did not leave the center item on the core");
        float san = SanityServices.get().getSan(player);
        helper.assertTrue(Math.abs(san - 45) < 1e-4, "SAN after failure " + san);
        done(helper, core, player);
    }

    // ------------------------------------------------------------------ 保留期

    @GameTest(template = "source_altar_empty")
    public static void noEnergyHoldsResumesAndTimesOut(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        energy(core, false);
        RitualDefinition def = def("energy", "\"san_loss\":3,", STAGE_A);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Start refused");
        second(helper, core, 1);
        helper.assertTrue(holding(helper, core, RitualRun.Hold.NO_ENERGY), "Refused request did not hold");
        energy(core, true);
        second(helper, core, 1);
        RitualRun run = core(helper, core).run();
        helper.assertTrue(run != null && !run.isHolding() && run.second() == 0, "Probe did not resume without charging");
        second(helper, core, 1);
        helper.assertTrue(run.second() == 1, "Resumed ritual did not advance");
        energy(core, false);
        second(helper, core, 1);
        second(helper, core, RitualRuntime.ENERGY_WAIT_SECONDS - 2);
        helper.assertTrue(core(helper, core).run() != null, "Failed before the 120 s energy wait");
        second(helper, core, 1);
        helper.assertTrue(core(helper, core).run() == null, "Did not fail after the 120 s energy wait");
        helper.assertTrue(Math.abs(SanityServices.get().getSan(player) - 47) < 1e-4, "SAN after energy timeout");
        done(helper, core, player);
    }

    @GameTest(template = "source_altar_empty")
    public static void structureAndOfferingHolds(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        RitualDefinition def = def("holds", "\"hold_ticks\":100,", STAGE_A + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Start refused");
        second(helper, core, 1);

        int[] chalk = RitualLayout.CHALK.get(0);
        helper.setBlock(CORE.offset(chalk[0], 0, chalk[1]), Blocks.AIR);
        refresh(helper, core);
        second(helper, core, 1);
        RitualRun run = core(helper, core).run();
        helper.assertTrue(run != null && run.holding(RitualRun.Hold.STRUCTURE) && run.second() == 1,
                "Broken structure did not pause the ritual");
        helper.setBlock(CORE.offset(chalk[0], 0, chalk[1]), chalk());
        refresh(helper, core);
        second(helper, core, 1);
        helper.assertTrue(!run.isHolding() && run.stage() == 1, "Restored structure did not resume");

        second(helper, core, 1);
        helper.assertTrue(run.holding(RitualRun.Hold.NO_OFFERING), "Missing stage 2 offering did not hold");
        pedestal(helper, core, 0, 3).put(new ItemStack(Items.GOLD_INGOT));
        second(helper, core, 1);
        helper.assertTrue(core(helper, core).run() == null, "Ritual did not finish after the offering was added");

        // 第二轮：一直不补祭品，hold_ticks = 100 → 5 秒后失败（第一轮成功已消耗中心物品，重新放）
        helper.assertTrue(core(helper, core).putCenter(new ItemStack(Items.BELL)), "Could not replace the center item");
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Second start refused");
        second(helper, core, 2 + 4);
        helper.assertTrue(holding(helper, core, RitualRun.Hold.NO_OFFERING), "Expected a 4 s offering hold");
        second(helper, core, 1);
        helper.assertTrue(core(helper, core).run() == null, "Offering hold did not time out at hold_ticks");
        done(helper, core, player);
    }

    // ------------------------------------------------------------------ 祭品与开始检查

    @GameTest(template = "source_altar_empty")
    public static void healthOfferingNeverKills(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        RitualDefinition def = def("health", "",
                "{\"duration_s\":1,\"energy_per_s\":0,\"offerings\":[{\"type\":\"health\",\"amount\":4}]}");
        player.setHealth(4);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) != null, "Lethal health offering was accepted");
        helper.assertTrue(player.getHealth() == 4, "Refused start took health");
        player.setHealth(10);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Start refused with enough health");
        second(helper, core, 1);
        helper.assertTrue(Math.abs(player.getHealth() - 6) < 1e-4, "Health after offering " + player.getHealth());
        helper.assertTrue(core(helper, core).run() == null, "Zero-energy stage did not complete");
        done(helper, core, player);
    }

    @GameTest(template = "source_altar_empty")
    public static void startRefusalsConsumeNothing(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        RitualDefinition def = def("refuse", "", STAGE_A);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) != null, "Started without offerings");
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        RitualDefinition locked = def("locked", "\"unlock_key\":\"forbidden_hex:test_never_unlocked\",", STAGE_A);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, locked, true) != null, "Locked ritual started");
        String nether = "{\"category\":\"nether\",\"center_item\":\"minecraft:bell\",\"success\":{\"base\":0.5},\"stages\":[" + STAGE_A + "],\"outcomes\":[" + TELEPORT + "]}";
        RitualDefinition wrongColour = RitualDefinitionParser.parse(new ResourceLocation("forbidden_hex", "test_nether"),
                JsonParser.parseString(nether), RitualDefinitionParser.BUILT_IN);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, wrongColour, true) != null, "Wrong-colour ritual started");
        RitualDefinition otherCenter = def("other_center", "minecraft:clock", "", STAGE_A);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, otherCenter, true) != null,
                "Ritual started with the wrong center item");
        helper.assertTrue(core(helper, core).run() == null, "A refused start left a run behind");
        helper.assertTrue(pedestal(helper, core, -2, -2).offering().is(Items.BONE_MEAL), "A refused start consumed an offering");
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Valid start refused");
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) != null, "Second start on a busy core accepted");
        second(helper, core, 3);
        done(helper, core, player);
    }

    @GameTest(template = "source_altar_empty")
    public static void runStateSurvivesSaveAndDropsUnknownData(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        RitualDefinition def = def("save", "", STAGE_A + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, false) == null, "Start refused");
        second(helper, core, 1);
        RitualCoreBlockEntity entity = core(helper, core);
        CompoundTag tag = entity.saveWithoutMetadata();
        entity.load(tag);
        RitualRun run = entity.run();
        helper.assertTrue(run != null && run.stage() == 0 && run.second() == 1 && run.stageFed() && !run.succeeds()
                && run.initiator().equals(player.getUUID()) && run.ritualId().equals(def.id()), "Run state lost on reload");
        // This fixture was never registered. Its own recipe must still advance without feeding twice.
        helper.assertTrue(entity.saveWithoutMetadata().getCompound("Run").equals(tag.getCompound("Run")),
                "Reload rewrote the locked definition or ledger");
        helper.assertTrue(pulseWithInitiator(helper.getLevel(), core, entity, player) == 2,
                "Reloaded stage did not bill its original price");
        helper.assertTrue(entity.run() == run && run.stage() == 1 && run.second() == 0
                && !run.stageFed() && run.paidHalfUnits() == 4, "Locked stage did not advance exactly once");
        helper.assertTrue(pulseWithInitiator(helper.getLevel(), core, entity, player) == 0,
                "Failed stage charged energy");
        helper.assertTrue(entity.run() == null && !entity.suspended() && entity.hasCenter(),
                "Original failed roll did not settle at the second stage");
        done(helper, core, player);
    }

    // ------------------------------------------------------------------ v3：识别、中心物品、主动中止

    private static final String STAGE_TWO_BONE =
            "{\"duration_s\":1,\"energy_per_s\":0,\"offerings\":[{\"type\":\"item\",\"id\":\"minecraft:bone_meal\",\"count\":2}]}";
    private static final String STAGE_TWO_GOLD =
            "{\"duration_s\":1,\"energy_per_s\":0,\"offerings\":[{\"type\":\"item\",\"id\":\"minecraft:gold_ingot\",\"count\":2}]}";

    @GameTest(template = "source_altar_empty")
    public static void identifiesByCenterAndFirstStage(GameTestHelper helper) {
        BlockPos core = build(helper);
        RitualDefinition one = def("id_one", "", STAGE_A);           // 骨粉 ×1
        RitualDefinition two = def("id_two", "", STAGE_TWO_BONE);    // 骨粉 ×2（包含 one）
        RitualDefinition gold = def("id_gold", "", STAGE_TWO_GOLD);  // 金锭 ×2，与 two 件数相同
        RitualDefinition clock = def("id_clock", "minecraft:clock", "", STAGE_A);
        List<RitualDefinition> pool = List.of(one, two, gold, clock);

        RitualRuntime.Identification none = RitualRuntime.identify(helper.getLevel(), core, pool);
        helper.assertTrue(none.match() == null && none.refusal() != null, "Identified a ritual with empty pedestals");

        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        helper.assertTrue(RitualRuntime.identify(helper.getLevel(), core, pool).match() == one, "One bone meal should pick id_one");
        pedestal(helper, core, 2, 2).put(new ItemStack(Items.BONE_MEAL));
        helper.assertTrue(RitualRuntime.identify(helper.getLevel(), core, pool).match() == two,
                "Superset offerings should pick the ritual with more stage 1 items");
        pedestal(helper, core, 3, 0).put(new ItemStack(Items.GOLD_INGOT));
        pedestal(helper, core, -3, 0).put(new ItemStack(Items.GOLD_INGOT));
        helper.assertTrue(RitualRuntime.identify(helper.getLevel(), core, pool).match() == gold,
                "Equal item counts should fall back to ritual id order (id_gold < id_two)");

        RitualCoreBlockEntity entity = core(helper, core);
        entity.takeCenter();
        RitualRuntime.Identification empty = RitualRuntime.identify(helper.getLevel(), core, pool);
        helper.assertTrue(empty.match() == null && empty.refusal() != null, "Identified a ritual without a center item");
        entity.putCenter(new ItemStack(Items.CLOCK));
        helper.assertTrue(RitualRuntime.identify(helper.getLevel(), core, pool).match() == clock, "Clock center should pick id_clock");
        entity.takeCenter();
        entity.putCenter(new ItemStack(Items.COMPASS));
        RitualRuntime.Identification unknown = RitualRuntime.identify(helper.getLevel(), core, pool);
        helper.assertTrue(unknown.match() == null && unknown.refusal() != null, "Identified a ritual for an unused center item");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void withdrawingCenterAbortsForHalfSan(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, 0, 3).put(new ItemStack(Items.GOLD_INGOT));
        RitualDefinition def = def("abort", "\"san_loss\":5,", STAGE_A + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.abortSanLoss(def) == 3, "Half of 5 should round up to 3");
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Start refused");
        second(helper, core, 1);
        RitualCoreBlockEntity entity = core(helper, core);
        helper.assertTrue(!entity.putCenter(new ItemStack(Items.CLOCK)), "Center item replaced while occupied");
        ItemStack taken = RitualRuntime.withdrawCenter(helper.getLevel(), core, entity);
        helper.assertTrue(taken.is(Items.BELL), "Withdrawn item " + taken);
        helper.assertTrue(entity.run() == null, "Withdrawing the center item did not abort");
        float san = SanityServices.get().getSan(player);
        helper.assertTrue(Math.abs(san - 47) < 1e-4, "SAN after abort " + san);
        helper.assertTrue(pedestal(helper, core, -2, -2).offering().isEmpty(), "Consumed offering was returned on abort");
        helper.assertTrue(pedestal(helper, core, 0, 3).offering().is(Items.GOLD_INGOT), "Unconsumed offering was taken on abort");
        // 空闲时取回不扣 SAN
        entity.putCenter(new ItemStack(Items.BELL));
        RitualRuntime.withdrawCenter(helper.getLevel(), core, entity);
        helper.assertTrue(Math.abs(SanityServices.get().getSan(player) - 47) < 1e-4, "Idle withdrawal cost SAN");
        done(helper, core, player);
    }

    @GameTest(template = "source_altar_empty")
    public static void breakingCoreFailsAndDropsCenter(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        RitualDefinition def = def("break", "\"san_loss\":5,", STAGE_A + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Start refused");
        second(helper, core, 1);
        helper.setBlock(CORE, Blocks.AIR);
        float san = SanityServices.get().getSan(player);
        helper.assertTrue(Math.abs(san - 45) < 1e-4, "SAN after breaking the core " + san);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(core).inflate(2),
                item -> item.getItem().is(Items.BELL));
        helper.assertTrue(drops.size() == 1, "Center item drops " + drops.size());
        drops.forEach(ItemEntity::discard);
        done(helper, core, player);
    }

    // ------------------------------------------------------------------ 演出同步（视觉规格 v4 第 6、9、10 条）

    /** RitualCoreBlockEntity.EVENT_END 的值（包内可见，这里按值核对）。 */
    private static final int EVENT_END = 1;

    private static final String STAGE_DOUBLE_BONE =
            "{\"duration_s\":2,\"energy_per_s\":1,\"offerings\":[{\"type\":\"item\",\"id\":\"minecraft:bone_meal\",\"count\":2}]}";

    /** 记录客户端挂钩回调。 */
    private static final class Recorder implements RitualFxHooks.Client {
        private final List<String> events = new ArrayList<>();

        @Override
        public void coreSynced(RitualCoreBlockEntity core) {
            events.add("synced");
        }

        @Override
        public void absorb(RitualCoreBlockEntity core, int pedestal, ItemStack item, int order) {
            events.add("absorb " + pedestal + " " + BuiltInRegistries.ITEM.getKey(item.getItem()) + " x" + item.getCount() + " #" + order);
        }

        @Override
        public void ended(RitualCoreBlockEntity core, int outcome) {
            events.add("ended " + outcome);
        }
    }

    /** 不在世界里的核心（level 为 null），handleUpdateTag 走客户端分支，用来模拟一个客户端。 */
    private static RitualCoreBlockEntity clientCore(GameTestHelper helper, BlockPos core) {
        return new RitualCoreBlockEntity(core, helper.getLevel().getBlockState(core));
    }

    /** 把一份同步包交给模拟客户端，返回这一包触发的挂钩回调；挂钩用完立即恢复原值。 */
    private static List<String> feed(RitualCoreBlockEntity client, CompoundTag tag) {
        RitualFxHooks.Client previous = RitualFxHooks.client();
        Recorder recorder = new Recorder();
        RitualFxHooks.setClient(recorder);
        try {
            client.handleUpdateTag(tag.copy());
        } finally {
            RitualFxHooks.setClient(previous);
        }
        return recorder.events;
    }

    private static int pedestalIndex(int dx, int dz) {
        for (int i = 0; i < RitualLayout.PEDESTALS.size(); i++) {
            int[] o = RitualLayout.PEDESTALS.get(i);
            if (o[0] == dx && o[1] == dz) return i;
        }
        throw new IllegalArgumentException("No pedestal at " + dx + "," + dz);
    }

    /**
     * 本 tick 尚未处理的结算方块事件参数（ServerLevel.blockEvents，SRG f_8556_，javap 核对于 Forge 47.4.10）。
     * 事件在本 tick 末尾才处理，所以在同一次调用里能读到；队列按内容去重，不能用来数重复发送。
     */
    private static List<Integer> endEvents(GameTestHelper helper, BlockPos core) {
        Collection<BlockEventData> queue = ObfuscationReflectionHelper.getPrivateValue(ServerLevel.class, helper.getLevel(), "f_8556_");
        List<Integer> outcomes = new ArrayList<>();
        for (BlockEventData event : queue) {
            if (event.pos().equals(core) && event.block() == RitualContent.CORE.get() && event.paramA() == EVENT_END) {
                outcomes.add(event.paramB());
            }
        }
        return outcomes;
    }

    private static float san(ServerPlayer player) {
        return SanityServices.get().getSan(player);
    }

    @GameTest(template = "source_altar_empty")
    public static void absorbBatchesSyncOncePerTick(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, 3, 0).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, 0, 3).put(new ItemStack(Items.GOLD_INGOT));
        RitualCoreBlockEntity server = core(helper, core);
        RitualCoreBlockEntity watcher = clientCore(helper, core);

        CompoundTag idle = server.getUpdateTag();
        helper.assertTrue(!idle.contains("AbsorbSerial") && !idle.contains("Fx"), "Idle core sent fx data " + idle);
        List<String> first = feed(watcher, idle);
        helper.assertTrue(first.equals(List.of("synced")), "Idle sync " + first);

        RitualDefinition def = def("fx_absorb", "", STAGE_DOUBLE_BONE + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Start refused");
        second(helper, core, 1);
        CompoundTag batch1 = server.getUpdateTag();
        helper.assertTrue(batch1.contains("Fx"), "Running core sent no Fx state");
        helper.assertTrue(batch1.getInt("AbsorbSerial") == 1 && batch1.getList("Absorbed", Tag.TAG_COMPOUND).size() == 2,
                "Stage 1 batch " + batch1);
        // 同一 tick 的两件祭品是同一批，近的先飞（与吞噬顺序一致）
        List<String> stage1 = List.of("synced",
                "absorb " + pedestalIndex(-2, -2) + " minecraft:bone_meal x1 #0",
                "absorb " + pedestalIndex(3, 0) + " minecraft:bone_meal x1 #1");
        List<String> played = feed(watcher, batch1);
        helper.assertTrue(played.equals(stage1), "Stage 1 replay " + played);
        List<String> resent = feed(watcher, batch1);
        helper.assertTrue(resent.equals(List.of("synced")), "Resync replayed the batch " + resent);
        List<String> joined = feed(clientCore(helper, core), batch1);
        helper.assertTrue(joined.equals(List.of("synced")), "First packet after entering the chunk replayed " + joined);

        // 下一 tick 才算新批次；1 tick 不足以让 ticker 自行推进一秒（20 tick 一秒）
        helper.runAfterDelay(1, () -> {
            for (int i = 0; i < 3 && !pedestal(helper, core, 0, 3).offering().isEmpty(); i++) second(helper, core, 1);
            helper.assertTrue(pedestal(helper, core, 0, 3).offering().isEmpty(), "Stage 2 offering not consumed");
            CompoundTag batch2 = server.getUpdateTag();
            helper.assertTrue(batch2.getInt("AbsorbSerial") == 2 && batch2.getList("Absorbed", Tag.TAG_COMPOUND).size() == 1,
                    "Stage 2 batch " + batch2);
            List<String> next = feed(watcher, batch2);
            helper.assertTrue(next.equals(List.of("synced", "absorb " + pedestalIndex(0, 3) + " minecraft:gold_ingot x1 #0")),
                    "Stage 2 replay " + next);
            done(helper, core, player);
        });
    }

    @GameTest(template = "source_altar_empty")
    public static void successQueuesEndEvent(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, 0, 3).put(new ItemStack(Items.GOLD_INGOT));
        RitualDefinition def = def("fx_success", "", STAGE_A + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Start refused");
        second(helper, core, 2);
        helper.assertTrue(core(helper, core).run() != null && endEvents(helper, core).isEmpty(), "End event before settlement");
        second(helper, core, 1);
        helper.assertTrue(core(helper, core).run() == null && !core(helper, core).hasCenter(), "Ritual did not succeed");
        List<Integer> ends = endEvents(helper, core);
        helper.assertTrue(ends.equals(List.of(RitualFxHooks.END_SUCCESS)), "End events " + ends);
        helper.assertTrue(!core(helper, core).getUpdateTag().contains("Fx"), "Settled core still sends Fx state");
        helper.assertTrue(Math.abs(san(player) - 50) < 1e-4, "Success cost SAN " + san(player));
        // 下一 tick 原版已处理掉这条事件（经 BaseEntityBlock 转给方块实体），队列里不应残留
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(endEvents(helper, core).isEmpty(), "End event still queued after a tick");
            done(helper, core, player);
        });
    }

    @GameTest(template = "source_altar_empty")
    public static void failureQueuesEndEventWithSanDebit(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, 0, 3).put(new ItemStack(Items.GOLD_INGOT));
        RitualDefinition def = def("fx_fail", "\"fail_at_stage\":2,\"san_loss\":5,", STAGE_A + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, false) == null, "Start refused");
        second(helper, core, 2);
        helper.assertTrue(endEvents(helper, core).isEmpty() && Math.abs(san(player) - 50) < 1e-4,
                "Settled before the fail stage: SAN " + san(player));
        second(helper, core, 1);
        List<Integer> ends = endEvents(helper, core);
        helper.assertTrue(ends.equals(List.of(RitualFxHooks.END_FAILED)), "End events " + ends);
        helper.assertTrue(Math.abs(san(player) - 45) < 1e-4, "SAN after failure " + san(player));
        done(helper, core, player);
    }

    @GameTest(template = "source_altar_empty")
    public static void abortQueuesEndEventWithHalfSan(GameTestHelper helper) {
        BlockPos core = build(helper);
        ServerPlayer player = player(helper, core);
        energy(core, true);
        pedestal(helper, core, -2, -2).put(new ItemStack(Items.BONE_MEAL));
        pedestal(helper, core, 0, 3).put(new ItemStack(Items.GOLD_INGOT));
        RitualDefinition def = def("fx_abort", "\"san_loss\":5,", STAGE_A + "," + STAGE_B);
        helper.assertTrue(RitualRuntime.start(helper.getLevel(), core, player, def, true) == null, "Start refused");
        second(helper, core, 1);
        helper.assertTrue(endEvents(helper, core).isEmpty(), "End event while running");
        RitualRuntime.withdrawCenter(helper.getLevel(), core, core(helper, core));
        List<Integer> ends = endEvents(helper, core);
        helper.assertTrue(ends.equals(List.of(RitualFxHooks.END_ABORTED)), "End events " + ends);
        helper.assertTrue(Math.abs(san(player) - 47) < 1e-4, "SAN after abort " + san(player));
        done(helper, core, player);
    }

    @GameTest(template = "source_altar_empty", batch = "ritual_weather")
    public static void weatherRitesCheckWorldPermissionAndSettleOnlyOneCompetingRun(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var data = (net.minecraft.world.level.storage.ServerLevelData) level.getLevelData();
        var weatherRule = level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_WEATHER_CYCLE);
        boolean cycle = weatherRule.get();
        boolean rain = data.isRaining();
        boolean thunder = data.isThundering();
        int clearTime = data.getClearWeatherTime();
        int rainTime = data.getRainTime();
        int thunderTime = data.getThunderTime();
        BlockPos first = buildAt(helper, CORE.offset(-6, 0, 0), RitualCategory.OVERWORLD);
        BlockPos second = buildAt(helper, CORE.offset(6, 0, 0), RitualCategory.OVERWORLD);
        ServerPlayer firstPlayer = player(helper, first);
        ServerPlayer secondPlayer = player(helper, second);
        RitualDefinition callRain = effectDefinition("test_weather_rain", "weather", """
                "target":"rain","duration_s":120
                """);
        RitualDefinition clearRain = effectDefinition("test_weather_clear", "weather", """
                "target":"clear","duration_s":60
                """);
        try {
            level.setWeatherParameters(900, 0, false, false);
            weatherRule.set(false, level.getServer());
            assertRefusal(helper, RitualRuntime.start(level, first, firstPlayer, callRain, true),
                    "ritual.forbidden_hex.run.weather_permission");
            weatherRule.set(true, level.getServer());

            helper.assertTrue(RitualRuntime.start(level, first, firstPlayer, callRain, true) == null, "Rain should start");
            Component competing = RitualRuntime.start(level, second, secondPlayer, callRain, true);
            helper.assertTrue(competing == null, "Competing rite should start: " + competing);
            level.setWeatherParameters(0, 100, true, true);
            second(helper, first, 1);
            helper.assertTrue(holding(helper, first, RitualRun.Hold.WEATHER), "Changed weather should hold the run");
            level.setWeatherParameters(900, 0, false, false);
            second(helper, first, 1);
            helper.assertTrue(data.isRaining() && !data.isThundering() && data.getRainTime() == 2400,
                    "The winner must set ordinary rain for the configured duration");

            // Even if another source immediately undoes the weather, the earlier competing run cannot commit.
            level.setWeatherParameters(500, 0, false, false);
            second(helper, second, 1);
            helper.assertTrue(core(helper, second).run() == null && core(helper, second).center().is(Items.BELL)
                    && !data.isRaining(), "The superseded run should keep its center and leave weather untouched");

            level.setWeatherParameters(0, 100, true, true);
            helper.assertTrue(core(helper, first).putCenter(new ItemStack(Items.BELL)), "Could not replace the consumed center");
            helper.assertTrue(RitualRuntime.start(level, first, firstPlayer, clearRain, true) == null, "Clearing should start");
            second(helper, first, 1);
            helper.assertTrue(!data.isRaining() && !data.isThundering() && data.getClearWeatherTime() == 1200,
                    "Clearing should end precipitation and thunder together");
        } finally {
            weatherRule.set(cycle, level.getServer());
            data.setClearWeatherTime(clearTime);
            data.setRainTime(rainTime);
            data.setThunderTime(thunderTime);
            data.setRaining(rain);
            data.setThundering(thunder);
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", batch = "ritual_conversion")
    public static void lifeConversionUsesActualAltarCapacityAndPersistsTheReceipt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = buildAt(helper, CORE, RitualCategory.NETHER);
        RitualCoreBlockEntity core = core(helper, pos);
        core.takeCenter();
        helper.assertTrue(core.putCenter(new ItemStack(Items.GOLDEN_APPLE)), "Could not place the conversion center");
        ServerPlayer player = player(helper, pos);
        SanityServiceImpl.state(player).markCodexUnlock("forbidden_hex:codex/ritual");
        SourceAltarBlockEntity receiver = altar(helper, 0);
        long capacity = receiver.receiveCapacity();
        helper.assertTrue(capacity >= 4, "A functional altar must have room for the test");
        // The ritual selects the nearest eligible animal, including leftovers from other fixtures.
        level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class, new AABB(pos).inflate(5))
                .forEach(Entity::discard);
        var donor = net.minecraft.world.entity.EntityType.COW.create(level);
        helper.assertTrue(donor != null, "Cow creation failed");
        donor.setNoAi(true);
        donor.moveTo(pos.getX() + 1.5, pos.getY() + 1, pos.getZ() + 0.5);
        helper.assertTrue(level.addFreshEntity(donor), "Conversion donor was not loaded");
        float health = donor.getHealth();
        for (int[] at : List.of(RitualLayout.PEDESTALS.get(0), RitualLayout.PEDESTALS.get(1))) {
            helper.assertTrue(pedestal(helper, pos, at[0], at[1]).put(new ItemStack(Items.REDSTONE)), "Missing redstone");
        }
        int[] eye = RitualLayout.PEDESTALS.get(2);
        helper.assertTrue(pedestal(helper, pos, eye[0], eye[1]).put(new ItemStack(Items.FERMENTED_SPIDER_EYE)),
                "Missing fermented spider eye");
        var refusal = RitualRuntime.begin(level, pos, player, true);
        helper.assertTrue(refusal != null
                && refusal.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && text.getKey().equals("message.forbidden_hex.codex.unlock_required"),
                "General ritual research alone must not unlock conversion");
        SanityServiceImpl.state(player).markCodexUnlock("forbidden_hex:codex/red_life_to_source");
        helper.assertTrue(RitualRuntime.begin(level, pos, player, true) == null, "Conversion should start");

        // More energy at the receiving altar cannot pay this run's bill.
        helper.assertTrue(receiver.receive(capacity), "Could not fill the receiver");
        second(helper, pos, 1);
        helper.assertTrue(donor.getHealth() == health && holding(helper, pos, RitualRun.Hold.CONVERSION_FULL),
                "A full receiver must not drain HP");
        helper.assertTrue(receiver.consume(capacity - 4, false), "Could not clear space while leaving a positive balance");
        second(helper, pos, 1);
        helper.assertTrue(donor.getHealth() == health && holding(helper, pos, RitualRun.Hold.NO_ENERGY)
                && receiver.energyUnits() == 4, "Receiver balance must not fund its own ritual");

        energy(pos, true);
        try {
            settle(helper, receiver);
            second(helper, pos, 2);
            helper.assertTrue(donor.getHealth() == health - 1 && receiver.energyUnits() == 8 && core.run().second() == 1,
                    "A paid pulse must debit 1 HP and credit exactly four half-units: health=" + donor.getHealth()
                            + "/" + health + ", energy=" + receiver.energyUnits() + ", operational=" + receiver.isOperational()
                            + ", run=" + core.saveWithoutMetadata().getCompound("Run"));
            CompoundTag saved = core.saveWithoutMetadata();
            CompoundTag conversion = saved.getCompound("Run").getCompound("Conversion");
            helper.assertTrue(conversion.getDouble("Hp") == 1 && conversion.getLong("Units") == 4
                    && receiver.matchesRitualReceiver(conversion.getUUID("Identity")), "The ledger and target identity must be saved");
            core.load(saved);
            helper.assertTrue(core.run().succeeds() && core.run().second() == 1 && core.run().stageFed(),
                    "Reload must preserve the original roll, paid second and offerings");
            second(helper, pos, 1);
            helper.assertTrue(receiver.energyUnits() == 8 && donor.getHealth() == health - 1,
                    "An unavailable initiator after load must not replay the previous pulse");
        } finally {
            RitualRuntime.overrideEnergyForTest(pos, null);
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", batch = "ritual_conversion_resume")
    public static void batchAConversionResumesWithoutNewResearchAndSharesDonor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos conversionPos = buildAt(helper, CORE, RitualCategory.NETHER);
        BlockPos drainPos = buildAt(helper, CORE.offset(8, 0, 0), RitualCategory.NETHER);
        RitualCoreBlockEntity conversion = core(helper, conversionPos);
        RitualCoreBlockEntity drain = core(helper, drainPos);
        ServerPlayer oldActor = player(helper, conversionPos);
        ServerPlayer drainActor = player(helper, drainPos);
        drainActor.setHealth(16f);
        var oldKnowledge = SanityServiceImpl.state(oldActor);
        oldKnowledge.markCodexUnlock("forbidden_hex:codex/ritual");
        SanityServiceImpl.state(drainActor).markCodexUnlock("forbidden_hex:codex/red_drain_life");
        helper.assertTrue(!oldKnowledge.hasCodexUnlock("forbidden_hex:codex/red_life_to_source"),
                "Batch A initiator must not know the new entry");

        SourceAltarBlockEntity receiver = altar(helper, 0);
        var donor = net.minecraft.world.entity.EntityType.COW.create(level);
        helper.assertTrue(donor != null, "Cow creation failed");
        donor.setNoAi(true);
        donor.moveTo(conversionPos.getX() + 4.5, conversionPos.getY() + 1, conversionPos.getZ() + 0.5);
        helper.assertTrue(level.addFreshEntity(donor), "Shared donor was not loaded");
        float initialHp = donor.getHealth();

        conversion.takeCenter();
        helper.assertTrue(conversion.putCenter(new ItemStack(Items.GOLDEN_APPLE)), "Missing conversion center");
        UUID receiverId = receiver.bindRitualReceiver();
        // Use the original research key and a separate first donor so the shared donor stays available.
        var source = com.example.akaishi.forbidden.ritual.data.RitualRegistry
                .get(new ResourceLocation("forbidden_hex", "red_life_to_source")).orElseThrow();
        var json = JsonParser.parseString(source.executionJson()).getAsJsonObject();
        ResourceLocation fixtureId = new ResourceLocation("forbidden_hex", "test_batch_a_conversion");
        json.addProperty("id", fixtureId.toString());
        json.addProperty("unlock_key", "forbidden_hex:codex/ritual");
        var fixture = RitualDefinitionParser.parse(fixtureId, json, RitualDefinitionParser.BUILT_IN);
        for (int i = 0; i < 3; i++) {
            int[] offset = RitualLayout.PEDESTALS.get(i);
            helper.assertTrue(pedestal(helper, conversionPos, offset[0], offset[1])
                    .put(new ItemStack(i < 2 ? Items.REDSTONE : Items.FERMENTED_SPIDER_EYE)), "Missing conversion offering");
        }
        var firstDonor = net.minecraft.world.entity.EntityType.COW.create(level);
        helper.assertTrue(firstDonor != null, "First donor creation failed");
        firstDonor.setNoAi(true);
        firstDonor.moveTo(conversionPos.getX() + 1.5, conversionPos.getY() + 1, conversionPos.getZ() + 0.5);
        helper.assertTrue(level.addFreshEntity(firstDonor), "First donor was not loaded");
        try {
            settle(helper, receiver);
            helper.assertTrue(RitualRuntime.start(level, conversionPos, oldActor, fixture, true) == null,
                    "Conversion fixture did not start");
            helper.assertTrue(pulseWithInitiator(level, conversionPos, conversion, oldActor) == 2,
                    "First conversion payment failed");
        } finally {
            firstDonor.discard();
        }
        CompoundTag paidCore = conversion.saveWithoutMetadata();
        CompoundTag incomplete = paidCore.copy();
        incomplete.getCompound("Run").remove("Recipe");
        conversion.load(incomplete);
        second(helper, conversionPos, 1);
        helper.assertTrue(conversion.suspended() && "missing_definition".equals(conversion.suspensionReason())
                        && conversion.saveWithoutMetadata().getCompound("Run").equals(incomplete.getCompound("Run"))
                        && conversion.takeCenter().isEmpty() && receiver.energyUnits() == 4 && donor.getHealth() == initialHp,
                "Incomplete conversion must retain its exact receipt and stop without replaying the paid pulse");

        conversion.load(paidCore);
        helper.assertTrue(conversion.run() != null && conversion.run().paidHalfUnits() == 2,
                "Full conversion snapshot did not load");

        drain.takeCenter();
        helper.assertTrue(drain.putCenter(new ItemStack(Items.GHAST_TEAR)), "Missing drain center");
        for (int i = 0; i < 5; i++) {
            int[] at = RitualLayout.PEDESTALS.get(i);
            var offering = i < 4 ? Items.NETHER_WART : Items.FERMENTED_SPIDER_EYE;
            helper.assertTrue(pedestal(helper, drainPos, at[0], at[1]).put(new ItemStack(offering)),
                    "Missing drain offering " + i);
        }
        helper.assertTrue(RitualRuntime.begin(level, drainPos, drainActor, true) == null, "Drain did not start");
        helper.assertTrue(drain.saveWithoutMetadata().getCompound("Run").getUUID("DrainDonor").equals(donor.getUUID()),
                "The drain must lock the same donor as conversion");

        long start = level.getGameTime();
        second(helper, conversionPos, 1);
        helper.assertTrue(donor.getHealth() == initialHp && receiver.energyUnits() == 4
                && conversion.run().second() == 1, "An unavailable initiator replayed the offline ledger");
        settle(helper, receiver);
        long conversionDebit = pulseWithInitiator(level, conversionPos, conversion, oldActor);
        long rejectedDrainDebit = pulseWithInitiator(level, drainPos, drain, drainActor);
        CompoundTag resumed = conversion.saveWithoutMetadata().getCompound("Run");
        CompoundTag receipt = resumed.getCompound("Conversion");
        helper.assertTrue(conversionDebit == 2 && conversion.run().paidHalfUnits() == 4
                && conversion.run().second() == 2 && conversion.run().succeeds() && conversion.run().stageFed()
                && resumed.getDouble("Chance") == 0.85 && receipt.getUUID("Identity").equals(receiverId)
                && receipt.getLong("Pos") == receiver.getBlockPos().asLong()
                && receipt.getDouble("Hp") == 2 && receipt.getLong("Units") == 8
                && donor.getHealth() == initialHp - 1 && receiver.energyUnits() == 8
                && conversion.center().is(Items.GOLDEN_APPLE)
                && !oldKnowledge.hasCodexUnlock("forbidden_hex:codex/red_life_to_source"),
                "Old conversion must resume at the original price and receiver without new research or replaying offerings");
        helper.assertTrue(rejectedDrainDebit == 0 && drain.run().second() == 0 && drainActor.getHealth() == 16f
                && drain.run().holding(RitualRun.Hold.DONOR_BUSY), "Drain double-spent the donor in the same tick");

        helper.runAfterDelay(19, () -> {
            helper.assertTrue(level.getGameTime() - start == 19, "Expected exactly 19 elapsed world ticks");
            helper.assertTrue(pulseWithInitiator(level, drainPos, drain, drainActor) == 0 && drain.run().second() == 0
                    && drainActor.getHealth() == 16f && donor.getHealth() == initialHp - 1,
                    "Drain spent the shared donor before 20 ticks had elapsed");
            // Reopening must keep the partial second. Without an online actor no automatic pulse may settle.
            conversion.load(conversion.saveWithoutMetadata());
            drain.load(drain.saveWithoutMetadata());
        });
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(level.getGameTime() - start == 20, "Expected exactly 20 elapsed world ticks");
            // Neighbouring tests' block changes can queue an altar rescan; finish it like altar() does so the
            // receiver is operational and this check isolates the shared-donor contract.
            for (int i = 0; i < 8192 && !receiver.isOperational(); i++) receiver.scanStep(8192);
            helper.assertTrue(receiver.isOperational(), "Receiver altar did not finish its rescan");
            long beforeReverse = receiver.energyUnits();
            long drainDebit = pulseWithInitiator(level, drainPos, drain, drainActor);
            float donorAfterDrain = donor.getHealth();
            float hpLost = initialHp - 1f - donorAfterDrain;
            float hpRestored = drainActor.getHealth() - 16f;
            CompoundTag drainLedger = drain.saveWithoutMetadata().getCompound("Run");
            // The fixture's 50 SAN applies the 0.8 attack multiplier to the planned 1 HP drain.
            helper.assertTrue(drainDebit == 4 && drain.run() != null && drain.run().second() == 1
                    && drain.run().paidHalfUnits() == 4 && Math.abs(hpLost - 0.8f) < 0.0001f
                    && Math.abs(hpLost - hpRestored) < 0.0001f
                    && drainLedger.getFloat("DrainedHp") == hpLost && drainLedger.getFloat("RestoredHp") == hpRestored,
                    "Drain did not settle actual HP at 20 ticks. debit=" + drainDebit + " donorLoss=" + hpLost
                            + " initiatorGain=" + hpRestored + " run=" + drainLedger);
            settle(helper, receiver);
            long reverseDebit = pulseWithInitiator(level, conversionPos, conversion, oldActor);
            helper.assertTrue(reverseDebit == 0
                    && conversion.run().second() == 2 && conversion.run().paidHalfUnits() == 4
                    && conversion.run().holding(RitualRun.Hold.DONOR_BUSY) && receiver.energyUnits() == beforeReverse
                    && donor.getHealth() == donorAfterDrain, "Conversion double-spent the donor after drain won the slot. debit="
                    + reverseDebit + " energy=" + receiver.energyUnits() + "/" + beforeReverse + " donor=" + donor.getHealth()
                    + "/" + donorAfterDrain + " run=" + conversion.saveWithoutMetadata().getCompound("Run"));
            helper.succeed();
        });
    }

    private static long pulseWithInitiator(ServerLevel level, BlockPos pos, RitualCoreBlockEntity core, ServerPlayer player) {
        java.util.Map<UUID, ServerPlayer> onlineById = ObfuscationReflectionHelper.getPrivateValue(
                net.minecraft.server.players.PlayerList.class, level.getServer().getPlayerList(), "f_11197_");
        if (onlineById.putIfAbsent(player.getUUID(), player) != null) throw new IllegalStateException("Fixture UUID already online");
        long[] debit = {0};
        RitualRuntime.overrideEnergyForTest(pos, (world, source, halfUnits, simulate) -> {
            if (!simulate) debit[0] += halfUnits;
            return true;
        });
        try {
            RitualRuntime.second(level, pos, core);
            return debit[0];
        } finally {
            RitualRuntime.overrideEnergyForTest(pos, null);
            onlineById.remove(player.getUUID(), player);
        }
    }

    @GameTest(template = "source_altar_empty", batch = "ritual_manuscript")
    public static void manuscriptFirstStagesSelectTheirOwnRites(GameTestHelper helper) {
        var pool = com.example.akaishi.forbidden.ritual.data.RitualRegistry.all();
        var ids = com.example.akaishi.forbidden.ritual.ManuscriptRites.ids();
        int checked = 0;
        for (var category : RitualCategory.values()) {
            BlockPos at = buildAt(helper, CORE, category);
            var altar = core(helper, at);
            for (var def : pool) {
                if (def.category() != category || !ids.contains(def.id().getPath())) continue;
                altar.takeCenter();
                altar.putCenter(new ItemStack(BuiltInRegistries.ITEM.get(def.centerItem())));
                for (int[] offset : RitualLayout.PEDESTALS) pedestal(helper, at, offset[0], offset[1]).take();
                int slot = 0;
                for (var offer : def.firstStageItems().entrySet()) {
                    for (int i = 0; i < offer.getValue(); i++) {
                        int[] offset = RitualLayout.PEDESTALS.get(slot++);
                        pedestal(helper, at, offset[0], offset[1]).put(new ItemStack(BuiltInRegistries.ITEM.get(offer.getKey())));
                    }
                }
                var found = RitualRuntime.identify(helper.getLevel(), at, pool).match();
                helper.assertTrue(found != null && found.id().equals(def.id()), "Wrong altar match for " + def.id());
                checked++;
            }
            altar.takeCenter();
        }
        helper.assertTrue(checked == ids.size(), "Only " + checked + " manuscript definitions loaded");
        helper.succeed();
    }

    private static BlockPos buildAt(GameTestHelper helper, BlockPos origin, RitualCategory category) {
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) helper.setBlock(origin.offset(x, -1, z), Blocks.STONE);
        }
        helper.setBlock(origin, RitualContent.CORE.get().defaultBlockState());
        for (int[] offset : RitualLayout.CHALK) {
            helper.setBlock(origin.offset(offset[0], 0, offset[1]), RitualContent.chalkBlock(category).defaultBlockState()
                    .setValue(RitualProperties.CATEGORY, category));
        }
        for (int[] offset : RitualLayout.PEDESTALS) {
            helper.setBlock(origin.offset(offset[0], 0, offset[1]), RitualContent.PEDESTAL.get());
        }
        BlockPos pos = helper.absolutePos(origin);
        for (int[] offset : RitualLayout.STABILIZER_SLOTS) {
            helper.setBlock(origin.offset(offset[0], 0, offset[1]), Blocks.AIR);
        }
        refresh(helper, pos);
        helper.assertTrue(helper.getLevel().getBlockState(pos).getValue(RitualProperties.FORMED), "The trial structure must form at " + pos);
        helper.assertTrue(core(helper, pos).putCenter(new ItemStack(Items.BELL)), "Could not place the center item");
        return pos;
    }

    private static RitualDefinition effectDefinition(String id, String type, String options) {
        String body = """
                {
                  "category":"overworld", "center_item":"minecraft:bell", "success":{"base":1},
                  "stages":[{"duration_s":1,"energy_per_s":0}],
                  "outcomes":[{"type":"%s",%s}]
                }
                """.formatted(type, options);
        return RitualDefinitionParser.parse(new ResourceLocation("forbidden_hex", id), JsonParser.parseString(body),
                RitualDefinitionParser.BUILT_IN);
    }
}
