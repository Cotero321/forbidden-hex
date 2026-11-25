package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualCoreBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualProperties;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.example.akaishi.forbidden.ritual.RitualStructure;
import com.example.akaishi.forbidden.ritual.RitualStructureTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 仪式结构：布局常量、成型判定、增量跟踪、拆除复位与存档容错。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class RitualStructureGameTests {
    private static final BlockPos CORE = new BlockPos(12, 3, 12);

    private RitualStructureGameTests() { }

    // ------------------------------------------------------------------ 工具

    private static void floor(GameTestHelper helper) {
        for (int x = 6; x <= 18; x++) for (int z = 6; z <= 18; z++) helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
    }

    private static BlockPos at(int[] offset) {
        return CORE.offset(offset[0], 0, offset[1]);
    }

    private static BlockState chalk(RitualCategory category) {
        return RitualContent.chalkBlock(category).defaultBlockState().setValue(RitualProperties.CATEGORY, category);
    }

    private static void core(GameTestHelper helper) {
        floor(helper);
        helper.setBlock(CORE, RitualContent.CORE.get().defaultBlockState());
    }

    private static void fillChalk(GameTestHelper helper, RitualCategory category) {
        for (int[] offset : RitualLayout.CHALK) helper.setBlock(at(offset), chalk(category));
    }

    private static RitualStructure.Result evaluate(GameTestHelper helper) {
        return RitualStructure.evaluate(helper.getLevel(), helper.absolutePos(CORE));
    }

    private static boolean formed(GameTestHelper helper) {
        return helper.getBlockState(CORE).getValue(RitualProperties.FORMED);
    }

    private static boolean rotationClosed(List<int[]> offsets) {
        Set<Integer> keys = new HashSet<>();
        for (int[] offset : offsets) keys.add(offset[0] * 100 + offset[1]);
        for (int[] offset : offsets) if (!keys.contains(-offset[1] * 100 + offset[0])) return false;
        return true;
    }

    // ------------------------------------------------------------------ 布局

    @GameTest(template = "source_altar_empty")
    public static void layoutCountsAndSymmetry(GameTestHelper helper) {
        helper.assertTrue(RitualLayout.CHALK.size() == 12, "Chalk slot count " + RitualLayout.CHALK.size());
        helper.assertTrue(RitualLayout.PEDESTALS.size() == 8, "Pedestal slot count " + RitualLayout.PEDESTALS.size());
        helper.assertTrue(RitualLayout.STABILIZER_SLOTS.size() == RitualLayout.STABILIZER_SLOT_COUNT
                && RitualLayout.STABILIZER_SLOT_COUNT == 16, "Stabilizer slot count");
        helper.assertTrue(RitualLayout.STABILIZER_TIERS.get(0).size() == 4 && RitualLayout.STABILIZER_TIERS.get(1).size() == 4
                && RitualLayout.STABILIZER_TIERS.get(2).size() == 8, "Tier sizes must be 4/4/8");
        List<int[]> all = new ArrayList<>();
        all.addAll(RitualLayout.CHALK);
        all.addAll(RitualLayout.PEDESTALS);
        all.addAll(RitualLayout.STABILIZER_SLOTS);
        Set<Integer> seen = new HashSet<>();
        for (int[] offset : all) {
            helper.assertTrue(seen.add(offset[0] * 100 + offset[1]), "Overlapping slot " + offset[0] + "," + offset[1]);
            helper.assertTrue(RitualLayout.isSlot(offset[0], offset[1]), "isSlot false for a registered slot");
            helper.assertTrue(Math.abs(offset[0]) <= RitualLayout.REACH && Math.abs(offset[1]) <= RitualLayout.REACH,
                    "Slot outside the 9x9 reach");
            helper.assertTrue(!(offset[0] == 0 && offset[1] == 0), "A slot sits on the core itself");
        }
        helper.assertTrue(rotationClosed(RitualLayout.CHALK) && rotationClosed(RitualLayout.PEDESTALS)
                && rotationClosed(RitualLayout.STABILIZER_SLOTS), "Layout is not closed under 90 degree rotation");
        for (List<int[]> tier : RitualLayout.STABILIZER_TIERS) helper.assertTrue(rotationClosed(tier), "A tier is not 4-fold symmetric");
        helper.assertTrue(!RitualLayout.isSlot(4, 1) && !RitualLayout.isSlot(1, 4) && !RitualLayout.isSlot(0, 0) && !RitualLayout.isSlot(5, 0),
                "Non-slot offsets reported as slots");
        helper.succeed();
    }

    // ------------------------------------------------------------------ 成型判定

    @GameTest(template = "source_altar_empty")
    public static void completeChalkFormsAndAppliesState(GameTestHelper helper) {
        core(helper);
        fillChalk(helper, RitualCategory.NETHER);
        var result = evaluate(helper);
        helper.assertTrue(result != null && result.formed() && result.category() == RitualCategory.NETHER
                && result.stabilizerCount() == 0, "Twelve matching chalk lines did not form");
        RitualStructure.apply(helper.getLevel(), helper.absolutePos(CORE), result);
        helper.assertTrue(formed(helper), "Core FORMED was not written");
        helper.assertTrue(helper.getBlockState(CORE).getValue(RitualProperties.CATEGORY) == RitualCategory.NETHER,
                "Core category was not written");
        for (int[] offset : RitualLayout.CHALK) {
            helper.assertTrue(helper.getLevel().getBlockState(helper.absolutePos(at(offset))).getValue(RitualProperties.FORMED),
                    "A chalk line stayed unformed");
        }
        helper.setBlock(at(RitualLayout.CHALK.get(0)), Blocks.AIR);
        var broken = evaluate(helper);
        helper.assertTrue(broken != null && !broken.formed(), "A missing chalk line still formed");
        RitualStructure.apply(helper.getLevel(), helper.absolutePos(CORE), broken);
        helper.assertTrue(!formed(helper), "Core stayed formed after losing a chalk line");
        helper.assertTrue(!helper.getLevel().getBlockState(helper.absolutePos(at(RitualLayout.CHALK.get(1)))).getValue(RitualProperties.FORMED),
                "Remaining chalk lines stayed formed");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void mixedChalkColoursDoNotForm(GameTestHelper helper) {
        core(helper);
        fillChalk(helper, RitualCategory.NETHER);
        helper.setBlock(at(RitualLayout.CHALK.get(5)), chalk(RitualCategory.END));
        var result = evaluate(helper);
        helper.assertTrue(result != null && !result.formed() && result.category() == null, "Mixed chalk colours formed");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void stabilizerRules(GameTestHelper helper) {
        core(helper);
        fillChalk(helper, RitualCategory.NETHER);
        BlockPos slot0 = at(RitualLayout.STABILIZER_SLOTS.get(0));
        BlockPos slot1 = at(RitualLayout.STABILIZER_SLOTS.get(1));
        BlockPos slot2 = at(RitualLayout.STABILIZER_SLOTS.get(2));
        var none = evaluate(helper);
        helper.assertTrue(none != null && none.formed() && none.stabilizerCount() == 0, "Structure without stabilizers must still form");
        helper.setBlock(slot0, RitualContent.stabilizer(RitualStabilizerKind.SOUL_CANDLE_CLUSTER));
        var one = evaluate(helper);
        helper.assertTrue(one != null && one.formed() && one.stabilizerCount() == 1
                && one.stabilizers()[0] == RitualStabilizerKind.SOUL_CANDLE_CLUSTER.ordinal(), "Matching stabilizer was not summarised");
        helper.setBlock(slot1, RitualContent.stabilizer(RitualStabilizerKind.VOID_EYE));
        var wrong = evaluate(helper);
        helper.assertTrue(wrong != null && !wrong.formed(), "A stabilizer of another category was accepted");
        helper.setBlock(slot1, Blocks.AIR);
        helper.setBlock(slot2, Blocks.COBBLESTONE);
        var foreign = evaluate(helper);
        helper.assertTrue(foreign != null && !foreign.formed(), "A foreign block occupying a stabilizer slot was accepted");
        helper.setBlock(slot2, Blocks.AIR);
        var again = evaluate(helper);
        helper.assertTrue(again != null && again.formed() && again.stabilizerCount() == 1, "Structure did not recover after cleanup");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void pedestalSlotRules(GameTestHelper helper) {
        core(helper);
        fillChalk(helper, RitualCategory.OVERWORLD);
        BlockPos slot = at(RitualLayout.PEDESTALS.get(0));
        helper.setBlock(slot, RitualContent.PEDESTAL.get());
        var withPedestal = evaluate(helper);
        helper.assertTrue(withPedestal != null && withPedestal.formed() && withPedestal.category() == RitualCategory.OVERWORLD,
                "A pedestal in a pedestal slot blocked forming");
        helper.setBlock(slot, Blocks.STONE);
        var foreign = evaluate(helper);
        helper.assertTrue(foreign != null && !foreign.formed(), "A foreign block in a pedestal slot was accepted");
        helper.succeed();
    }

    // ------------------------------------------------------------------ 增量跟踪

    @GameTest(template = "source_altar_empty")
    public static void trackerFormsAndBreaksOnTick(GameTestHelper helper) {
        core(helper);
        fillChalk(helper, RitualCategory.END);
        RitualStructureTracker.tick(helper.getLevel());
        helper.assertTrue(formed(helper), "Tracker did not form the structure from queued changes");
        helper.assertTrue(helper.getBlockState(CORE).getValue(RitualProperties.CATEGORY) == RitualCategory.END, "Tracker wrote the wrong category");
        helper.setBlock(CORE.offset(4, 0, 1), Blocks.STONE);
        RitualStructureTracker.tick(helper.getLevel());
        helper.assertTrue(formed(helper), "A change outside every slot broke the structure");
        helper.setBlock(at(RitualLayout.CHALK.get(3)), Blocks.AIR);
        RitualStructureTracker.tick(helper.getLevel());
        helper.assertTrue(!formed(helper), "Tracker did not notice a chalk line disappearing");
        helper.setBlock(at(RitualLayout.CHALK.get(3)), chalk(RitualCategory.END));
        RitualStructureTracker.tick(helper.getLevel());
        helper.assertTrue(formed(helper), "Tracker did not re-form after the chalk line returned");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void removingCoreReleasesParts(GameTestHelper helper) {
        core(helper);
        fillChalk(helper, RitualCategory.NETHER);
        helper.setBlock(at(RitualLayout.PEDESTALS.get(0)), RitualContent.PEDESTAL.get());
        helper.setBlock(at(RitualLayout.STABILIZER_SLOTS.get(0)), RitualContent.stabilizer(RitualStabilizerKind.OBSIDIAN_PLINTH));
        RitualStructureTracker.tick(helper.getLevel());
        helper.assertTrue(formed(helper), "Setup did not form");
        helper.assertTrue(helper.getLevel().getBlockState(helper.absolutePos(at(RitualLayout.STABILIZER_SLOTS.get(0))))
                .getValue(RitualProperties.FORMED), "Stabilizer did not receive FORMED");
        helper.setBlock(CORE, Blocks.AIR);
        for (int[] offset : RitualLayout.CHALK) {
            helper.assertTrue(!helper.getLevel().getBlockState(helper.absolutePos(at(offset))).getValue(RitualProperties.FORMED),
                    "Chalk kept FORMED after the core was removed");
        }
        helper.assertTrue(!helper.getLevel().getBlockState(helper.absolutePos(at(RitualLayout.STABILIZER_SLOTS.get(0))))
                .getValue(RitualProperties.FORMED), "Stabilizer kept FORMED after the core was removed");
        helper.assertTrue(!helper.getLevel().getBlockState(helper.absolutePos(at(RitualLayout.PEDESTALS.get(0))))
                .getValue(RitualProperties.FORMED), "Pedestal kept FORMED after the core was removed");
        helper.succeed();
    }

    // ------------------------------------------------------------------ 方块实体存档

    @GameTest(template = "source_altar_empty")
    public static void coreSummaryPersistsAndRejectsGarbage(GameTestHelper helper) {
        core(helper);
        fillChalk(helper, RitualCategory.OVERWORLD);
        helper.setBlock(at(RitualLayout.STABILIZER_SLOTS.get(0)), RitualContent.stabilizer(RitualStabilizerKind.BONE_BELL));
        helper.setBlock(at(RitualLayout.STABILIZER_SLOTS.get(5)), RitualContent.stabilizer(RitualStabilizerKind.MOSS_PLINTH));
        RitualStructureTracker.tick(helper.getLevel());
        helper.assertTrue(helper.getBlockEntity(CORE) instanceof RitualCoreBlockEntity, "Core has no block entity");
        RitualCoreBlockEntity entity = (RitualCoreBlockEntity) helper.getBlockEntity(CORE);
        helper.assertTrue(entity.stabilizerCount() == 2, "Summary count " + entity.stabilizerCount());
        CompoundTag saved = entity.saveWithoutMetadata();
        helper.assertTrue(saved.getIntArray("Stabilizers").length == RitualLayout.STABILIZER_SLOT_COUNT, "Saved summary has the wrong length");
        int[] before = entity.summary();

        CompoundTag garbage = saved.copy();
        int[] bad = new int[RitualLayout.STABILIZER_SLOT_COUNT];
        for (int i = 0; i < bad.length; i++) bad[i] = i % 2 == 0 ? 999 : -7;
        garbage.putIntArray("Stabilizers", bad);
        entity.load(garbage);
        helper.assertTrue(entity.stabilizerCount() == 0, "Out-of-range kinds were accepted from NBT");

        CompoundTag shortArray = saved.copy();
        shortArray.putIntArray("Stabilizers", new int[]{1, 2, 3});
        entity.load(shortArray);
        helper.assertTrue(entity.stabilizerCount() == 0, "A short summary array was accepted");

        entity.load(saved);
        helper.assertTrue(java.util.Arrays.equals(before, entity.summary()), "Round trip changed the summary");
        helper.succeed();
    }
}
