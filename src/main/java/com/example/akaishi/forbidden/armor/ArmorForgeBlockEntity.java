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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Container;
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
import net.minecraftforge.items.IItemHandler;

import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

public final class ArmorForgeBlockEntity extends BlockEntity implements WorldlyContainer, ExtendedMenuProvider {
    public static final int STATUS_IDLE = 0, STATUS_PROCESSING = 1, STATUS_OUTPUT_BLOCKED = 2,
            STATUS_INVALID_INPUT = 3, STATUS_WAITING_ENERGY = 4;
    public static final int PROCESSING_TICKS = 40;
    private static final int HAMMER_PROGRESS = 3;
    private static final int HAMMER_COOLDOWN_TICKS = 6;
    static final int PAGE_STATUS_OFFSET = 5;
    private final NonNullList<ItemStack> items = NonNullList.withSize(ArmorForgeSlotLayout.MACHINE_SLOTS, ItemStack.EMPTY);
    private int progress, duration, status = STATUS_IDLE;
    private long lastHammerStrike = Long.MIN_VALUE;
    private int pendingSlot = RESULT;
    private int nextPage = ASSEMBLY_PAGE;
    private final int[] pageStatus = new int[PAGE_COUNT];
    @Nullable private ItemStack pendingOutput;
    private static final int[] OUTPUT_SLOTS = {RESULT, ASSEMBLY_RESULT, PART_RESULT};
    private static final int[] INPUT_SLOTS = {PART_TEMPLATE, PART_MATERIAL,
            ASSEMBLY_MAIN, ASSEMBLY_MAIN_TWO, ASSEMBLY_SECONDARY, ASSEMBLY_LINING, ASSEMBLY_THREAD,
            TEMPLATE, METAL, LEATHER, THREAD, SILK, SECONDARY_METAL};
    private LazyOptional<IItemHandler> inputs = LazyOptional.of(() -> new SidedItems(INPUT_SLOTS, true));
    private LazyOptional<IItemHandler> outputs = LazyOptional.of(() -> new SidedItems(OUTPUT_SLOTS, false));
    private final ContainerData data = new ContainerData() {
        @Override public int get(int index) {
            return switch (index) {
                case 0 -> progress;
                case 1 -> duration;
                case 2 -> status;
                case 3 -> pendingOutput == null ? -1 : page(pendingSlot);
                case 4 -> pendingSlot == ASSEMBLY_RESULT ? ForgeAssembly.forOutput(pendingOutput) : -1;
                default -> pageStatus[index - PAGE_STATUS_OFFSET];
            };
        }
        @Override public void set(int index, int value) { }
        @Override public int getCount() { return PAGE_STATUS_OFFSET + PAGE_COUNT; }
    };

