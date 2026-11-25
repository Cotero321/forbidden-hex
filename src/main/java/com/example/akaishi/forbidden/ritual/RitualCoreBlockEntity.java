package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * 仪式核心的方块实体。保存结构判定出的稳固物摘要（16 个槽位的种类序号，空为 -1），
 * 成功率计算只读这份摘要，不临时扫描世界。加载时把自己登记到结构跟踪器。
 *
 * <p>正在进行的仪式保存在 {@link RitualRun} 里；为 null 即 IDLE，ticker 直接返回，不做任何工作。
 */
public final class RitualCoreBlockEntity extends BlockEntity {
    private int[] summary = empty();
    @Nullable
    private RitualRun run;
    /** 玩家潜行右键选中的仪式；null 表示用本大类的第一个。 */
    @Nullable
    private ResourceLocation selected;

    public RitualCoreBlockEntity(BlockPos pos, BlockState state) {
        super(AkaishiForbiddenBlockEntities.RITUAL_CORE.get(), pos, state);
    }

    private static int[] empty() {
        int[] slots = new int[RitualLayout.STABILIZER_SLOT_COUNT];
        Arrays.fill(slots, -1);
        return slots;
    }

    public int[] summary() {
        return summary.clone();
    }

    public int stabilizerCount() {
        return (int) Arrays.stream(summary).filter(value -> value >= 0).count();
    }

    /** 只在摘要实际变化时写入并标脏。 */
    public void setSummary(int[] value) {
        if (value.length != RitualLayout.STABILIZER_SLOT_COUNT || Arrays.equals(summary, value)) return;
        summary = value.clone();
        setChanged();
    }

    @Nullable
    public RitualRun run() {
        return run;
    }

    void setRun(@Nullable RitualRun value) {
        run = value;
        setChanged();
    }

    void markRunChanged() {
        setChanged();
    }

    @Nullable
    public ResourceLocation selected() {
        return selected;
    }

    public void setSelected(@Nullable ResourceLocation value) {
        selected = value;
        setChanged();
    }

    public static void tick(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, RitualCoreBlockEntity entity) {
        RitualRuntime.tick(level, pos, state, entity);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) RitualStructureTracker.add(server, worldPosition);
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel server) RitualStructureTracker.remove(server, worldPosition);
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putIntArray("Stabilizers", summary);
        if (run != null) tag.put("Run", run.save());
        if (selected != null) tag.putString("Selected", selected.toString());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        int[] saved = tag.getIntArray("Stabilizers");
        int[] loaded = empty();
        int kinds = RitualStabilizerKind.values().length;
        if (saved.length == RitualLayout.STABILIZER_SLOT_COUNT) {
            for (int i = 0; i < saved.length; i++) loaded[i] = saved[i] >= 0 && saved[i] < kinds ? saved[i] : -1;
        }
        summary = loaded;
        run = tag.contains("Run") ? RitualRun.load(tag.getCompound("Run")) : null;
        selected = tag.contains("Selected") ? ResourceLocation.tryParse(tag.getString("Selected")) : null;
    }
}
