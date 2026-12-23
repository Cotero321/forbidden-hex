package com.example.akaishi.forbidden.familiar.chimera;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.familiar.ChimeraCoreData;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.FamiliarRuntimeService;
import com.example.akaishi.forbidden.familiar.core.FamiliarContractState;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import com.example.akaishi.forbidden.soul.SoulAffinity;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.soul.SoulCrystalData;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer;
import dev.architectury.registry.menu.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import javax.annotation.Nullable;

/** Server-authoritative contract evolution. Values marked trial remain easy to tune. */
public final class ChimeraFurnaceBlockEntity extends BlockEntity implements WorldlyContainer, ExtendedMenuProvider {
    public static final int CONTRACT = 0, CORE = 1, CRYSTAL = 2, RESULT = 3, SLOT_COUNT = 4;
    public static final int REROLL = 0, DIRECTED = 1;
    public static final int REROLL_BIOMASS = 16, DIRECTED_BIOMASS = 32;
    public static final long SOURCE_ENERGY_HALF_UNITS = 4000L * 2L; // trial value, matching the familiar workbench
    private static final String BIOMASS_ID = AkaishiMod.MOD_ID + ":biomass";
    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
    private int status;
    private final ContainerData data = new ContainerData() {
        @Override public int get(int index) { return index == 0 ? status : 0; }
        @Override public void set(int index, int value) { if (index == 0) status = value; }
        @Override public int getCount() { return 1; }
    };

    public ChimeraFurnaceBlockEntity(BlockPos pos, BlockState state) { super(ChimeraFurnaceContent.BLOCK_ENTITY.get(), pos, state); }
    public ContainerData data() { return data; }
    public int status() { return status; }

    /** Called by the server menu button; no client-supplied result data is trusted. */
    public boolean process(Player player, int mode) {
        if (level == null || level.isClientSide || !(level instanceof ServerLevel server) || mode < REROLL || mode > DIRECTED) return false;
        if (!player.isAlive() || player.isSpectator() || !stillValid(player)
                || !(player.containerMenu instanceof ChimeraFurnaceMenu menu) || !menu.isFor(this)) return false;
        ItemStack contract = getItem(CONTRACT), coreStack = getItem(CORE), crystal = getItem(CRYSTAL);
        FamiliarRuntimeService.reconcileContract(contract, level);
        if (!contract.is(FamiliarContent.FAMILIAR_CONTRACT.get()) || contract.getCount() != 1
                || !FamiliarContractItem.canUse(contract, player)
                || FamiliarContractItem.readData(contract).contractState() != FamiliarContractState.STORED
                || !coreStack.is(FamiliarContent.CHIMERA_CORE.get()) || coreStack.getCount() != 1
                || !getItem(RESULT).isEmpty()) return fail(1);
        FamiliarData data = FamiliarContractItem.readData(contract);
        SoulAffinity main = SoulAffinity.byId(data.affinity()).orElse(null);
        if (main == null) return fail(1);
        ChimeraCoreData.Data core = ChimeraCoreData.read(coreStack);
        if (core == null) return fail(2);
        // Already evolved contracts retain their own requirement and rolls during directed processing.
        String requirement = data.chimeraRequirement().isBlank() ? core.requirement() : data.chimeraRequirement();
        if (mode == DIRECTED && !ChimeraCoreData.satisfies(data.template(), requirement)) return fail(2);
        SoulAffinity secondary;
        int secondaryTier;
        if (mode == DIRECTED) {
            if (!crystal.is(SoulContent.SOUL_CRYSTAL.get()) || crystal.getCount() != 1) return fail(1);
            SoulCrystalData.Data soul = SoulCrystalData.read(crystal.getOrCreateTag());
            secondary = soul.affinity();
            if (soul.neutralized() || secondary == null || secondary == main || secondary.isVirtue() != main.isVirtue()) return fail(3);
            secondaryTier = Math.min(3, soul.resonanceTier() + 1);
        } else {
            if (!crystal.isEmpty()) return fail(1);
            secondary = null; // rolled only after costs have been checked and paid
            secondaryTier = 1;
        }
        int biomassCost = mode == DIRECTED ? DIRECTED_BIOMASS : REROLL_BIOMASS;
        if (!hasBiomass(player, biomassCost)) return fail(4);
        if (!SourceEnergyNetwork.request(server, worldPosition, SOURCE_ENERGY_HALF_UNITS, true)) return fail(5);
        if (!SourceEnergyNetwork.request(server, worldPosition, SOURCE_ENERGY_HALF_UNITS, false)) return fail(5);

        if (mode == REROLL) {
            core = ChimeraCoreData.randomForContract(server.getRandom(), data.template(), main);
            secondary = core.affinity();
        }

        FamiliarData resultData = data.copy();
        if (mode == REROLL || data.chimeraRequirement().isBlank()) {
            resultData.setChimeraRequirement(core.requirement());
            resultData.setChimeraStatModifiers(core.modifiers());
        }
        if (resultData.owner() == null) resultData.setOwner(player.getUUID());
        resultData.setSecondAffinity(secondary.id());
        resultData.setSecondResonanceTier(secondaryTier);
        ItemStack result = contract.copy();
        FamiliarContractItem.writeData(result, resultData);
        consumeBiomass(player, biomassCost);
        items.set(CONTRACT, ItemStack.EMPTY);
        items.set(CORE, ItemStack.EMPTY);
        if (mode == DIRECTED) items.set(CRYSTAL, ItemStack.EMPTY);
        items.set(RESULT, result);
        status = 0;
        setChanged();
        ModSoundRouter.broadcast(server, WorldAndUiAudioComposer.equipment(
                AkaishiForbiddenSounds.EQUIPMENT_CHIMERA_FURNACE_PROCESS.get(), worldPosition, 0.82F, true));
        return true;
    }

