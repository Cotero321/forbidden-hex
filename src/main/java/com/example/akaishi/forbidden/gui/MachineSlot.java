package com.example.akaishi.forbidden.gui;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class MachineSlot extends Slot {
    public MachineSlot(Container storage, int index, int column, int row) {
        super(storage, index, column, row);
    }

    @Override public void set(ItemStack stack) {
        if (stack.isEmpty()) {
            container.removeItemNoUpdate(getContainerSlot());
            setChanged();
        } else {
            super.set(stack);
        }
    }
}
