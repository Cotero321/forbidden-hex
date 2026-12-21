package com.example.akaishi.forbidden.familiar.activation;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.forge.CodexExperienceNotes;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import dev.architectury.registry.menu.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Server-authoritative material activation with an explicit biomass input. */
public final class ActivationInfuserBlockEntity extends BlockEntity implements WorldlyContainer, ExtendedMenuProvider {
    public static final int MATERIAL = 0, BIOMASS = 1, OUTPUT = 2, SLOTS = 3;
    public static final int IDLE = 0, PROCESSING = 1, WAITING_ENERGY = 2, INVALID = 3, OUTPUT_BLOCKED = 4;
    public static final int PROCESSING_TICKS = 60;
    public static final long SOURCE_ENERGY_HALF_UNITS = 1000L * 2L;
    private static final String BIOMASS_ID = AkaishiMod.MOD_ID + ":biomass";
    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private int progress;
    private int duration;
    private int status = IDLE;
    private int biomassCost;
    private ItemStack pendingOutput = ItemStack.EMPTY;
    private final ContainerData data = new ContainerData() {
        @Override public int get(int index) { return switch (index) { case 0 -> progress; case 1 -> duration; case 2 -> status; case 3 -> biomassCost; default -> 0; }; }
        @Override public void set(int index, int value) { switch (index) { case 0 -> progress = Math.max(0, value); case 1 -> duration = Math.max(0, value); case 2 -> status = Math.max(0, value); case 3 -> biomassCost = Math.max(0, value); default -> { } } }
        @Override public int getCount() { return 4; }
    };

    public ActivationInfuserBlockEntity(BlockPos pos, BlockState state) { super(ActivationInfuserContent.BLOCK_ENTITY.get(), pos, state); }
    public ContainerData data() { return data; }
    public int status() { return status; }
    public int biomassCost() { return biomassCost; }

    public static void tick(Level level, BlockPos pos, BlockState state, ActivationInfuserBlockEntity infuser) {
        if (!(level instanceof ServerLevel server)) return;
        if (!infuser.pendingOutput.isEmpty() || infuser.status == PROCESSING) infuser.advance(server);
        else infuser.tryStart(server);
        boolean working = infuser.status == PROCESSING;
        if (state.getValue(ActivationInfuserBlock.WORKING) != working) level.setBlock(pos, state.setValue(ActivationInfuserBlock.WORKING, working), 3);
    }

    private void tryStart(ServerLevel server) {
        if (!pendingOutput.isEmpty() || progress != 0) return;
        ItemStack input = items.get(MATERIAL);
        int cost = FamiliarMaterialItems.activationBiomassCost(input);
        ItemStack output = FamiliarMaterialItems.activatedCopy(input);
        if (output.isEmpty() || cost <= 0) { status = INVALID; biomassCost = 0; return; }
        if (!outputFits(output)) { status = OUTPUT_BLOCKED; biomassCost = cost; return; }
        if (countBiomass() < cost) { status = INVALID; biomassCost = cost; return; }
        if (!SourceEnergyNetwork.request(server, worldPosition, SOURCE_ENERGY_HALF_UNITS, true)
                || !SourceEnergyNetwork.request(server, worldPosition, SOURCE_ENERGY_HALF_UNITS, false)) { status = WAITING_ENERGY; biomassCost = cost; return; }
        consumeBiomass(cost);
        items.get(MATERIAL).shrink(1);
        pendingOutput = output;
        biomassCost = cost;
        progress = 0;
        duration = PROCESSING_TICKS;
        status = PROCESSING;
        setChanged();
        ModSoundRouter.broadcast(server, WorldAndUiAudioComposer.equipment(
                AkaishiForbiddenSounds.EQUIPMENT_ACTIVATION_INFUSER_START.get(), worldPosition, 0.8F, false));
    }

    private void advance(ServerLevel server) {
        if (pendingOutput.isEmpty()) { status = INVALID; progress = duration = 0; return; }
        if (!outputFits(pendingOutput)) { status = OUTPUT_BLOCKED; return; }
        status = PROCESSING;
        progress = Math.min(duration, progress + 1);
        if (progress < duration) { setChanged(); return; }
        ItemStack existing = items.get(OUTPUT);
        if (existing.isEmpty()) items.set(OUTPUT, pendingOutput.copy());
        else existing.grow(pendingOutput.getCount());
        CodexExperienceNotes.activationCompleted(server, worldPosition, pendingOutput);
        pendingOutput = ItemStack.EMPTY;
        progress = duration = 0;
        status = IDLE;
        setChanged();
        ModSoundRouter.broadcast(server, WorldAndUiAudioComposer.equipment(
                AkaishiForbiddenSounds.EQUIPMENT_ACTIVATION_INFUSER_FINISH.get(), worldPosition, 0.8F, true));
    }

