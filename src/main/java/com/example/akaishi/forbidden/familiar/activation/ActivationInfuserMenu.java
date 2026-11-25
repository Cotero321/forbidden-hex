package com.example.akaishi.forbidden.familiar.activation;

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

/** Three-slot server-authoritative activation menu. */
public final class ActivationInfuserMenu extends MachineMenu {
    private static final int MACHINE_SLOTS = ActivationInfuserBlockEntity.SLOTS;
    private final ActivationInfuserBlockEntity infuser;
    private final ContainerData data;

    public ActivationInfuserMenu(int id, Inventory playerInventory, ActivationInfuserBlockEntity infuser) {
        this(id, playerInventory, infuser, infuser == null ? new SimpleContainerData(4) : infuser.data());
    }

    private ActivationInfuserMenu(int id, Inventory playerInventory, ActivationInfuserBlockEntity infuser, ContainerData data) {
        super(ActivationInfuserContent.MENU.get(), id);
        addMachineSlots(infuser, data);
        addPlayerSlots(playerInventory, playerSlotsTop());
        this.infuser = infuser;
        this.data = data;
        addDataSlots(data);
    }

    private void addMachineSlots(ActivationInfuserBlockEntity infuser, ContainerData data) {
        Container storage = infuser == null ? new SimpleContainer(MACHINE_SLOTS) : infuser;
        for (int index = 0; index < MACHINE_SLOTS; index++) {
            int slotIndex = index;
            int columnX = index == ActivationInfuserBlockEntity.MATERIAL ? 43 : index == ActivationInfuserBlockEntity.BIOMASS ? 99 : 175;
            int rowY = 43;
            addSlot(new MachineSlot(storage, index, columnX, rowY) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return super.mayPlace(stack) && (infuser != null ? infuser.canPlaceItem(slotIndex, stack)
                            : data.get(2) != ActivationInfuserBlockEntity.PROCESSING
                            && ActivationInfuserBlockEntity.acceptsInput(slotIndex, stack));
                }

                @Override public int getMaxStackSize() {
                    return slotIndex == ActivationInfuserBlockEntity.MATERIAL ? 1 : super.getMaxStackSize();
                }
            });
        }
    }

    @Override public int playerSlotsTop() { return 116; }

    public int progress() { return data.get(0); }
    public int duration() { return data.get(1); }
    public int status() { return data.get(2); }
    public int biomassCost() { return data.get(3); }
    @Override public boolean stillValid(Player player) {
        return infuser == null ? player.level().isClientSide : infuser.stillValid(player);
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
        } else if (status() == ActivationInfuserBlockEntity.PROCESSING
                || !moveItemStackTo(stack, ActivationInfuserBlockEntity.MATERIAL, ActivationInfuserBlockEntity.BIOMASS + 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
