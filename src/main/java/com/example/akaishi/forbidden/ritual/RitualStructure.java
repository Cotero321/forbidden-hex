package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * 结构成型判定与状态写入。只读固定坐标（核心 1 + 粉笔 12 + 基座位 8 + 稳固物槽位 16），不扫描区域。
 * 规则见 docs/ritual-altar-structure.md §8。
 */
public final class RitualStructure {
    private RitualStructure() {
    }

    /**
     * 判定结果。formed=false 时 category 为 null。
     * stabilizers 长度恒为 16，值为 {@link RitualStabilizerKind#ordinal()}，空槽位为 -1。
     */
    public record Result(boolean formed, @Nullable RitualCategory category, int[] stabilizers) {
        public int stabilizerCount() {
            return (int) Arrays.stream(stabilizers).filter(value -> value >= 0).count();
        }
    }

    private static int[] emptySlots() {
        int[] slots = new int[RitualLayout.STABILIZER_SLOT_COUNT];
        Arrays.fill(slots, -1);
        return slots;
    }

    /** 以某个粉笔位置反查核心：该位置是某核心的粉笔槽位则返回核心坐标，否则 null。 */
    @Nullable
    public static BlockPos findCoreForChalk(Level level, BlockPos chalkPos) {
        for (int[] offset : RitualLayout.CHALK) {
            BlockPos candidate = chalkPos.offset(-offset[0], 0, -offset[1]);
            if (level.hasChunkAt(candidate) && level.getBlockState(candidate).getBlock() instanceof RitualCoreBlock) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * @return 判定结果；任一槽位所在区块未加载时返回 null（调用方稍后重试），核心已不存在也返回 null。
     */
    @Nullable
    public static Result evaluate(Level level, BlockPos core) {
        if (!level.hasChunkAt(core) || !(level.getBlockState(core).getBlock() instanceof RitualCoreBlock)) return null;
        for (int[] offset : RitualLayout.CHALK) if (!level.hasChunkAt(core.offset(offset[0], 0, offset[1]))) return null;
        for (int[] offset : RitualLayout.PEDESTALS) if (!level.hasChunkAt(core.offset(offset[0], 0, offset[1]))) return null;
        for (int[] offset : RitualLayout.STABILIZER_SLOTS) if (!level.hasChunkAt(core.offset(offset[0], 0, offset[1]))) return null;

        int[] stabilizers = emptySlots();
        RitualCategory category = null;
        for (int[] offset : RitualLayout.CHALK) {
            BlockState state = level.getBlockState(core.offset(offset[0], 0, offset[1]));
            if (!(state.getBlock() instanceof RitualChalkBlock)) return new Result(false, null, stabilizers);
            RitualCategory value = state.getValue(RitualProperties.CATEGORY);
            if (category == null) category = value;
            else if (category != value) return new Result(false, null, stabilizers);
        }
        for (int[] offset : RitualLayout.PEDESTALS) {
            BlockState state = level.getBlockState(core.offset(offset[0], 0, offset[1]));
            if (!state.isAir() && !(state.getBlock() instanceof RitualPedestalBlock)) return new Result(false, null, stabilizers);
        }
        for (int i = 0; i < RitualLayout.STABILIZER_SLOT_COUNT; i++) {
            int[] offset = RitualLayout.STABILIZER_SLOTS.get(i);
            BlockState state = level.getBlockState(core.offset(offset[0], 0, offset[1]));
            if (state.isAir()) continue;
            if (state.getBlock() instanceof RitualStabilizerBlock block && block.kind().category() == category) {
                stabilizers[i] = block.kind().ordinal();
            } else {
                return new Result(false, null, emptySlots());
            }
        }
        return new Result(true, category, stabilizers);
    }

    /** 把判定结果写回核心及各部件的 FORMED 状态，并更新核心的稳固物摘要。只改发生变化的方块。 */
    public static void apply(Level level, BlockPos core, Result result) {
        BlockState coreState = level.getBlockState(core);
        if (!(coreState.getBlock() instanceof RitualCoreBlock)) return;
        boolean formed = result.formed();
        BlockState updated = coreState.setValue(RitualProperties.FORMED, formed);
        if (formed && result.category() != null) updated = updated.setValue(RitualProperties.CATEGORY, result.category());
        if (updated != coreState) level.setBlock(core, updated, 2);
        if (level.getBlockEntity(core) instanceof RitualCoreBlockEntity entity) entity.setSummary(result.stabilizers());
        apply(level, core, RitualLayout.CHALK, formed);
        apply(level, core, RitualLayout.PEDESTALS, formed);
        apply(level, core, RitualLayout.STABILIZER_SLOTS, formed);
    }

    /** 核心被移除后，把残留部件的 FORMED 复位（此时核心方块已不在原位，所以不走 {@link #apply}）。 */
    public static void release(Level level, BlockPos core) {
        apply(level, core, RitualLayout.CHALK, false);
        apply(level, core, RitualLayout.PEDESTALS, false);
        apply(level, core, RitualLayout.STABILIZER_SLOTS, false);
    }

    private static void apply(Level level, BlockPos core, Iterable<int[]> offsets, boolean formed) {
        for (int[] offset : offsets) {
            BlockPos pos = core.offset(offset[0], 0, offset[1]);
            if (!level.hasChunkAt(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof RitualStructurePart && state.hasProperty(RitualProperties.FORMED)
                    && state.getValue(RitualProperties.FORMED) != formed) {
                level.setBlock(pos, state.setValue(RitualProperties.FORMED, formed), 2);
                if (formed && state.getBlock() instanceof RitualChalkBlock && state.getValue(RitualChalkBlock.WRITTEN)) {
                    level.blockEvent(pos, state.getBlock(), RitualChalkBlock.FORMATION_EVENT, 0);
                }
            }
        }
    }
}
