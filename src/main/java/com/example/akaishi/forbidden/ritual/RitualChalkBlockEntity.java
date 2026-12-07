package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import com.example.akaishi.forbidden.magic.table.MagicWord;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 保存落笔时的词和相对核心的方向，同步给所有看到本区块的玩家。 */
public final class RitualChalkBlockEntity extends BlockEntity {
    private String wordId = "";
    private int slotX;
    private int slotZ;
    private long formedAt = Long.MIN_VALUE;

    public RitualChalkBlockEntity(BlockPos pos, BlockState state) {
        super(AkaishiForbiddenBlockEntities.RITUAL_CHALK.get(), pos, state);
    }

    public String wordId() {
        return wordId;
    }

    public int slotX() {
        return slotX;
    }

    public int slotZ() {
        return slotZ;
    }

    public long formedAt() {
        return formedAt;
    }

    void beginFormation(long gameTime) {
        formedAt = gameTime;
    }

    void inscribe(String word, BlockPos core) {
        String validWord = MagicWord.exists(word) ? word : "";
        int dx = worldPosition.getX() - core.getX();
        int dz = worldPosition.getZ() - core.getZ();
        if (!RitualLayout.isChalkSlot(dx, dz)) return;
        if (wordId.equals(validWord) && slotX == dx && slotZ == dz) return;
        wordId = validWord;
        slotX = dx;
        slotZ = dz;
        setChanged();
        if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (!wordId.isEmpty()) tag.putString("Word", wordId);
        tag.putByte("SlotX", (byte) slotX);
        tag.putByte("SlotZ", (byte) slotZ);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        String storedWord = tag.getString("Word");
        wordId = MagicWord.exists(storedWord) ? storedWord : "";
        int dx = tag.getByte("SlotX");
        int dz = tag.getByte("SlotZ");
        boolean validSlot = RitualLayout.isChalkSlot(dx, dz);
        slotX = validSlot ? dx : 0;
        slotZ = validSlot ? dz : 0;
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
