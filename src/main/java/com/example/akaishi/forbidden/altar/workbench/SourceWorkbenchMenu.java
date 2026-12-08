package com.example.akaishi.forbidden.altar.workbench;

import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.codex.CodexUnlocks;
import com.example.akaishi.forbidden.forge.CodexExperienceNotes;
import com.example.akaishi.forbidden.gui.MachineMenu;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class SourceWorkbenchMenu extends MachineMenu {
    public static final int INPUTS = 9, RESULT = 9, CRAFT = 0;
    public static final int MISSING = 0, LOCKED = 1, UNPOWERED = 2, FULL = 3, READY = 4, DONE = 5;
    public static final int CX = 71, CY = 74;
    private static final int[][] POSITIONS = {{0, 0}, {0,-35}, {25,-25}, {35,0}, {25,25},
            {0,35}, {-25,25}, {-35,0}, {-25,-25}};
    private final ContainerLevelAccess access;
    private final TransientCraftingContainer inputs = new TransientCraftingContainer(this, 3, 3);
    private final SimpleContainer output = new SimpleContainer(1);
    private final ContainerData data = new SimpleContainerData(3);
    private final Player operator;

    public SourceWorkbenchMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(SourceWorkbenchContent.MENU.get(), id);
        this.operator = inventory.player;
        this.access = access;
        for (int slot = 0; slot < INPUTS; slot++) {
            addSlot(new Slot(inputs, slot, CX + POSITIONS[slot][0] - 8, CY + POSITIONS[slot][1] - 8));
        }
        addSlot(new Slot(output, 0, 179, CY - 8) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        addPlayerSlots(inventory, playerSlotsTop());
        addDataSlots(data);
    }

    @Override public int playerSlotsTop() { return 157; }
    @Override public boolean stillValid(Player player) { return stillValid(access, player, SourceWorkbenchContent.BLOCK.get()); }

    public @Nullable SourceCrafting recipe() {
        ItemStack center = inputs.getItem(0);
        if (center.isEmpty()) return null;
        return operator.level().getRecipeManager().getAllRecipesFor(SourceWorkbenchContent.RECIPES.get()).stream()
                .filter(recipe -> recipe.acceptsCenter(center) && recipe.matches(inputs, operator.level()))
                .min(java.util.Comparator.comparing(SourceCrafting::getId)).orElse(null);
    }

    public int status() { return data.get(0); }
    public int cost() { return (data.get(1) & 0xffff) | data.get(2) << 16; }

    @Override public void broadcastChanges() {
        if (!operator.level().isClientSide) {
            SourceCrafting recipe = recipe();
            int cost = recipe == null ? 0 : recipe.halfUnits();
            data.set(1, cost & 0xffff);
            data.set(2, cost >>> 16);
            data.set(0, !output.getItem(0).isEmpty() ? DONE : check(recipe));
        }
        super.broadcastChanges();
    }

    private int check(@Nullable SourceCrafting recipe) {
        if (recipe == null) return MISSING;
        if (!operator.getAbilities().instabuild && recipe.knowledge() != null
                && !CodexUnlocks.hasUnlocked(operator, recipe.knowledge())) return LOCKED;
        if (!output.getItem(0).isEmpty()) return FULL;
        return access.evaluate((level, pos) -> level instanceof ServerLevel server
                && SourceEnergyNetwork.request(server, pos, recipe.halfUnits(), true), false) ? READY : UNPOWERED;
    }

    @Override public boolean clickMenuButton(Player player, int action) {
        if (action != CRAFT || player != operator || player.containerMenu != this || !player.isAlive()
                || player.isSpectator() || !stillValid(player)) return false;
        return access.evaluate((level, pos) -> {
            if (!(level instanceof ServerLevel server)) return false;
            SourceCrafting recipe = recipe();
            if (check(recipe) != READY || recipe == null) return false;
            ItemStack result = recipe.assemble(inputs, server.registryAccess());
            if (result.isEmpty()) return false;
            var remainder = recipe.getRemainingItems(inputs);
            if (!SourceEnergyNetwork.request(server, pos, recipe.halfUnits(), false)) return false;
            for (int slot = 0; slot < INPUTS; slot++) {
                inputs.removeItem(slot, 1);
                ItemStack rest = remainder.get(slot);
                if (rest.isEmpty()) continue;
                if (inputs.getItem(slot).isEmpty()) inputs.setItem(slot, rest);
                else player.getInventory().placeItemBackInInventory(rest);
            }
            output.setItem(0, result);
            CodexExperienceNotes.sourceWorkbenchCompleted(player, result);
            broadcastChanges();
            return true;
        }, false);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index <= RESULT ? moveItemStackTo(stack, RESULT + 1, slots.size(), false)
                : moveItemStackTo(stack, 0, INPUTS, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }

    @Override public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide) {
            clearContainer(player, inputs);
            clearContainer(player, output);
        }
    }
}
