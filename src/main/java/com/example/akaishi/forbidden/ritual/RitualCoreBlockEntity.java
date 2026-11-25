package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * 仪式核心的方块实体。保存结构判定出的稳固物摘要（16 个槽位的种类序号，空为 -1），
 * 成功率计算只读这份摘要，不临时扫描世界。加载时把自己登记到结构跟踪器。
 *
 * <p>正在进行的仪式保存在 {@link RitualRun} 里；为 null 即 IDLE，ticker 直接返回，不做任何工作。
 *
 * <p>核心兼作中心基座（docs/ritual-runtime-flow.md v3）：放 1 件中心物品，用来识别仪式。
 * 旧存档里的 {@code Selected}（v2 潜行切换选择）读档时忽略。
 */
public final class RitualCoreBlockEntity extends BlockEntity {
    private int[] summary = empty();
    @Nullable
    private RitualRun run;
    /** 中心物品（最多 1 件）。 */
    private ItemStack center = ItemStack.EMPTY;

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

    /** 中心物品的副本；空表示没有放。 */
    public ItemStack center() {
        return center.copy();
    }

    public boolean hasCenter() {
        return !center.isEmpty();
    }

    /** 放上 1 件中心物品；已有物品或在客户端时拒绝。 */
    public boolean putCenter(ItemStack stack) {
        if (level == null || level.isClientSide || !center.isEmpty() || stack.isEmpty()) return false;
        center = stack.copyWithCount(1);
        changed();
        return true;
    }

    /** 取下中心物品（成功时由运行时消耗，取回或掉落由调用方处理）。 */
    public ItemStack takeCenter() {
        if (center.isEmpty()) return ItemStack.EMPTY;
        ItemStack taken = center;
        center = ItemStack.EMPTY;
        changed();
        return taken;
    }

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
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
        if (!center.isEmpty()) tag.put("Center", center.save(new CompoundTag()));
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
        center = tag.contains("Center") ? ItemStack.of(tag.getCompound("Center")) : ItemStack.EMPTY;
        if (!center.isEmpty()) center.setCount(1);
    }

    /** 只同步展示需要的中心物品，不把运行状态和稳固物摘要发给客户端。 */
    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        if (!center.isEmpty()) tag.put("Center", center.save(new CompoundTag()));
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        center = tag.contains("Center") ? ItemStack.of(tag.getCompound("Center")) : ItemStack.EMPTY;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection, ClientboundBlockEntityDataPacket packet) {
        CompoundTag tag = packet.getTag();
        handleUpdateTag(tag == null ? new CompoundTag() : tag);
    }
}
