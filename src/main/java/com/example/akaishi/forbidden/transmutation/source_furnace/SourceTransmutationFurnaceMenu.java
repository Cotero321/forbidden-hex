package com.example.akaishi.forbidden.transmutation.source_furnace;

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

/** Nine-input menu; philosopher's stone is a preserved input in the normal grid. */
public final class SourceTransmutationFurnaceMenu extends MachineMenu {
    public static final int CYCLE_TIER = 0;
    private static final int MACHINE_SLOTS = SourceTransmutationFurnaceBlockEntity.SLOTS;
    private final SourceTransmutationFurnaceBlockEntity furnace;
    private final ContainerData data;

    public SourceTransmutationFurnaceMenu(int id, Inventory playerInventory) {
        this(id, playerInventory, null, new SimpleContainerData(4));
    }

    public SourceTransmutationFurnaceMenu(int id, Inventory playerInventory, SourceTransmutationFurnaceBlockEntity furnace, ContainerData data) {
        super(SourceTransmutationFurnaceContent.MENU.get(), id);
        addMachineSlots(furnace, data);
        addPlayerSlots(playerInventory, playerSlotsTop());
        this.furnace = furnace;
        this.data = data;
        addDataSlots(data);
    }

    private void addMachineSlots(SourceTransmutationFurnaceBlockEntity furnace, ContainerData data) {
        Container storage = furnace == null ? new SimpleContainer(MACHINE_SLOTS) : furnace;
        for (int index = 0; index < MACHINE_SLOTS; index++) {
            int slotIndex = index;
            int columnX = index == SourceTransmutationFurnaceBlockEntity.OUTPUT ? 175 : 23 + index % 3 * 22;
            int rowY = index == SourceTransmutationFurnaceBlockEntity.OUTPUT ? 69 : 47 + index / 3 * 22;
            addSlot(new MachineSlot(storage, index, columnX, rowY) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return super.mayPlace(stack) && (furnace != null ? furnace.canPlaceItem(slotIndex, stack)
                            : slotIndex < SourceTransmutationFurnaceBlockEntity.INPUT_COUNT && !stack.isEmpty()
                            && data.get(3) != SourceTransmutationFurnaceBlockEntity.STATUS_PROCESSING);
                }
            });
        }
    }

    @Override public int playerSlotsTop() { return 145; }

    public int progress() { return data.get(0); }
    public int duration() { return data.get(1); }
    public int tier() { return data.get(2); }
    public int status() { return data.get(3); }
    @Override public boolean stillValid(Player player) {
        return furnace == null ? player.level().isClientSide : furnace.stillValid(player);
    }

    @Override public void clicked(int slotId, int button, ClickType type, Player player) {
        if (player.level().isClientSide || canInteract(player)) super.clicked(slotId, button, type, player);
    }

    private boolean canInteract(Player player) {
        return (player.level().isClientSide || player.containerMenu == this) && player.isAlive()
                && !player.isSpectator() && stillValid(player);
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (id != CYCLE_TIER || furnace == null || !canInteract(player)
                || status() == SourceTransmutationFurnaceBlockEntity.STATUS_PROCESSING) return false;
        furnace.cycleTier();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!canInteract(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < MACHINE_SLOTS) {
            if (!moveItemStackTo(stack, MACHINE_SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else if (status() == SourceTransmutationFurnaceBlockEntity.STATUS_PROCESSING
                || !moveItemStackTo(stack, SourceTransmutationFurnaceBlockEntity.INPUT,
                SourceTransmutationFurnaceBlockEntity.INPUT_COUNT, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
