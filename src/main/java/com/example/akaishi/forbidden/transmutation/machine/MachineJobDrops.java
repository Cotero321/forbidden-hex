package com.example.akaishi.forbidden.transmutation.machine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;

public final class MachineJobDrops {
    private MachineJobDrops() { }

    public static List<ItemStack> preserve(List<ItemStack> drops, Item machineItem, BlockEntity machine,
                                           String pendingKey, String... jobKeys) {
        for (int index = 0; index < drops.size(); index++) {
            ItemStack drop = drops.get(index);
            if (!drop.is(machineItem)) continue;
            return attachJob(drops, index, drop, machine, pendingKey, jobKeys);
        }
        return drops;
    }

    private static List<ItemStack> attachJob(List<ItemStack> drops, int index, ItemStack drop,
                                             BlockEntity machine, String pendingKey, String[] jobKeys) {
        CompoundTag state = machine.saveWithoutMetadata();
        Tag pending = state.get(pendingKey);
        if (!(pending instanceof CompoundTag) && !(pending instanceof ListTag list && !list.isEmpty())) return drops;

        // The break handler drops the inventory separately.
        CompoundTag job = new CompoundTag();
        job.put(pendingKey, pending);
        for (String key : jobKeys) {
            Tag value = state.get(key);
            if (value != null) job.put(key, value);
        }
        ItemStack withJob = drop.copyWithCount(1);
        BlockItem.setBlockEntityData(withJob, machine.getType(), job);

        List<ItemStack> result = new ArrayList<>(drops);
        result.set(index, withJob);
        if (drop.getCount() > 1) result.add(index + 1, drop.copyWithCount(drop.getCount() - 1));
        return result;
    }
}
