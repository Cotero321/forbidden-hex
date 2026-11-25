package com.example.akaishi.forbidden.transmutation.biomass;

import com.example.akaishi.forbidden.gui.MachineMenu;
import com.example.akaishi.forbidden.gui.MachineSlot;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class BiomassConverterMenu extends MachineMenu {
    private static final int MACHINE_SLOTS = BiomassConverterBlockEntity.SLOTS;
    private final BiomassConverterBlockEntity converter;
    private final ContainerData data;

    public BiomassConverterMenu(int id, Inventory inventory, BiomassConverterBlockEntity converter) {
        this(id, inventory, converter, converter == null ? new SimpleContainerData(3) : converter.data());
    }

    private BiomassConverterMenu(int id, Inventory inventory, BiomassConverterBlockEntity converter, ContainerData data) {
        super(BiomassConverterContent.MENU.get(), id);
        addMachineSlots(converter, data);
        addPlayerSlots(inventory, playerSlotsTop());
        this.converter = converter;
        this.data = data;
        addDataSlots(data);
    }

    private void addMachineSlots(BiomassConverterBlockEntity converter, ContainerData data) {
        Container storage = converter == null ? new SimpleContainer(MACHINE_SLOTS) : converter;
        for (int index = 0; index < MACHINE_SLOTS; index++) {
            int slotIndex = index;
            int columnX = index == BiomassConverterBlockEntity.INPUT ? 57 : 161;
            int rowY = 43;
            addSlot(new MachineSlot(storage, index, columnX, rowY) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return super.mayPlace(stack) && slotIndex == BiomassConverterBlockEntity.INPUT
                            && (converter != null ? converter.canPlaceItem(slotIndex, stack)
                            : data.get(2) != BiomassConverterBlockEntity.STATUS_PROCESSING
                            && BiomassConverterBlockEntity.acceptsInput(stack));
                }
            });
        }
    }

    @Override public int playerSlotsTop() { return 116; }
    public int progress() { return data.get(0); }
    public int duration() { return data.get(1); }
    public int status() { return data.get(2); }

    @Override public boolean stillValid(Player player) {
        return converter == null ? player.level().isClientSide : converter.stillValid(player);
    }

    @Override public void clicked(int slotId, int button, ClickType type, Player player) {
        if (player.level().isClientSide || canInteract(player)) super.clicked(slotId, button, type, player);
    }

    private boolean canInteract(Player player) {
        return (player.level().isClientSide || player.containerMenu == this) && player.isAlive()
                && !player.isSpectator() && stillValid(player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!canInteract(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < MACHINE_SLOTS) {
            if (!moveItemStackTo(stack, MACHINE_SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else if (status() == BiomassConverterBlockEntity.STATUS_PROCESSING
                || !moveItemStackTo(stack, BiomassConverterBlockEntity.INPUT, BiomassConverterBlockEntity.OUTPUT, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
