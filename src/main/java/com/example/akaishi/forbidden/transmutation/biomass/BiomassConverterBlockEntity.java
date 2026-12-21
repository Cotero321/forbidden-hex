package com.example.akaishi.forbidden.transmutation.biomass;

import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer;
import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import dev.architectury.registry.menu.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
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

/** Server-authoritative 9:1 biomass compression machine. */
public final class BiomassConverterBlockEntity extends BlockEntity implements WorldlyContainer, ExtendedMenuProvider {
    public static final int INPUT = 0;
    public static final int OUTPUT = 1;
    public static final int SLOTS = 2;
    public static final int REQUIRED_INPUT = 9;
    public static final int PROCESSING_TICKS = 20;
    public static final long SOURCE_ENERGY_HALF_UNITS = 1000L;
    public static final int STATUS_IDLE = 0;
    public static final int STATUS_PROCESSING = 1;
    public static final int STATUS_WAITING_ENERGY = 2;
    public static final int STATUS_INVALID_INPUT = 3;
    public static final int STATUS_OUTPUT_BLOCKED = 4;
    private static final String PENDING_OUTPUT_TAG = "PendingOutput";
    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private int progress;
    private int duration;
    private int status = STATUS_IDLE;
    @Nullable private ItemStack pendingOutput;
    private final ContainerData data = new ContainerData() {
        @Override public int get(int index) { return switch (index) {
            case 0 -> progress;
            case 1 -> duration;
            case 2 -> status;
            default -> 0;
        }; }
        @Override public void set(int index, int value) { switch (index) {
            case 0 -> progress = Math.max(0, value);
            case 1 -> duration = Math.max(0, value);
            case 2 -> status = Math.max(0, Math.min(STATUS_OUTPUT_BLOCKED, value));
            default -> { }
        } }
        @Override public int getCount() { return 3; }
    };

    public BiomassConverterBlockEntity(BlockPos pos, BlockState state) {
        super(BiomassConverterContent.BLOCK_ENTITY.get(), pos, state);
    }

    public ContainerData data() { return data; }
    public int progress() { return progress; }
    public int duration() { return duration; }
    public int status() { return status; }

    public static void tick(Level level, BlockPos pos, BlockState state, BiomassConverterBlockEntity converter) {
        if (!(level instanceof ServerLevel server)) return;
        if (converter.pendingOutput != null) converter.advance(server);
        else converter.tryStart(server);
        boolean working = converter.status == STATUS_PROCESSING;
        if (state.getValue(BiomassConverterBlock.WORKING) != working) {
            level.setBlock(pos, state.setValue(BiomassConverterBlock.WORKING, working), 3);
        }
    }

    private void tryStart(ServerLevel server) {
        if (pendingOutput != null || progress != 0) return;
        ItemStack input = items.get(INPUT);
        if (input.isEmpty()) { status = STATUS_IDLE; return; }
        if (input.getCount() < REQUIRED_INPUT) { status = STATUS_INVALID_INPUT; return; }
        ItemStack output = resolveOutput(input);
        if (output.isEmpty()) { status = STATUS_INVALID_INPUT; return; }
        if (!outputFits(output)) { status = STATUS_OUTPUT_BLOCKED; return; }
        if (!SourceEnergyNetwork.request(server, worldPosition, SOURCE_ENERGY_HALF_UNITS, true)) {
            status = STATUS_WAITING_ENERGY;
            return;
        }
        if (!SourceEnergyNetwork.request(server, worldPosition, SOURCE_ENERGY_HALF_UNITS, false)) {
            status = STATUS_WAITING_ENERGY;
            return;
        }
        input.shrink(REQUIRED_INPUT);
        pendingOutput = output;
        progress = 0;
        duration = PROCESSING_TICKS;
        status = STATUS_PROCESSING;
        setChanged();
        ModSoundRouter.broadcast(server, WorldAndUiAudioComposer.equipment(
                AkaishiForbiddenSounds.EQUIPMENT_BIOMASS_CONVERTER_START.get(), worldPosition, 0.8F, false));
    }

    private void advance(ServerLevel server) {
        if (pendingOutput == null) {
            progress = 0;
            duration = 0;
            status = STATUS_INVALID_INPUT;
            return;
        }
        if (!outputFits(pendingOutput)) {
            status = STATUS_OUTPUT_BLOCKED;
            return;
        }
        status = STATUS_PROCESSING;
        progress = Math.min(duration, progress + 1);
        if (progress < duration) {
            setChanged();
            return;
        }
        addOutput(pendingOutput);
        com.example.akaishi.forbidden.forge.CodexExperienceNotes.biomassCompleted(server, worldPosition, false);
        pendingOutput = null;
        progress = 0;
        duration = 0;
        status = STATUS_IDLE;
        setChanged();
        ModSoundRouter.broadcast(server, WorldAndUiAudioComposer.equipment(
                AkaishiForbiddenSounds.EQUIPMENT_BIOMASS_CONVERTER_FINISH.get(), worldPosition, 0.8F, true));
    }

