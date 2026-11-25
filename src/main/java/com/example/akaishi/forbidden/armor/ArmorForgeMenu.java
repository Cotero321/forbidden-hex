package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.gui.MachineSlot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.SimpleContainer;

public final class ArmorForgeMenu extends AbstractContainerMenu {
    private final net.minecraft.world.Container inventory;
    private final ArmorForgeBlockEntity forge;
    private final ContainerData data;
    private int page;
    public ArmorForgeMenu(int id, Inventory inv, BlockPos pos) {
        this(id, inv, null, new SimpleContainerData(3));
    }
    public ArmorForgeMenu(int id, Inventory inv, ArmorForgeBlockEntity forge, ContainerData data) {
        super(ArmorForgeContent.MENU.get(), id);
        this.inventory = forge == null ? new SimpleContainer(ArmorForgeSlotLayout.MACHINE_SLOTS) : forge;
        this.forge = forge;
        this.data = data;
        for (int index = 0; index < ArmorForgeSlotLayout.MACHINE_SLOTS; index++) {
            int slotIndex = index;
            boolean result = index == ArmorForgeSlotLayout.RESULT;
            addSlot(new MachineSlot(inventory, index, 15 + 33 * index, 54) {
                @Override public boolean isActive() { return page == 0; }
                @Override public boolean mayPlace(ItemStack stack) {
                    return isActive() && !result && (forge == null
                            ? ArmorForgeBlockEntity.acceptsInput(slotIndex, stack) && status() != ArmorForgeBlockEntity.STATUS_PROCESSING
                            : forge.canPlaceItem(slotIndex, stack));
                }
                @Override public boolean mayPickup(Player player) {
                    return isActive() && (result || status() != ArmorForgeBlockEntity.STATUS_PROCESSING);
                }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) addSlot(new Slot(inv, 9 + row * 9 + col, 28 + col * 18, 108 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, 28 + col * 18, 166));
        addDataSlots(data);
        addDataSlot(new DataSlot() {
            @Override public int get() { return page; }
            @Override public void set(int value) { page = Math.max(0, Math.min(1, value)); }
        });
    }
    @Override public boolean stillValid(Player player) { return forge == null ? player.level().isClientSide : forge.stillValid(player); }
    public int progress() { return getData(0); }
    public int duration() { return getData(1); }
    public int status() { return getData(2); }
    public int page() { return page; }
    public String styleId() {
        ItemStack template = slots.get(ArmorForgeSlotLayout.TEMPLATE).getItem();
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values())
            if (ArmorTemplateItems.matches(template, style, part)) return style.id();
        return "unknown";
    }
    public String partId() {
        ItemStack template = slots.get(ArmorForgeSlotLayout.TEMPLATE).getItem();
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values())
            if (ArmorTemplateItems.matches(template, style, part)) return part.id();
        return "unknown";
    }
    public int requiredMetals() { return required(0); }
    public int requiredLeathers() { return required(1); }
    public int requiredThreads() { return required(2); }
    public int requiredSilks() { return required(3); }
    private int required(int category) {
        ItemStack template = slots.get(ArmorForgeSlotLayout.TEMPLATE).getItem();
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values()) {
            if (!ArmorTemplateItems.matches(template, style, part)) continue;
            return switch (category) {
                case 0 -> style.metals();
                case 1 -> style.leathers();
                case 2 -> style.threads();
                default -> style.silks();
            };
        }
        return 0;
    }
    public long sourceCost() {
        ItemStack template = slots.get(ArmorForgeSlotLayout.TEMPLATE).getItem();
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values())
            if (ArmorTemplateItems.matches(template, style, part)) return ArmorForgeRules.sourceCost(style, part);
        return 0L;
    }
    @Override public boolean clickMenuButton(Player player, int action) {
        if (player.level().isClientSide || !canInteract(player) || forge == null) return false;
        if (action != 0 && action != 1) return false;
        page = action;
        broadcastChanges();
        return true;
    }
    private int getData(int index) { return data.get(index); }
    private boolean canInteract(Player player) {
        return (player.level().isClientSide || player.containerMenu == this) && player.isAlive()
                && !player.isSpectator() && stillValid(player);
    }
    @Override public void clicked(int index, int button, ClickType type, Player player) {
        if (!canInteract(player)) return;
        if (page != 0 && index >= 0 && index < ArmorForgeSlotLayout.MACHINE_SLOTS) return;
        super.clicked(index, button, type, player);
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!canInteract(player) || page != 0 || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < ArmorForgeSlotLayout.MACHINE_SLOTS) {
            if (!moveItemStackTo(stack, ArmorForgeSlotLayout.MACHINE_SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else if (status() == ArmorForgeBlockEntity.STATUS_PROCESSING
                || !moveItemStackTo(stack, ArmorForgeSlotLayout.TEMPLATE, ArmorForgeSlotLayout.RESULT, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
