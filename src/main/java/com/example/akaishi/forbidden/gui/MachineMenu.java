package com.example.akaishi.forbidden.gui;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;

public abstract class MachineMenu extends AbstractContainerMenu implements RitualMenuLayout {
    public static final int WIDTH = RitualMenuLayout.WIDTH;
    public static final int INVENTORY_X = RitualMenuLayout.INVENTORY_X;
    public static final int SLOT_STEP = RitualMenuLayout.SLOT_STEP;

    protected MachineMenu(MenuType<?> type, int id) {
        super(type, id);
    }

    protected final void addPlayerSlots(Inventory inventory, int top) {
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, RitualMenuLayout.playerColumnX(column), RitualMenuLayout.hotbarY(top)));
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, 9 + row * 9 + column, RitualMenuLayout.playerColumnX(column),
                        RitualMenuLayout.playerRowY(top, row)));
            }
        }
    }

    @Override public abstract int playerSlotsTop();
}
