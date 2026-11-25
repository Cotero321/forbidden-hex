package com.example.akaishi.forbidden.brewing;

import com.example.akaishi.forbidden.gui.RitualMenuLayout;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Ritual layout (2026-11-25 v3.5): ingredient over fuel on the left, result and fume on the right with the bottle under
 * the fume. Slot order is unchanged (machine 0-4, player storage 5-31, hotbar 32-40); only coordinates moved.
 */
public final class WitchOvenMenu extends AbstractContainerMenu implements RitualMenuLayout {
    public static final int TOP = 120;
    private final Container oven;
    private final ContainerData data;

    public WitchOvenMenu(int id, Inventory playerInventory, Container oven, ContainerData data) {
        super(BrewingMenus.OVEN.get(), id);
        checkContainerSize(oven, WitchOvenBlockEntity.SLOTS);
        checkContainerDataCount(data, 10);
        this.oven = oven;
        this.data = data;
        addSlot(new Slot(oven, 0, 49, 36) {
            @Override public boolean mayPlace(ItemStack stack) {
                return playerInventory.player.level().getRecipeManager().getAllRecipesFor(BrewingRecipes.OVEN.get())
                        .stream().anyMatch(recipe -> recipe.input().test(stack));
            }
        });
        addSlot(new Slot(oven, 1, 49, 70) {
            @Override public boolean mayPlace(ItemStack stack) { return WitchOvenBlockEntity.fuelTime(stack) > 0; }
        });
        addSlot(new Slot(oven, 2, 161, 36) { @Override public boolean mayPlace(ItemStack stack) { return false; } });
        addSlot(new Slot(oven, 3, 191, 36) { @Override public boolean mayPlace(ItemStack stack) { return false; } });
        addSlot(new Slot(oven, 4, 191, 70) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(Items.GLASS_BOTTLE); }
        });
        for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) {
            addSlot(new Slot(playerInventory, 9 + row * 9 + column, RitualMenuLayout.playerColumnX(column),
                    RitualMenuLayout.playerRowY(TOP, row)));
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(playerInventory, column, RitualMenuLayout.playerColumnX(column), RitualMenuLayout.hotbarY(TOP)));
        }
        addDataSlots(data);
    }
    public static WitchOvenMenu empty(int id, Inventory inventory) { return new WitchOvenMenu(id, inventory, new SimpleContainer(5), new SimpleContainerData(10)); }
    @Override public int playerSlotsTop() { return TOP; }
    private int time(int index) { return (data.get(index * 2) & 0xFFFF) | ((data.get(index * 2 + 1) & 0xFFFF) << 16); }
    public int burn() { return time(0); }
    public int burnTotal() { return time(1); }
    public int progress() { return time(2); }
    public int total() { return time(3); }
    public int queues() { return Math.max(1, data.get(8)); }
    public double fumeChancePercent() { return data.get(9) / 100.0; }
    @Override public boolean stillValid(Player player) { return oven.stillValid(player); }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < WitchOvenBlockEntity.SLOTS) {
            if (!moveItemStackTo(stack, WitchOvenBlockEntity.SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else if (slots.get(WitchOvenBlockEntity.INPUT).mayPlace(stack)) {
            if (!moveItemStackTo(stack, WitchOvenBlockEntity.INPUT, WitchOvenBlockEntity.INPUT + 1, false)) return ItemStack.EMPTY;
        } else if (slots.get(WitchOvenBlockEntity.FUEL).mayPlace(stack)) {
            if (!moveItemStackTo(stack, WitchOvenBlockEntity.FUEL, WitchOvenBlockEntity.FUEL + 1, false)) return ItemStack.EMPTY;
        } else if (slots.get(WitchOvenBlockEntity.BOTTLE).mayPlace(stack)) {
            if (!moveItemStackTo(stack, WitchOvenBlockEntity.BOTTLE, WitchOvenBlockEntity.BOTTLE + 1, false)) return ItemStack.EMPTY;
        } else if (index < 32) {
            if (!moveItemStackTo(stack, 32, 41, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, WitchOvenBlockEntity.SLOTS, 32, false)) return ItemStack.EMPTY;
        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