    private boolean outputFits(ItemStack addition) {
        ItemStack existing = items.get(OUTPUT);
        return existing.isEmpty() || ItemStack.isSameItemSameTags(existing, addition)
                && existing.getCount() + addition.getCount() <= Math.min(64, addition.getMaxStackSize());
    }
    private Item biomassItem() { return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(new ResourceLocation(BIOMASS_ID)); }
    private int countBiomass() { int total = 0; Item biomass = biomassItem(); if (biomass == Items.AIR) return 0; for (ItemStack stack : items) if (stack.is(biomass)) total += stack.getCount(); return total; }
    private void consumeBiomass(int amount) { int remaining = amount; Item biomass = biomassItem(); for (int slot = 0; slot < items.size() && remaining > 0; slot++) { ItemStack stack = items.get(slot); if (!stack.is(biomass)) continue; int take = Math.min(remaining, stack.getCount()); stack.shrink(take); remaining -= take; } }

    @Override public Component getDisplayName() { return Component.translatable("block.forbidden_hex.activation_infuser"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) { return new ActivationInfuserMenu(id, inventory, this); }
    @Override public void saveExtraData(FriendlyByteBuf buffer) { buffer.writeBlockPos(worldPosition); }
    @Override public int getContainerSize() { return SLOTS; }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return slot >= 0 && slot < SLOTS ? items.get(slot) : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int amount) { if (slot < 0 || slot >= SLOTS) return ItemStack.EMPTY; ItemStack stack = ContainerHelper.removeItem(items, slot, amount); if (!stack.isEmpty()) setChanged(); return stack; }
    @Override public ItemStack removeItemNoUpdate(int slot) { return slot >= 0 && slot < SLOTS ? ContainerHelper.takeItem(items, slot) : ItemStack.EMPTY; }
    @Override public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOTS || !stack.isEmpty() && !canPlaceItem(slot, stack)) return;
        items.set(slot, stack.copyWithCount(Math.min(stack.getCount(), 64)));
        setChanged();
    }
    @Override public void clearContent() { items.clear(); setChanged(); }
    @Override public boolean stillValid(Player player) { return level != null && level.getBlockEntity(worldPosition) == this && player.distanceToSqr(worldPosition.getX() + .5, worldPosition.getY() + .5, worldPosition.getZ() + .5) <= 64; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return status != PROCESSING && acceptsInput(slot, stack); }
    static boolean acceptsInput(int slot, ItemStack stack) {
        return !stack.isEmpty() && switch (slot) {
            case MATERIAL -> FamiliarMaterialItems.isActivatable(stack);
            case BIOMASS -> stack.is(LifeFurnaceContent.BIOMASS.get());
            default -> false;
        };
    }
    @Override public int[] getSlotsForFace(Direction face) { return face == Direction.DOWN ? new int[]{OUTPUT} : face == Direction.UP ? new int[]{MATERIAL, BIOMASS} : new int[0]; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction face) { return (face == Direction.UP) && canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) { return slot == OUTPUT && face == Direction.DOWN; }
    @Override protected void saveAdditional(CompoundTag tag) { super.saveAdditional(tag); ContainerHelper.saveAllItems(tag, items); tag.putInt("Progress", progress); tag.putInt("Duration", duration); tag.putInt("Status", status); tag.putInt("BiomassCost", biomassCost); if (!pendingOutput.isEmpty()) tag.put("PendingOutput", pendingOutput.save(new CompoundTag())); }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        items.clear();
        ContainerHelper.loadAllItems(tag, items);
        pendingOutput = tag.contains("PendingOutput", Tag.TAG_COMPOUND)
                ? ItemStack.of(tag.getCompound("PendingOutput")) : ItemStack.EMPTY;
        if (pendingOutput.isEmpty()) {
            progress = duration = biomassCost = 0;
            status = IDLE;
        } else {
            progress = Math.max(0, tag.getInt("Progress"));
            duration = Math.max(0, tag.getInt("Duration"));
            status = Math.max(0, Math.min(OUTPUT_BLOCKED, tag.getInt("Status")));
            biomassCost = Math.max(0, tag.getInt("BiomassCost"));
        }
    }
}
