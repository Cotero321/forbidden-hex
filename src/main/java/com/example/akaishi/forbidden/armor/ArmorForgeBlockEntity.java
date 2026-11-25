package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import dev.architectury.registry.menu.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.wrapper.InvWrapper;

public final class ArmorForgeBlockEntity extends BlockEntity implements WorldlyContainer, ExtendedMenuProvider {
    public static final int STATUS_IDLE = 0, STATUS_PROCESSING = 1, STATUS_OUTPUT_BLOCKED = 2,
            STATUS_INVALID_INPUT = 3, STATUS_WAITING_ENERGY = 4;
    public static final int PROCESSING_TICKS = 40;
    private final NonNullList<ItemStack> items = NonNullList.withSize(ArmorForgeSlotLayout.MACHINE_SLOTS, ItemStack.EMPTY);
    private int progress, duration, status = STATUS_IDLE;
    @Nullable private ItemStack pendingOutput;
    private final LazyOptional<net.minecraftforge.items.IItemHandler> itemHandler =
            LazyOptional.of(() -> new InvWrapper(this));
    private final ContainerData data = new ContainerData() {
        @Override public int get(int index) { return switch (index) { case 0 -> progress; case 1 -> duration; case 2 -> status; default -> 0; }; }
        @Override public void set(int index, int value) { switch (index) { case 0 -> progress = Math.max(0, value); case 1 -> duration = Math.max(0, value); case 2 -> status = Math.max(0, Math.min(STATUS_WAITING_ENERGY, value)); default -> { } } }
        @Override public int getCount() { return 3; }
    };

