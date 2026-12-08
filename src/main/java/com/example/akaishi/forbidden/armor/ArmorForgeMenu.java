package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.gui.MachineSlot;
import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import com.example.akaishi.forbidden.weapon.WeaponForgePart;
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

import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

public final class ArmorForgeMenu extends AbstractContainerMenu {
    private final net.minecraft.world.Container inventory;
    private final ArmorForgeBlockEntity forge;
    private final ContainerData data;
    private int page;
    public ArmorForgeMenu(int id, Inventory inv, BlockPos pos) {
        this(id, inv, null, new SimpleContainerData(ArmorForgeBlockEntity.PAGE_STATUS_OFFSET + PAGE_COUNT));
    }
    public ArmorForgeMenu(int id, Inventory inv, ArmorForgeBlockEntity forge, ContainerData data) {
        super(ArmorForgeContent.MENU.get(), id);
        this.inventory = forge == null ? new SimpleContainer(ArmorForgeSlotLayout.MACHINE_SLOTS) : forge;
        this.forge = forge;
        this.data = data;
        for (int index = 0; index < ArmorForgeSlotLayout.MACHINE_SLOTS; index++) {
            int slotIndex = index;
            boolean result = isOutput(index);
            addSlot(new MachineSlot(inventory, index, x(index), y(index)) {
                @Override public boolean isActive() { return ArmorForgeSlotLayout.page(slotIndex) == page; }
                @Override public int getMaxStackSize(ItemStack stack) {
                    if (isWeaponAssemblySlot(slotIndex, stack)) {
                        return Math.min(super.getMaxStackSize(stack), ForgeAssembly.slotLimit(inventory, slotIndex, stack));
                    }
                    return isRawMaterial(slotIndex) ? getMaxStackSize() : super.getMaxStackSize(stack);
                }
                @Override public ItemStack remove(int amount) {
                    // Raw wells can hold several units of a normally unstackable material.
                    return super.remove(Math.min(amount, getItem().getMaxStackSize()));
                }
                @Override public boolean mayPlace(ItemStack stack) {
                    return isActive() && !result && (forge == null
                            ? workingPage() < 0 && ArmorForgeBlockEntity.acceptsInput(inventory, slotIndex, stack)
                            : forge.canPlaceItem(slotIndex, stack));
                }
                @Override public boolean mayPickup(Player player) {
                    return isActive() && (result || workingPage() < 0);
                }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) addSlot(new Slot(inv, 9 + row * 9 + col, 18 + col * 18, 107 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, 18 + col * 18, 163));
        if (forge != null && (workingPage() == LEGACY_PAGE || !inventory.getItem(RESULT).isEmpty()
                || !inventory.getItem(TEMPLATE).isEmpty())) {
            page = LEGACY_PAGE;
        }
        addDataSlots(data);
        addDataSlot(new DataSlot() {
            @Override public int get() { return page; }
            @Override public void set(int value) { page = Math.max(ASSEMBLY_PAGE, Math.min(LEGACY_PAGE, value)); }
        });
    }
    @Override public boolean stillValid(Player player) { return forge == null ? player.level().isClientSide : forge.stillValid(player); }
    public int progress() { return getData(0); }
    public int duration() { return getData(1); }
    public int workingPage() { return getData(3); }
    public int status() {
        return workingPage() == page ? getData(2) : getData(ArmorForgeBlockEntity.PAGE_STATUS_OFFSET + page);
    }
    public int page() { return page; }
    public ForgeAssembly assembly() {
        ForgeAssembly current = ForgeAssembly.identify(inventory);
        if (current != null && workingPage() != ASSEMBLY_PAGE) return current;
        int index = workingPage() == ASSEMBLY_PAGE ? getData(4)
                : ForgeAssembly.forOutput(inventory.getItem(ASSEMBLY_RESULT));
        ForgeAssembly selected = ForgeAssembly.fromIndex(index);
        return selected == null ? current : selected;
    }
    public ForgeFabrication fabrication() { return ForgeFabrication.forTemplate(inventory.getItem(PART_TEMPLATE)); }
    private boolean isWeaponAssemblySlot(int slot, ItemStack stack) {
        if (slot < ASSEMBLY_MAIN || slot > ASSEMBLY_THREAD) return false;
        return WeaponForgePart.forPart(stack) != null || ForgeAssembly.identify(inventory) instanceof WeaponForgeAssembly;
    }
    public boolean usesHeavyTemplate() {
        return ArmorTemplateItems.isHeavyTemplate(inventory.getItem(ArmorForgeSlotLayout.TEMPLATE));
    }
    public int legacyCount(int slot) {
        ItemStack template = inventory.getItem(TEMPLATE);
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values()) {
            if (!ArmorTemplateItems.matches(template, style, part)) continue;
            return switch (slot) {
                case TEMPLATE -> 1;
                case METAL -> style.metals() - (inventory.getItem(SECONDARY_METAL).isEmpty() ? 0 : style.secondaryMetals());
                case SECONDARY_METAL -> style.secondaryMetals();
                case LEATHER -> style.leathers();
                case THREAD -> style.threads();
                case SILK -> style.silks();
                default -> 0;
            };
        }
        return 0;
    }
    public long sourceCost() {
        if (page == ASSEMBLY_PAGE) {
            ForgeAssembly recipe = assembly();
            return recipe == null ? 0 : recipe.sourceCost();
        }
        if (page == PARTS_PAGE) return 0;
        ItemStack template = slots.get(ArmorForgeSlotLayout.TEMPLATE).getItem();
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values())
            if (ArmorTemplateItems.matches(template, style, part)) return ArmorForgeRules.sourceCost(style, part);
        return 0L;
    }
    @Override public boolean clickMenuButton(Player player, int action) {
        if (player.level().isClientSide || !canInteract(player) || forge == null) return false;
        if (action < ASSEMBLY_PAGE || action > LEGACY_PAGE) return false;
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
        if (index >= 0 && index < MACHINE_SLOTS) {
            Slot target = slots.get(index);
            if (!target.isActive()) return;
            ItemStack stored = target.getItem();
            if (isRawMaterial(index) && stored.getCount() > stored.getMaxStackSize()) {
                if (type == ClickType.SWAP || (type == ClickType.PICKUP && !getCarried().isEmpty()
                        && !ItemStack.isSameItemSameTags(stored, getCarried()))) return;
            }
        }
        super.clicked(index, button, type, player);
    }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.isActive() && super.canTakeItemForPickAll(stack, slot);
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!canInteract(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < ArmorForgeSlotLayout.MACHINE_SLOTS) {
            if (!moveToPlayer(stack)) return ItemStack.EMPTY;
        } else {
            if (!moveToMachine(stack)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }

    private boolean moveToPlayer(ItemStack stack) {
        boolean moved = false;
        while (!stack.isEmpty()) {
            int amount = Math.min(stack.getCount(), stack.getMaxStackSize());
            ItemStack transfer = stack.copyWithCount(amount);
            if (!moveItemStackTo(transfer, MACHINE_SLOTS, slots.size(), true)) break;
            stack.shrink(amount - transfer.getCount());
            moved = true;
        }
        return moved;
    }

    private boolean moveToMachine(ItemStack stack) {
        boolean moved = false;
        for (int index = 0; index < MACHINE_SLOTS && !stack.isEmpty(); index++) {
            Slot target = slots.get(index);
            ItemStack current = target.getItem();
            if (!target.mayPlace(stack) || (!current.isEmpty() && !ItemStack.isSameItemSameTags(stack, current))) continue;
            int limit = target.getMaxStackSize(stack);
            if (page == ASSEMBLY_PAGE) limit = ForgeAssembly.slotLimit(inventory, index, stack);
            int movedCount = Math.min(stack.getCount(), limit - current.getCount());
            if (movedCount <= 0) continue;
            target.set(stack.copyWithCount(current.getCount() + movedCount));
            stack.shrink(movedCount);
            moved = true;
        }
        return moved;
    }
}