    public static ItemStack resolveOutput(ItemStack input) {
        ItemStack output;
        if (input.is(LifeFurnaceContent.BIOMASS.get())) {
            output = new ItemStack(LifeFurnaceContent.COMPRESSED_BIOMASS.get());
        } else if (input.is(LifeFurnaceContent.COMPRESSED_BIOMASS.get())) {
            output = new ItemStack(LifeFurnaceContent.ULTIMATE_BIOMASS.get());
        } else {
            return ItemStack.EMPTY;
        }
        if (input.hasTag() && input.getTag().contains(LifeFurnaceRules.BIOMASS_ENTITY_TYPE_TAG, Tag.TAG_STRING)) {
            String source = input.getTag().getString(LifeFurnaceRules.BIOMASS_ENTITY_TYPE_TAG);
            if (!source.isBlank()) output.getOrCreateTag().putString(LifeFurnaceRules.BIOMASS_ENTITY_TYPE_TAG, source);
        }
        return output;
    }

    private boolean outputFits(ItemStack addition) {
        ItemStack existing = items.get(OUTPUT);
        int limit = Math.min(64, addition.getMaxStackSize());
        return existing.isEmpty() || ItemStack.isSameItemSameTags(existing, addition)
                && existing.getCount() + addition.getCount() <= limit;
    }

    private void addOutput(ItemStack addition) {
        ItemStack existing = items.get(OUTPUT);
        if (existing.isEmpty()) items.set(OUTPUT, addition.copy());
        else existing.grow(addition.getCount());
    }

    @Override public Component getDisplayName() { return Component.translatable("block.forbidden_hex.biomass_converter"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new BiomassConverterMenu(id, inventory, this);
    }
    @Override public void saveExtraData(FriendlyByteBuf buffer) { buffer.writeBlockPos(worldPosition); }
    @Override public int getContainerSize() { return SLOTS; }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return slot >= 0 && slot < SLOTS ? items.get(slot) : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int amount) {
        ItemStack stack = ContainerHelper.removeItem(items, slot, amount);
        if (!stack.isEmpty()) setChanged();
        return stack;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }
    @Override public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOTS || !stack.isEmpty() && (slot == OUTPUT || status == STATUS_PROCESSING)) return;
        items.set(slot, stack.copyWithCount(Math.min(stack.getCount(), 64)));
        setChanged();
    }
    @Override public void clearContent() { items.clear(); setChanged(); }
    @Override public boolean stillValid(Player player) {
        return level != null && level.getBlockEntity(worldPosition) == this
                && player.distanceToSqr(worldPosition.getX() + .5, worldPosition.getY() + .5, worldPosition.getZ() + .5) <= 64.0D;
    }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == INPUT && status != STATUS_PROCESSING && acceptsInput(stack);
    }
    static boolean acceptsInput(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(LifeFurnaceContent.BIOMASS.get())
                || stack.is(LifeFurnaceContent.COMPRESSED_BIOMASS.get()));
    }
    @Override public int[] getSlotsForFace(Direction face) { return face == Direction.DOWN ? new int[]{OUTPUT} : face == Direction.UP ? new int[]{INPUT} : new int[0]; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction face) {
        return slot == INPUT && face == Direction.UP && canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) { return slot == OUTPUT && face == Direction.DOWN; }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        ContainerHelper.saveAllItems(tag, items);
        tag.putInt("Progress", progress);
        tag.putInt("Duration", duration);
        tag.putInt("Status", status);
        if (pendingOutput != null) tag.put(PENDING_OUTPUT_TAG, pendingOutput.save(new CompoundTag()));
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        items.clear();
        ContainerHelper.loadAllItems(tag, items);
        progress = Math.max(0, tag.getInt("Progress"));
        duration = Math.max(0, tag.getInt("Duration"));
        status = Math.max(0, Math.min(STATUS_OUTPUT_BLOCKED, tag.getInt("Status")));
        pendingOutput = tag.contains(PENDING_OUTPUT_TAG, Tag.TAG_COMPOUND)
                ? ItemStack.of(tag.getCompound(PENDING_OUTPUT_TAG)) : null;
        if (pendingOutput != null && pendingOutput.isEmpty()) pendingOutput = null;
        if (pendingOutput == null) {
            progress = 0;
            duration = 0;
            status = STATUS_IDLE;
        }
    }
}
