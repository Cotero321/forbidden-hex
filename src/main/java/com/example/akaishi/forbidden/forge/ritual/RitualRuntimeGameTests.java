package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualCoreBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualPedestalBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualProperties;
import com.example.akaishi.forbidden.ritual.RitualRun;
import com.example.akaishi.forbidden.ritual.RitualRuntime;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.example.akaishi.forbidden.ritual.RitualStructure;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinitionParser;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 仪式运行时：成功率公式、完整成功流程（祭品吞噬顺序、源能扣除、传送产出）、预定失败点与 SAN 结算、
 * 源能不足等待/恢复/超时、结构破坏与祭品不足的保留期、生命祭品不致死、开始前拒绝不消耗、运行状态存档。
 * v3：按中心物品与阶段 1 祭品识别、成功消耗中心物品、失败保留、主动中止扣一半 SAN、拆核心掉落中心物品。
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
    private static final String TELEPORT = "{\"type\":\"teleport\",\"destination\":\"respawn\",\"targets\":\"initiator\"}";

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
        // 测试仪式不在注册表里：读档后找不到定义，下一秒应安全清除而不是崩溃
        second(helper, core, 1);
        helper.assertTrue(entity.run() == null, "Run with unknown definition was not cleared");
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
}