    private boolean fail(int reason) {
        status = reason;
        setChanged();
        if (level instanceof ServerLevel server) {
            ModSoundRouter.broadcast(server, WorldAndUiAudioComposer.blockInteraction(
                    AkaishiForbiddenSounds.EQUIPMENT_CHIMERA_FURNACE_FAIL.get(), worldPosition, 0.65F, 1.0F));
        }
        return false;
    }
    /** A failure reason only describes the inputs and mode it was computed for; any change makes it stale. */
    public void clearStatus() { if (status != 0) { status = 0; setChanged(); } }
    private static Item biomassItem() { return BuiltInRegistries.ITEM.get(new ResourceLocation(BIOMASS_ID)); }
    private static boolean hasBiomass(Player player, int amount) {
        int total = 0; Item biomass = biomassItem(); if (biomass == Items.AIR) return false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) { ItemStack stack = player.getInventory().getItem(i); if (stack.is(biomass)) total += stack.getCount(); if (total >= amount) return true; }
        return false;
    }
    private static void consumeBiomass(Player player, int amount) {
        Item biomass = biomassItem(); int remaining = amount;
        for (int i = 0; i < player.getInventory().getContainerSize() && remaining > 0; i++) { ItemStack stack = player.getInventory().getItem(i); if (!stack.is(biomass)) continue; int take = Math.min(remaining, stack.getCount()); stack.shrink(take); remaining -= take; }
    }
    @Override public Component getDisplayName() { return Component.translatable("block.forbidden_hex.chimera_furnace"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) { return new ChimeraFurnaceMenu(id, inventory, this); }
    @Override public void saveExtraData(FriendlyByteBuf buf) { buf.writeBlockPos(worldPosition); }
    @Override public int getContainerSize() { return SLOT_COUNT; }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return slot >= 0 && slot < SLOT_COUNT ? items.get(slot) : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int amount) { if (slot < 0 || slot >= SLOT_COUNT) return ItemStack.EMPTY; ItemStack stack = ContainerHelper.removeItem(items, slot, amount); if (!stack.isEmpty()) { clearStatus(); setChanged(); } return stack; }
    @Override public ItemStack removeItemNoUpdate(int slot) { return slot >= 0 && slot < SLOT_COUNT ? ContainerHelper.takeItem(items, slot) : ItemStack.EMPTY; }
    @Override public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOT_COUNT) return;
        if (!stack.isEmpty() && !canPlaceItem(slot, stack)) return;
        items.set(slot, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
        clearStatus();
        setChanged();
    }
    @Override public void clearContent() { items.clear(); setChanged(); }
    @Override public boolean stillValid(Player player) { return level != null && level.getBlockEntity(worldPosition) == this && player.distanceToSqr(worldPosition.getX()+.5,worldPosition.getY()+.5,worldPosition.getZ()+.5) <= 64; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return acceptsInput(slot, stack);
    }
    static boolean acceptsInput(int slot, ItemStack stack) {
        if (stack.isEmpty() || slot < 0 || slot >= RESULT) return false;
        return switch (slot) {
            case CONTRACT -> stack.is(FamiliarContent.FAMILIAR_CONTRACT.get()) && FamiliarContractItem.readData(stack).contractState() == FamiliarContractState.STORED;
            case CORE -> stack.is(FamiliarContent.CHIMERA_CORE.get()) && ChimeraCoreData.read(stack) != null;
            case CRYSTAL -> stack.is(SoulContent.SOUL_CRYSTAL.get());
            default -> false;
        };
    }
    @Override public int[] getSlotsForFace(Direction face) { return face == Direction.DOWN ? new int[]{RESULT} : new int[]{CONTRACT, CORE, CRYSTAL}; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction face) { return slot != RESULT && canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) { return slot == RESULT; }
    /** The fail code is a verdict on one click, not machine state: it is never saved, and a legacy "Status" tag is ignored. */
    @Override protected void saveAdditional(CompoundTag tag) { super.saveAdditional(tag); ContainerHelper.saveAllItems(tag, items); }
    @Override public void load(CompoundTag tag) { super.load(tag); items.clear(); ContainerHelper.loadAllItems(tag, items); status = 0; }
}
