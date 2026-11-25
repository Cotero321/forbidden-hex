package com.example.akaishi.forbidden.familiar.refit;

import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.machine.FamiliarRefit;
import com.example.akaishi.forbidden.gui.MachineMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Each open menu owns its staging items. The block itself has no inventory. */
public final class FamiliarRefitterMenu extends MachineMenu {
    public static final int APPLY = 0;
    public static final int INSTALLED_Y = 46;
    public static final int REPLACEMENT_Y = 75;
    private static final FamiliarRefit.Status[] STATUSES = FamiliarRefit.Status.values();
    private final ContainerLevelAccess access;
    private final Player opener;
    private final SimpleContainer staged = new SimpleContainer(FamiliarRefit.SLOT_COUNT);
    private final SimpleContainerData preview = new SimpleContainerData(2);
    private boolean showDone;
    private boolean closed;

    public FamiliarRefitterMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(FamiliarRefitterContent.MENU.get(), id);
        this.access = access;
        opener = inventory.player;
        staged.addListener(container -> showDone = false);
        preview.set(0, FamiliarRefit.Status.NO_CONTRACT.ordinal());
        addSlot(new Slot(staged, FamiliarRefit.CONTRACT, 27, 59) {
            @Override public boolean mayPlace(ItemStack stack) {
                return stack.is(FamiliarContent.FAMILIAR_CONTRACT.get());
            }
            @Override public int getMaxStackSize() { return 1; }
        });
        for (int i = 0; i < FamiliarRefit.MATERIALS; i++) {
            addSlot(new Slot(staged, i + 1, materialX(i), REPLACEMENT_Y) {
                @Override public boolean mayPlace(ItemStack stack) { return FamiliarRefit.acceptsMaterial(stack); }
                @Override public int getMaxStackSize() { return 1; }
            });
        }
        addPlayerSlots(inventory, playerSlotsTop());
        addDataSlots(preview);
    }

    public static int materialX(int index) { return 96 + index * 25; }
    @Override public int playerSlotsTop() { return 148; }
    public FamiliarRefit.Status status() { return STATUSES[preview.get(0)]; }
    public int biomass() { return preview.get(1); }

    @Override public boolean stillValid(Player player) {
        return !closed && player == opener && player.isAlive() && !player.isSpectator()
                && (player.level().isClientSide || access.evaluate((level, pos) -> level == player.level()
                        && level.hasChunkAt(pos) && level.getBlockState(pos).is(FamiliarRefitterContent.BLOCK.get())
                        && pos.distToCenterSqr(player.getX(), player.getY(), player.getZ()) <= 64.0, false));
    }

    private boolean canInteract(Player player) {
        return player.containerMenu == this && stillValid(player);
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (canInteract(player)) super.clicked(slot, button, type, player);
    }

    @Override public void broadcastChanges() {
        if (opener instanceof ServerPlayer player && canInteract(player)) {
            var quote = FamiliarRefit.quote(staged, player);
            var status = showDone && quote.status() == FamiliarRefit.Status.NO_CHANGES
                    ? FamiliarRefit.Status.DONE : quote.status();
            updatePreview(status, quote.biomass());
        }
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player player, int action) {
        if (action != APPLY || !(player instanceof ServerPlayer serverPlayer) || !canInteract(player)) return false;
        var result = FamiliarRefit.apply(staged, serverPlayer);
        showDone = result.status() == FamiliarRefit.Status.DONE;
        updatePreview(result.status(), showDone ? 0 : result.biomass());
        broadcastChanges();
        return showDone;
    }

    private void updatePreview(FamiliarRefit.Status status, int biomass) {
        preview.set(0, status.ordinal());
        preview.set(1, biomass);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!canInteract(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        boolean moved;
        if (index < FamiliarRefit.SLOT_COUNT) {
            moved = moveItemStackTo(stack, FamiliarRefit.SLOT_COUNT, slots.size(), true);
        } else if (stack.is(FamiliarContent.FAMILIAR_CONTRACT.get())) {
            moved = moveItemStackTo(stack, FamiliarRefit.CONTRACT, FamiliarRefit.CONTRACT + 1, false);
        } else {
            moved = FamiliarRefit.acceptsMaterial(stack) && !hasStagedCopy(stack)
                    && moveItemStackTo(stack, 1, FamiliarRefit.SLOT_COUNT, false);
        }
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }

    private boolean hasStagedCopy(ItemStack stack) {
        // Vanilla repeats quick moves while the source stack still contains the same item.
        // Keep one Shift-click from staging the same material in all five columns.
        for (int i = 1; i < FamiliarRefit.SLOT_COUNT; i++) {
            if (ItemStack.isSameItemSameTags(stack, staged.getItem(i))) return true;
        }
        return false;
    }

    @Override public void removed(Player player) {
        if (player != opener || closed) return;
        closed = true;
        super.removed(player);
        if (!player.level().isClientSide) clearContainer(player, staged);
    }
}