    public ArmorForgeBlockEntity(BlockPos pos, BlockState state) { super(ArmorForgeContent.BLOCK_ENTITY.get(), pos, state); }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
        if (!isRemoved() && capability == ForgeCapabilities.ITEM_HANDLER) {
            return (side == Direction.DOWN || side == null ? outputs : inputs).cast();
        }
        return super.getCapability(capability, side);
    }
    @Override public void invalidateCaps() {
        super.invalidateCaps();
        inputs.invalidate();
        outputs.invalidate();
    }
    @Override public void reviveCaps() {
        super.reviveCaps();
        inputs = LazyOptional.of(() -> new SidedItems(INPUT_SLOTS, true));
        outputs = LazyOptional.of(() -> new SidedItems(OUTPUT_SLOTS, false));
    }
    public ContainerData data() { return data; }
    public int progress() { return progress; }
    public int duration() { return duration; }
    public int status() { return status; }

    public static void tick(Level level, BlockPos pos, BlockState state, ArmorForgeBlockEntity forge) {
        if (!(level instanceof ServerLevel server)) return;
        if (forge.pendingOutput != null) forge.advance(1, true); else forge.tryStart(server);
        boolean working = forge.status == STATUS_PROCESSING;
        if (state.getValue(ArmorForgeBlock.WORKING) != working) level.setBlock(pos, state.setValue(ArmorForgeBlock.WORKING, working), 3);
    }

    private void tryStart(ServerLevel server) {
        Evaluation next = null;
        int nextSlot = RESULT;
        for (int offset = 0; offset < PAGE_COUNT; offset++) {
            int page = (nextPage + offset) % PAGE_COUNT;
            int outputSlot = outputForPage(page);
            Evaluation evaluation = switch (page) {
                case ASSEMBLY_PAGE -> evaluateAssembly();
                case PARTS_PAGE -> evaluateFabrication();
                default -> evaluateLegacy();
            };
            int state = STATUS_INVALID_INPUT;
            if (evaluation != null) {
                long halfUnits = evaluation.sourceCost() * 2;
                if (!canStore(outputSlot, evaluation.output())) {
                    state = STATUS_OUTPUT_BLOCKED;
                } else if (halfUnits > 0 && !SourceEnergyNetwork.request(server, worldPosition, halfUnits, true)) {
                    state = STATUS_WAITING_ENERGY;
                } else {
                    state = STATUS_IDLE;
                    if (next == null) {
                        next = evaluation;
                        nextSlot = outputSlot;
                    }
                }
            }
            pageStatus[page] = state;
        }
        status = pageStatus[LEGACY_PAGE];
        if (next == null) return;
        long halfUnits = next.sourceCost() * 2;
        if (halfUnits > 0 && !SourceEnergyNetwork.request(server, worldPosition, halfUnits, false)) {
            status = pageStatus[page(nextSlot)] = STATUS_WAITING_ENERGY;
            return;
        }
        pendingOutput = next.output();
        pendingSlot = nextSlot;
        nextPage = (page(nextSlot) + 1) % PAGE_COUNT;
        for (Input input : next.inputs()) consume(input.slot(), input.count());
        progress = 0;
        duration = PROCESSING_TICKS;
        status = STATUS_PROCESSING;
        setChanged();
    }

    public boolean strikeWithHammer(Player player, InteractionHand hand) {
        if (!(level instanceof ServerLevel server) || player.level() != level || !player.isAlive() || player.isSpectator()
                || !stillValid(player) || status != STATUS_PROCESSING || pendingOutput == null
                || !canStore(pendingSlot, pendingOutput)) return false;
        var hammer = ArmorForgeContent.FORGING_HAMMER.get();
        long now = server.getGameTime();
        if (!player.getItemInHand(hand).is(hammer) || player.getCooldowns().isOnCooldown(hammer)
                || lastHammerStrike == now) return false;
        lastHammerStrike = now;
        player.getCooldowns().addCooldown(hammer, HAMMER_COOLDOWN_TICKS);
        advance(HAMMER_PROGRESS, false);
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(server,
                com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.equipment(
                        SoundEvents.ANVIL_USE, worldPosition, 0.65F, true));
        return true;
    }

    private void advance(int amount, boolean automatic) {
        if (!canStore(pendingSlot, pendingOutput)) { status = STATUS_OUTPUT_BLOCKED; return; }
        status = STATUS_PROCESSING; progress = Math.min(duration, progress + amount);
        if (progress < duration) { setChanged(); return; }
        ItemStack existing = getItem(pendingSlot);
        if (existing.isEmpty()) items.set(pendingSlot, pendingOutput);
        else existing.grow(pendingOutput.getCount());
        if (level instanceof ServerLevel server) {
            com.example.akaishi.forbidden.forge.CodexExperienceNotes.armorCompleted(server, worldPosition, pendingSlot);
        }
        pageStatus[page(pendingSlot)] = STATUS_IDLE;
        pendingOutput = null;
        progress = duration = 0; status = STATUS_IDLE; setChanged();
        // A finishing hammer strike already plays ANVIL_USE at its caller.
        if (automatic && level instanceof ServerLevel server) {
            com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(server,
                    com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.equipment(
                            SoundEvents.ANVIL_USE, worldPosition, 0.65F, true));
        }
    }

    private boolean canStore(int slot, ItemStack output) {
        ItemStack existing = getItem(slot);
        return existing.isEmpty() || (ItemStack.isSameItemSameTags(existing, output)
                && existing.getCount() + output.getCount() <= existing.getMaxStackSize());
    }

    @Nullable private Evaluation evaluateFabrication() {
        ForgeFabrication part = ForgeFabrication.forTemplate(getItem(PART_TEMPLATE));
        if (part == null) return null;
        ItemStack result = part.craft(getItem(PART_MATERIAL));
        return result.isEmpty() ? null : new Evaluation(result, 0, new Input(PART_MATERIAL, part.inputCount()));
    }

    @Nullable private Evaluation evaluateAssembly() {
        ForgeAssembly recipe = ForgeAssembly.identify(this);
        if (recipe == null) return null;
        ItemStack result = recipe.assemble(this);
        if (result.isEmpty()) return null;
        Input[] required = recipe.requirements().stream()
                .map(part -> new Input(part.slot(), part.count())).toArray(Input[]::new);
        return new Evaluation(result, recipe.sourceCost(), required);
    }

    @Nullable private Evaluation evaluateLegacy() {
        ItemStack template = getItem(ArmorForgeSlotLayout.TEMPLATE);
        ArmorStyle style = null; ArmorPart part = null;
        for (ArmorStyle candidateStyle : ArmorStyle.values()) for (ArmorPart candidatePart : ArmorPart.values()) {
            if (ArmorTemplateItems.matches(template, candidateStyle, candidatePart)) { style = candidateStyle; part = candidatePart; }
        }
        if (style == null || part == null || isConverted(style, part)) return null;
        ItemStack metal = getItem(ArmorForgeSlotLayout.METAL), leather = getItem(ArmorForgeSlotLayout.LEATHER),
                thread = getItem(ArmorForgeSlotLayout.THREAD), silk = getItem(ArmorForgeSlotLayout.SILK);
        ItemStack secondary = style.secondaryMetals() > 0 ? getItem(ArmorForgeSlotLayout.SECONDARY_METAL) : ItemStack.EMPTY;
        int secondaryCount = secondary.isEmpty() ? 0 : style.secondaryMetals();
        int primaryCount = style.metals() - secondaryCount;
        if (!ArmorForgeRules.validMaterial(metal, ForbiddenItemTags.MATERIAL_METALS, primaryCount)
                || (secondaryCount > 0 && !ArmorForgeRules.validMaterial(secondary, ForbiddenItemTags.MATERIAL_METALS, secondaryCount))
                || !ArmorForgeRules.validMaterial(leather, ForbiddenItemTags.MATERIAL_LEATHERS, style.leathers())
                || !ArmorForgeRules.validMaterial(thread, ForbiddenItemTags.MATERIAL_THREADS, style.threads())
                || (style.silks() > 0 && !ArmorForgeRules.validMaterial(silk, ForbiddenItemTags.MATERIAL_SILKS, style.silks()))) return null;
        ItemStack output = new ItemStack(ArmorForgeContent.armor(style, part).get());
        ForgedArmorItem.writeData(output, style, part, template, metal, leather, thread, silk, secondary);
        return new Evaluation(output, ArmorForgeRules.sourceCost(style, part), new Input(TEMPLATE, 1),
                new Input(METAL, primaryCount), new Input(LEATHER, style.leathers()),
                new Input(THREAD, style.threads()), new Input(SILK, style.silks()),
                new Input(SECONDARY_METAL, secondaryCount));
    }

    public static boolean isConverted(ArmorStyle style, ArmorPart part) {
        return style == ArmorStyle.HEAVY && (part == ArmorPart.HELMET || part == ArmorPart.CHEST);
    }

    private void consume(int slot, int amount) {
        if (amount <= 0) return;
        items.get(slot).shrink(amount);
    }

    private record Input(int slot, int count) { }
    private record Evaluation(ItemStack output, long sourceCost, Input... inputs) { }

    void dropContents(ServerLevel server) {
        for (int slot = 0; slot < items.size(); slot++) {
            ItemStack stored = removeItemNoUpdate(slot);
            while (!stored.isEmpty()) {
                dropStack(server, stored.split(Math.min(stored.getCount(), stored.getMaxStackSize())));
            }
        }
        ItemStack result = pendingOutput;
        pendingOutput = null;
        progress = duration = 0;
        if (result != null) dropStack(server, result);
    }

    private void dropStack(ServerLevel server, ItemStack stack) {
        net.minecraft.world.Containers.dropItemStack(server, worldPosition.getX() + 0.5,
                worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, stack);
    }

    private final class SidedItems implements IItemHandler {
        private final int[] slots;
        private final boolean insert;

        private SidedItems(int[] slots, boolean insert) {
            this.slots = slots;
            this.insert = insert;
        }

        private int slot(int index) {
            return index >= 0 && index < slots.length ? slots[index] : -1;
        }

        @Override public int getSlots() { return slots.length; }

        @Override public ItemStack getStackInSlot(int index) {
            return isRemoved() ? ItemStack.EMPTY : getItem(slot(index)).copy();
        }

        @Override public boolean isItemValid(int index, ItemStack stack) {
            int target = slot(index);
            if (!insert || isRemoved() || target < 0 || !canPlaceItem(target, stack)) return false;
            return page(target) != LEGACY_PAGE || target == TEMPLATE || !getItem(TEMPLATE).isEmpty();
        }

        @Override public int getSlotLimit(int index) { return slot(index) < 0 ? 0 : getMaxStackSize(); }

        @Override public ItemStack insertItem(int index, ItemStack stack, boolean simulate) {
            if (stack.isEmpty() || !isItemValid(index, stack)) return stack;
            int target = slot(index);
            ItemStack current = getItem(target);
            if (!current.isEmpty() && !ItemStack.isSameItemSameTags(stack, current)) return stack;
            int limit = isRawMaterial(target) ? getMaxStackSize() : stack.getMaxStackSize();
            int amount = Math.min(stack.getCount(), limit - current.getCount());
            if (amount <= 0) return stack;
            if (!simulate) setItem(target, stack.copyWithCount(current.getCount() + amount));
            return stack.copyWithCount(stack.getCount() - amount);
        }

        @Override public ItemStack extractItem(int index, int amount, boolean simulate) {
            if (insert || isRemoved() || amount <= 0 || slot(index) < 0) return ItemStack.EMPTY;
            int target = slot(index);
            ItemStack current = getItem(target);
            if (current.isEmpty()) return ItemStack.EMPTY;
            int count = Math.min(amount, current.getMaxStackSize());
            return simulate ? current.copyWithCount(Math.min(count, current.getCount())) : removeItem(target, count);
        }
    }

    @Override public Component getDisplayName() { return Component.translatable("block.forbidden_hex.armor_forge"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) { return new ArmorForgeMenu(id, inventory, this, data); }
    @Override public void saveExtraData(FriendlyByteBuf buffer) { buffer.writeBlockPos(worldPosition); }
    @Override public int getContainerSize() { return items.size(); }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int amount) {
        if (pendingOutput != null && !isOutput(slot)) return ItemStack.EMPTY;
        ItemStack result = ContainerHelper.removeItem(items, slot, amount);
        if (!result.isEmpty()) setChanged();
        return result;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }
    @Override public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= items.size()) return;
        if (stack.isEmpty()) {
            if (pendingOutput != null && !isOutput(slot)) return;
            items.set(slot, ItemStack.EMPTY);
        } else {
            if (!canPlaceItem(slot, stack)) return;
            int limit = isRawMaterial(slot) ? getMaxStackSize() : stack.getMaxStackSize();
            items.set(slot, stack.copyWithCount(Math.min(stack.getCount(), limit)));
        }
        setChanged();
    }
    @Override public void clearContent() { items.clear(); setChanged(); }
    @Override public boolean stillValid(Player player) { return level != null && level.getBlockEntity(worldPosition) == this && player.distanceToSqr(worldPosition.getX() + .5, worldPosition.getY() + .5, worldPosition.getZ() + .5) <= 64.0D; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return pendingOutput == null && acceptsInput(this, slot, stack);
    }
    static boolean acceptsInput(Container storage, int slot, ItemStack stack) {
        if (stack.isEmpty()) return false;
        return switch (slot) {
            case ArmorForgeSlotLayout.TEMPLATE -> {
                boolean any = false;
                for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values()) {
                    any |= !isConverted(style, part) && ArmorTemplateItems.matches(stack, style, part);
                }
                yield any;
            }
            case METAL -> ArmorForgeRules.validMaterial(stack, ForbiddenItemTags.MATERIAL_METALS, 1);
            case SECONDARY_METAL -> ArmorTemplateItems.acceptsSecondaryMetal(storage.getItem(TEMPLATE))
                    && ArmorForgeRules.validMaterial(stack, ForbiddenItemTags.MATERIAL_METALS, 1);
            case LEATHER -> ArmorForgeRules.validMaterial(stack, ForbiddenItemTags.MATERIAL_LEATHERS, 1);
            case THREAD -> ArmorForgeRules.validMaterial(stack, ForbiddenItemTags.MATERIAL_THREADS, 1);
            case SILK -> ArmorForgeRules.validMaterial(stack, ForbiddenItemTags.MATERIAL_SILKS, 1);
            case ASSEMBLY_MAIN, ASSEMBLY_MAIN_TWO, ASSEMBLY_SECONDARY, ASSEMBLY_LINING, ASSEMBLY_THREAD ->
                    ForgeAssembly.slotLimit(storage, slot, stack) > 0;
            case PART_TEMPLATE -> ForgeFabrication.forTemplate(stack) != null;
            case PART_MATERIAL -> {
                ForgeFabrication part = ForgeFabrication.forTemplate(storage.getItem(PART_TEMPLATE));
                yield part != null && part.acceptsMaterial(stack);
            }
            default -> false;
        };
    }
    @Override public int[] getSlotsForFace(Direction face) {
        return (face == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS).clone();
    }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction face) {
        return face != Direction.DOWN && canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) {
        return face == Direction.DOWN && isOutput(slot);
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        ContainerHelper.saveAllItems(tag, items);
        tag.putInt("Progress", progress);
        tag.putInt("Duration", duration);
        tag.putInt("Status", status);
        tag.putInt("NextPage", nextPage);
        if (pendingOutput != null) {
            tag.put("PendingOutput", pendingOutput.save(new CompoundTag()));
            tag.putInt("PendingOutputSlot", pendingSlot);
        }
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        items.clear();
        ContainerHelper.loadAllItems(tag, items);
        ItemStack output = ItemStack.of(tag.getCompound("PendingOutput"));
        pendingOutput = output.isEmpty() ? null : output;
        int slot = tag.getInt("PendingOutputSlot");
        pendingSlot = isOutput(slot) ? slot : RESULT;
        nextPage = Math.floorMod(tag.getInt("NextPage"), PAGE_COUNT);
        duration = pendingOutput == null ? 0 : Math.max(1, Math.min(PROCESSING_TICKS, tag.getInt("Duration")));
        progress = Math.max(0, Math.min(duration, tag.getInt("Progress")));
        status = pendingOutput == null ? STATUS_IDLE : STATUS_PROCESSING;
    }
}
