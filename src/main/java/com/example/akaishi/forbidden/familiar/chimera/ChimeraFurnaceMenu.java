package com.example.akaishi.forbidden.familiar.chimera;

import com.example.akaishi.forbidden.gui.MachineMenu;
import com.example.akaishi.forbidden.gui.MachineSlot;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

/** Each viewer has their own page; changing a page never consumes or moves inputs. */
public final class ChimeraFurnaceMenu extends MachineMenu {
    public static final int PROCESS = 2;
    private final ChimeraFurnaceBlockEntity furnace;
    private final ContainerData data;
    private int page;

    public ChimeraFurnaceMenu(int id, Inventory playerInventory, ChimeraFurnaceBlockEntity furnace) {
        super(ChimeraFurnaceContent.MENU.get(), id);
        addMachineSlots(furnace, playerInventory.player);
        addPlayerSlots(playerInventory, playerSlotsTop());
        this.furnace = furnace;
        data = furnace != null && !playerInventory.player.level().isClientSide ? furnace.data() : new SimpleContainerData(1);
        addDataSlots(data);
        addDataSlot(new DataSlot() {
            @Override public int get() { return page; }
            @Override public void set(int value) { page = value; }
        });
    }

    /**
     * Icon positions of CONTRACT, CORE, CRYSTAL and RESULT: the three inputs sit on the vertices of the ritual
     * triangle (pact lower-left, core apex, soul lower-right) around the heart at (117, 62); the result sits at
     * the end of the outflow channel. Slot indices, and so hoppers and quick-move, are unchanged.
     */
    private static final int[][] SLOT_POSITIONS = {{87, 67}, {109, 28}, {131, 67}, {182, 54}};

    private void addMachineSlots(ChimeraFurnaceBlockEntity furnace, Player viewer) {
        Container storage = furnace == null ? new SimpleContainer(ChimeraFurnaceBlockEntity.SLOT_COUNT) : furnace;
        for (int index = 0; index < ChimeraFurnaceBlockEntity.SLOT_COUNT; index++) {
            int slotIndex = index;
            int columnX = SLOT_POSITIONS[index][0];
            int rowY = SLOT_POSITIONS[index][1];
            addSlot(new MachineSlot(storage, index, columnX, rowY) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return super.mayPlace(stack) && ChimeraFurnaceBlockEntity.acceptsInput(slotIndex, stack)
                            && (slotIndex != ChimeraFurnaceBlockEntity.CONTRACT || FamiliarContractItem.canUse(stack, viewer));
                }
                @Override public boolean mayPickup(Player player) {
                    return super.mayPickup(player) && ((slotIndex != ChimeraFurnaceBlockEntity.CONTRACT
                            && slotIndex != ChimeraFurnaceBlockEntity.RESULT) || getItem().isEmpty()
                            || FamiliarContractItem.canUse(getItem(), player));
                }
                @Override public int getMaxStackSize() { return 1; }
            });
        }
    }

    /** 18 px lower than the row layout: the array needs a cost row and a status row under it. */
    @Override public int playerSlotsTop() { return 146; }
    public boolean isFor(ChimeraFurnaceBlockEntity furnace) { return this.furnace == furnace; }
    public int page() { return page; }
    public int status() { return data.get(0); }
    @Override public boolean stillValid(Player player) { return furnace == null ? player.level().isClientSide : furnace.stillValid(player); }
    @Override public boolean clickMenuButton(Player player, int action) {
        if (player.level().isClientSide || player.containerMenu != this || !stillValid(player)
                || !player.isAlive() || player.isSpectator() || furnace == null) return false;
        if (action == 0 || action == 1) {
            if (page != action) furnace.clearStatus();
            page = action; broadcastChanges(); return true;
        }
        if (action != PROCESS) return false;
        boolean processed = furnace.process(player, page);
        broadcastChanges();
        return processed;
    }
    @Override public void clicked(int slotId, int button, ClickType type, Player player) {
        if (player.level().isClientSide || player.containerMenu == this && stillValid(player) && !player.isSpectator())
            super.clicked(slotId, button, type, player);
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if ((!player.level().isClientSide && player.containerMenu != this) || !player.isAlive()
                || !stillValid(player) || player.isSpectator() || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (index < 4) {
            if (!moveItemStackTo(stack, 4, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, 3, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