    public ArmorForgeBlockEntity(BlockPos pos, BlockState state) { super(ArmorForgeContent.BLOCK_ENTITY.get(), pos, state); }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
        if (!isRemoved() && capability == ForgeCapabilities.ITEM_HANDLER) return itemHandler.cast();
        return super.getCapability(capability, side);
    }
    @Override public void setRemoved() {
        itemHandler.invalidate();
        super.setRemoved();
    }
    public ContainerData data() { return data; }
    public int progress() { return progress; }
    public int duration() { return duration; }
    public int status() { return status; }

    public static void tick(Level level, BlockPos pos, BlockState state, ArmorForgeBlockEntity forge) {
        if (!(level instanceof ServerLevel server)) return;
        if (forge.pendingOutput != null) forge.advance(server); else forge.tryStart(server);
        boolean working = forge.status == STATUS_PROCESSING;
        if (state.getValue(ArmorForgeBlock.WORKING) != working) level.setBlock(pos, state.setValue(ArmorForgeBlock.WORKING, working), 3);
    }

    private void tryStart(ServerLevel server) {
        if (pendingOutput != null || progress != 0) return;
        if (!getItem(ArmorForgeSlotLayout.RESULT).isEmpty()) { status = STATUS_OUTPUT_BLOCKED; return; }
        Evaluation evaluation = evaluate();
        if (evaluation == null) { status = STATUS_INVALID_INPUT; return; }
        long halfUnits = evaluation.sourceCost() * 2L;
        if (!SourceEnergyNetwork.request(server, worldPosition, halfUnits, true)) { status = STATUS_WAITING_ENERGY; return; }
        if (!SourceEnergyNetwork.request(server, worldPosition, halfUnits, false)) { status = STATUS_WAITING_ENERGY; return; }
        pendingOutput = evaluation.output();
        consume(ArmorForgeSlotLayout.TEMPLATE, evaluation.templateCount());
        consume(ArmorForgeSlotLayout.METAL, evaluation.metalCount());
        consume(ArmorForgeSlotLayout.LEATHER, evaluation.leatherCount());
        consume(ArmorForgeSlotLayout.THREAD, evaluation.threadCount());
        consume(ArmorForgeSlotLayout.SILK, evaluation.silkCount());
        progress = 0; duration = PROCESSING_TICKS; status = STATUS_PROCESSING; setChanged();
    }

    private void advance(ServerLevel server) {
        if (pendingOutput == null) { status = STATUS_INVALID_INPUT; progress = duration = 0; return; }
        if (!getItem(ArmorForgeSlotLayout.RESULT).isEmpty()) { status = STATUS_OUTPUT_BLOCKED; return; }
        status = STATUS_PROCESSING; progress = Math.min(duration, progress + 1);
        if (progress < duration) { setChanged(); return; }
        items.set(ArmorForgeSlotLayout.RESULT, pendingOutput); pendingOutput = null;
        progress = duration = 0; status = STATUS_IDLE; setChanged();
    }

    @Nullable private Evaluation evaluate() {
        ItemStack template = getItem(ArmorForgeSlotLayout.TEMPLATE);
        ArmorStyle style = null; ArmorPart part = null;
        for (ArmorStyle candidateStyle : ArmorStyle.values()) for (ArmorPart candidatePart : ArmorPart.values()) {
            if (ArmorTemplateItems.matches(template, candidateStyle, candidatePart)) { style = candidateStyle; part = candidatePart; }
        }
        if (style == null || part == null) return null;
        ItemStack metal = getItem(ArmorForgeSlotLayout.METAL), leather = getItem(ArmorForgeSlotLayout.LEATHER),
                thread = getItem(ArmorForgeSlotLayout.THREAD), silk = getItem(ArmorForgeSlotLayout.SILK);
        if (!ArmorForgeRules.validMaterial(metal, ForbiddenItemTags.MATERIAL_METALS, style.metals())
                || !ArmorForgeRules.validMaterial(leather, ForbiddenItemTags.MATERIAL_LEATHERS, style.leathers())
                || !ArmorForgeRules.validMaterial(thread, ForbiddenItemTags.MATERIAL_THREADS, style.threads())
                || (style.silks() > 0 && !ArmorForgeRules.validMaterial(silk, ForbiddenItemTags.MATERIAL_SILKS, style.silks()))) return null;
        RegistryLookup lookup = new RegistryLookup();
        ItemStack output = new ItemStack(ArmorForgeContent.armor(style, part).get());
        ForgedArmorItem.writeData(output, style, part, template, metal, leather, thread, silk);
        return new Evaluation(output, ArmorForgeRules.sourceCost(style, part), 1,
                style.metals(), style.leathers(), style.threads(), style.silks());
    }

    private void consume(int slot, int amount) {
        if (amount <= 0) return;
        items.get(slot).shrink(amount);
    }

    private record Evaluation(ItemStack output, long sourceCost, int templateCount,
                              int metalCount, int leatherCount, int threadCount, int silkCount) { }
    private static final class RegistryLookup { }

    @Override public Component getDisplayName() { return Component.translatable("block.forbidden_hex.armor_forge"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) { return new ArmorForgeMenu(id, inventory, this, data); }
    @Override public void saveExtraData(FriendlyByteBuf buffer) { buffer.writeBlockPos(worldPosition); }
    @Override public int getContainerSize() { return items.size(); }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int amount) { if (status == STATUS_PROCESSING && slot < ArmorForgeSlotLayout.RESULT) return ItemStack.EMPTY; ItemStack result = ContainerHelper.removeItem(items, slot, amount); if (!result.isEmpty()) setChanged(); return result; }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }
    @Override public void setItem(int slot, ItemStack stack) { if (slot < 0 || slot >= items.size() || slot == ArmorForgeSlotLayout.RESULT || status == STATUS_PROCESSING || !canPlaceItem(slot, stack)) return; items.set(slot, stack.copyWithCount(Math.min(stack.getCount(), 64))); setChanged(); }
    @Override public void clearContent() { items.clear(); setChanged(); }
    @Override public boolean stillValid(Player player) { return level != null && level.getBlockEntity(worldPosition) == this && player.distanceToSqr(worldPosition.getX() + .5, worldPosition.getY() + .5, worldPosition.getZ() + .5) <= 64.0D; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return status != STATUS_PROCESSING && acceptsInput(slot, stack);
    }
    static boolean acceptsInput(int slot, ItemStack stack) {
        if (stack.isEmpty()) return false;
        return switch (slot) {
            case ArmorForgeSlotLayout.TEMPLATE -> {
                boolean any = false; for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values()) any |= ArmorTemplateItems.matches(stack, style, part); yield any;
            }
            case ArmorForgeSlotLayout.METAL -> stack.is(ForbiddenItemTags.MATERIAL_METALS)
                    && !stack.is(ForbiddenItemTags.MATERIAL_ACTIVATED);
            case ArmorForgeSlotLayout.LEATHER -> stack.is(ForbiddenItemTags.MATERIAL_LEATHERS)
                    && !stack.is(ForbiddenItemTags.MATERIAL_ACTIVATED);
            case ArmorForgeSlotLayout.THREAD -> stack.is(ForbiddenItemTags.MATERIAL_THREADS)
                    && !stack.is(ForbiddenItemTags.MATERIAL_ACTIVATED);
            case ArmorForgeSlotLayout.SILK -> stack.is(ForbiddenItemTags.MATERIAL_SILKS)
                    && !stack.is(ForbiddenItemTags.MATERIAL_ACTIVATED);
            default -> false;
        };
    }
    @Override public int[] getSlotsForFace(Direction face) { return face == Direction.DOWN ? new int[]{ArmorForgeSlotLayout.RESULT} : new int[]{0, 1, 2, 3, 4}; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction face) { return slot != ArmorForgeSlotLayout.RESULT && canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) { return slot == ArmorForgeSlotLayout.RESULT; }
    @Override protected void saveAdditional(CompoundTag tag) { super.saveAdditional(tag); ContainerHelper.saveAllItems(tag, items); tag.putInt("Progress", progress); tag.putInt("Duration", duration); tag.putInt("Status", status); if (pendingOutput != null) tag.put("PendingOutput", pendingOutput.save(new CompoundTag())); }
    @Override public void load(CompoundTag tag) { super.load(tag); items.clear(); ContainerHelper.loadAllItems(tag, items); progress = Math.max(0, tag.getInt("Progress")); duration = Math.max(0, tag.getInt("Duration")); status = Math.max(0, Math.min(STATUS_WAITING_ENERGY, tag.getInt("Status"))); pendingOutput = tag.contains("PendingOutput", CompoundTag.TAG_COMPOUND) ? ItemStack.of(tag.getCompound("PendingOutput")) : null; if (pendingOutput != null && pendingOutput.isEmpty()) pendingOutput = null; }
}
