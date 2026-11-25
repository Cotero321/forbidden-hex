package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 仪式基座：放置祭品物品（每座 1 件）。物品只在开始检查和阶段点被读取，不逐 tick 查询。 */
public final class RitualPedestalBlockEntity extends BlockEntity {
    private ItemStack offering = ItemStack.EMPTY;

    public RitualPedestalBlockEntity(BlockPos pos, BlockState state) {
        super(AkaishiForbiddenBlockEntities.RITUAL_PEDESTAL.get(), pos, state);
    }

    public ItemStack offering() {
        return offering.copy();
    }

    public boolean put(ItemStack stack) {
        if (level == null || level.isClientSide || !offering.isEmpty() || stack.isEmpty()) return false;
        offering = stack.copyWithCount(1);
        changed();
        return true;
    }

    public ItemStack take() {
        if (offering.isEmpty()) return ItemStack.EMPTY;
        ItemStack taken = offering;
        offering = ItemStack.EMPTY;
        changed();
        return taken;
    }

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (!offering.isEmpty()) tag.put("Offering", offering.save(new CompoundTag()));
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        offering = tag.contains("Offering") ? ItemStack.of(tag.getCompound("Offering")) : ItemStack.EMPTY;
        if (!offering.isEmpty()) offering.setCount(1);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
