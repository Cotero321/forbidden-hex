package com.example.akaishi.forbidden.transmutation.source_furnace;

import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.familiar.item.ChimeraDropItems;
import com.example.akaishi.forbidden.brewing.BrewingFumeItem;
import com.example.akaishi.forbidden.brewing.BrewingFumes;
import com.example.akaishi.forbidden.alchemy.AlchemyMaterials;
import com.example.akaishi.forbidden.item.RedMaterialItems;
import com.example.akaishi.forbidden.transmutation.TransmutationEnergyTiers;
import dev.architectury.registry.menu.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Server-authoritative source-energy processor with fixed multi-input recipes. */
public final class SourceTransmutationFurnaceBlockEntity extends BlockEntity implements WorldlyContainer, ExtendedMenuProvider {
    public static final int INPUT = 0;
    public static final int INPUT_COUNT = 9;
    public static final int OUTPUT = INPUT_COUNT;
    public static final int SLOTS = OUTPUT + 1;
    public static final int STATUS_IDLE = 0;
    public static final int STATUS_PROCESSING = 1;
    public static final int STATUS_WAITING_ENERGY = 2;
    public static final int STATUS_INVALID_INPUT = 3;
    public static final int STATUS_OUTPUT_BLOCKED = 4;
    public static final String OUTPUT_TAG = "TransmutationOutput";
    public static final String ENERGY_TAG = "TransmutationEnergy";
    private static final int LAYOUT_VERSION = 2;
    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private int progress;
    private int duration;
    private int tier;
    private int status = STATUS_IDLE;
    @Nullable private ItemStack pendingOutput;
    private final ContainerData data = new ContainerData() {
        @Override public int get(int index) {
            return switch (index) {
                case 0 -> progress;
                case 1 -> duration;
                case 2 -> tier;
                case 3 -> status;
                default -> 0;
            };
        }
        @Override public void set(int index, int value) {
            switch (index) {
                case 0 -> progress = Math.max(0, value);
                case 1 -> duration = Math.max(0, value);
                case 2 -> tier = Math.max(0, Math.min(2, value));
                case 3 -> status = Math.max(0, Math.min(STATUS_OUTPUT_BLOCKED, value));
            }
        }
        @Override public int getCount() { return 4; }
    };

    public SourceTransmutationFurnaceBlockEntity(BlockPos pos, BlockState state) {
        super(SourceTransmutationFurnaceContent.BLOCK_ENTITY.get(), pos, state);
        this.tier = state.hasProperty(SourceTransmutationFurnaceBlock.TIER) ? state.getValue(SourceTransmutationFurnaceBlock.TIER) : 0;
    }

    public ContainerData data() { return data; }
    public int progress() { return progress; }
    public int duration() { return duration; }
    public int tier() { return tier; }
    public int status() { return status; }

    public void cycleTier() {
        if (status == STATUS_PROCESSING) return;
        tier = (tier + 1) % TransmutationEnergyTiers.values().length;
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            if (state.hasProperty(SourceTransmutationFurnaceBlock.TIER)) {
                level.setBlock(worldPosition, state.setValue(SourceTransmutationFurnaceBlock.TIER, tier), 3);
            }
        }
        setChanged();
    }

    public static void tick(Level level, BlockPos pos, BlockState state, SourceTransmutationFurnaceBlockEntity furnace) {
        if (!(level instanceof ServerLevel server)) return;
        if (furnace.status == STATUS_PROCESSING) furnace.advance();
        else furnace.tryStart(server);
        boolean working = furnace.status == STATUS_PROCESSING;
        if (state.getValue(SourceTransmutationFurnaceBlock.WORKING) != working) {
            level.setBlock(pos, state.setValue(SourceTransmutationFurnaceBlock.WORKING, working), 3);
        }
    }

    private void tryStart(ServerLevel server) {
        if (pendingOutput != null || progress != 0) return;
        Match match = matchRecipe();
        if (match == null) {
            status = hasInput() ? STATUS_INVALID_INPUT : STATUS_IDLE;
            return;
        }
        if (!outputFits(match.output())) {
            status = STATUS_OUTPUT_BLOCKED;
            return;
        }
        TransmutationEnergyTiers energyTier = TransmutationEnergyTiers.values()[Math.max(0, Math.min(2, tier))];
        if (!SourceEnergyNetwork.request(server, worldPosition, energyTier.energy(), true)
                || !SourceEnergyNetwork.request(server, worldPosition, energyTier.energy(), false)) {
            status = STATUS_WAITING_ENERGY;
            return;
        }
        for (int slot = 0; slot < INPUT_COUNT; slot++) if (match.consume(slot)) items.get(slot).shrink(1);
        pendingOutput = match.output().copy();
        progress = 0;
        duration = energyTier.processingTicks();
        status = STATUS_PROCESSING;
        setChanged();
    }

    private void advance() {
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
        progress = Math.min(duration, progress + 1);
        if (progress < duration) {
            setChanged();
            return;
        }
        addOutput(pendingOutput);
        pendingOutput = null;
        progress = 0;
        duration = 0;
        status = STATUS_IDLE;
        setChanged();
    }

    private Match matchRecipe() {
        ItemStack oldInput = items.get(INPUT);
        boolean onlyLegacyInput = !oldInput.isEmpty();
        for (int slot = 1; slot < INPUT_COUNT; slot++) onlyLegacyInput &= items.get(slot).isEmpty();
        if (onlyLegacyInput) {
            ItemStack legacy = resolveOutput(oldInput);
            if (!legacy.isEmpty()) return new Match(legacy, consumedOnly(INPUT));
        }

        Match philosopher = fixed(recipe("transmutation_core", "ash_crystal", "source_energy_crystal", "dream_crystal",
                "alchemical_white_salt", "starlight_stone", "antimagic_crystal", "moon_salt", "red_material"),
                itemById("forbidden_hex:forbidden_hex_philosophers_stone", 1));
        if (philosopher != null) return philosopher;

        Match sageAlloy = fixed(materialRecipe("aurum", "sinking_lead", "fool_gold_block", "blood_iron", "star_mithril",
                "source_superconducting_gold", "conductive_alloy", "red_material", "philosophers_stone"), material("sage_alloy", 4));
        if (sageAlloy != null) return sageAlloy;
        Match sageBrocade = fixed(materialRecipe("source_superconducting_fabric", "source_weave", "source_silk", "dream_gauze",
                "frost_spun_silk", "flourishing_brocade", "soul_binding_band", "red_material", "philosophers_stone"), material("sage_brocade", 4));
        if (sageBrocade != null) return sageBrocade;
        Match sageHide = fixed(materialRecipe("glow_hide", "bone_leather", "thunder_beast_hide", "pure_dragon_hide", "dream_skin",
                "strong_acid_soft_hide", "star_dragon_hide", "red_material", "philosophers_stone"), material("sage_hide", 4));
        if (sageHide != null) return sageHide;

        Match expansion = expansionRecipe();
        if (expansion != null) return expansion;

        int found = -1;
        int philosopherSlot = -1;
        for (int slot = 0; slot < INPUT_COUNT; slot++) {
            if (items.get(slot).isEmpty()) continue;
            if (isPhilosopher(items.get(slot))) {
                if (philosopherSlot != -1) return null;
                philosopherSlot = slot;
            } else {
                if (found != -1 || !isAllowedGenericInput(items.get(slot))) return null;
                found = slot;
            }
        }
        if (found != -1 && philosopherSlot != -1) return new Match(new ItemStack(Items.RAW_GOLD), consumedOnly(found));
        return null;
    }

    private Match fixed(List<ItemStack> required, ItemStack output) {
        if (required.isEmpty()) return null;
        boolean[] used = new boolean[INPUT_COUNT];
        boolean[] consume = new boolean[INPUT_COUNT];
        for (ItemStack wanted : required) {
            int found = -1;
            for (int slot = 0; slot < INPUT_COUNT; slot++) {
                if (!used[slot] && items.get(slot).getCount() > 0 && sameIngredient(wanted, items.get(slot))) {
                    found = slot;
                    break;
                }
            }
            if (found < 0) return null;
            used[found] = true;
            consume[found] = !isPhilosopher(wanted);
        }
        for (int slot = 0; slot < INPUT_COUNT; slot++) if (!items.get(slot).isEmpty() && !used[slot]) return null;
        return new Match(output, consume);
    }

    private static boolean sameIngredient(ItemStack wanted, ItemStack actual) {
        if (!actual.is(wanted.getItem())) return false;
        if (wanted.hasTag() && wanted.getTag().contains(BrewingFumeItem.FUME_ID, Tag.TAG_STRING)) {
            return actual.hasTag()
                    && wanted.getTag().getString(BrewingFumeItem.FUME_ID)
                    .equals(actual.getTag().getString(BrewingFumeItem.FUME_ID));
        }
        // A material's active state is part of its recipe identity. The active
        // and inactive forms share one registered item, so comparing only the
        // item id would let an active input satisfy an ordinary expansion.
        if (FamiliarMaterialItems.isMaterial(wanted) || FamiliarMaterialItems.isMaterial(actual)) {
            return FamiliarMaterialItems.isActivated(wanted) == FamiliarMaterialItems.isActivated(actual);
        }
        return wanted.getTag() == null || !wanted.getTag().getBoolean(FamiliarMaterialItems.ACTIVATED_TAG)
                || FamiliarMaterialItems.isActivated(actual);
    }

    /** Lower and intermediate leather/thread/silk expansions assigned to the source furnace. */
    private Match expansionRecipe() {
        Match match;
        match = expansion("leather", BrewingFumes.GLOOM_BREATH, "shadow_beast_hide"); if (match != null) return match;
        match = expansion("leather", BrewingFumes.THUNDER_BREATH, "thunder_beast_hide"); if (match != null) return match;
        match = expansion("leather", BrewingFumes.PURGE_BREATH, "pure_dragon_hide"); if (match != null) return match;
        match = expansion("leather", BrewingFumes.DAWN_BREATH, "glow_hide"); if (match != null) return match;
        match = expansion("leather", BrewingFumes.DREAM_BREATH, "dream_skin"); if (match != null) return match;
        match = fixed(List.of(knownItem("leather"), knownItem("soul_bone_block")), material("bone_leather", 1));
        if (match != null) return match;
        match = fixed(List.of(knownItem("leather"), new ItemStack(AlchemyMaterials.item("sulfurous_acid"))), material("strong_acid_soft_hide", 1));
        if (match != null) return match;

        match = expansion("string", BrewingFumes.DAWN_BREATH, "holy_light_thread"); if (match != null) return match;
        match = expansion("string", BrewingFumes.FROST_POISON_BREATH, "extreme_cold_fiber"); if (match != null) return match;
        match = expansion("string", BrewingFumes.THUNDER_BREATH, "thunder_thread"); if (match != null) return match;
        match = expansion("string", BrewingFumes.CORROSION_BREATH, "corrupted_thread"); if (match != null) return match;
        match = expansion("string", BrewingFumes.VITALITY_BREATH, "active_vine_silk"); if (match != null) return match;
        match = expansion("string", BrewingFumes.UNDERPASS_BREATH, "abyssal_soft_thread"); if (match != null) return match;

        match = expansion("windwhisper_thread", BrewingFumes.WATER_MIRROR_BREATH, "moonlight_brocade"); if (match != null) return match;
        match = expansion("string", BrewingFumes.SUN_BREATH, "scorching_sun_brocade"); if (match != null) return match;
        match = expansion("string", BrewingFumes.UNDERPASS_BREATH, "underworld_soul_silk"); if (match != null) return match;
        match = expansion("windwhisper_thread", BrewingFumes.PURGE_BREATH, "antimagic_silk"); if (match != null) return match;
        match = expansion("string", BrewingFumes.FLOURISHING_BREATH, "flourishing_brocade"); if (match != null) return match;
        match = expansion("string", BrewingFumes.THUNDER_BREATH, "thunderlight_luo_silk"); if (match != null) return match;
        match = expansion("string", BrewingFumes.DREAM_BREATH, "dream_gauze"); if (match != null) return match;
        match = expansion("string", BrewingFumes.FROST_POISON_BREATH, "frost_spun_silk"); if (match != null) return match;

        match = fixed(List.of(knownItem("windwhisper_thread"), knownItem("soul_bone_block")),
                material("soul_binding_band", 1));
        if (match != null) return match;
        // The registered void_obsidian item is the current powder ingredient identity.
        match = fixed(List.of(knownItem("windwhisper_thread"), knownItem("void_obsidian")),
                material("void_fine_silk", 1));
        if (match != null) return match;

        match = fixed(List.of(knownItem("moonlight_brocade"), knownItem("aurum"),
                        knownItem("alchemical_white_salt")), material("source_silk", 1));
        if (match != null) return match;
        match = fixed(List.of(knownItem("source_energy_fiber"), knownItem("source_superconducting_gold"),
                        knownItem("windwhisper_thread")), material("source_superconducting_fabric", 1));
        if (match != null) return match;
        match = fixed(List.of(knownItem("star_dragon_hide"), knownItem("carbonized_flesh"),
                        knownItem("chimera_hide")), material("chimera_stitched_hide", 1));
        if (match != null) return match;
        return fixed(List.of(knownItem("windwhisper_thread"), itemById("forbidden_hex:red_material", 1),
                        new ItemStack(Items.GHAST_TEAR)), material("source_weave", 1));
    }

    private Match expansion(String baseId, ResourceLocation fumeKind, String outputId) {
        return fixed(List.of(knownItem(baseId), BrewingFumeItem.create(fumeKind)), material(outputId, 1));
    }

    private ItemStack knownItem(String id) {
        if (id.equals("leather")) return new ItemStack(Items.LEATHER);
        if (id.equals("string")) return new ItemStack(Items.STRING);
        if (id.equals("chimera_hide")) return new ItemStack(ChimeraDropItems.HIDE.get());
        var familiar = FamiliarMaterialItems.item(id);
        return familiar == null ? ItemStack.EMPTY : new ItemStack(familiar.get());
    }

    private List<ItemStack> materialRecipe(String... ids) {
        List<ItemStack> result = new ArrayList<>();
        for (String id : ids) {
            var item = FamiliarMaterialItems.item(id);
            ItemStack stack = id.equals("philosophers_stone") ? itemById("forbidden_hex:forbidden_hex_philosophers_stone", 1)
                    : item != null ? activatedMaterial(id, item.get(), 1)
                    : RedMaterialItems.item(id) == null ? ItemStack.EMPTY
                    : new ItemStack(RedMaterialItems.item(id).get());
            if (stack.isEmpty()) return List.of();
            result.add(stack);
        }
        return result;
    }

    private List<ItemStack> recipe(String... ids) {
        List<ItemStack> result = new ArrayList<>();
        for (String id : ids) {
            ItemStack stack = switch (id) {
                case "dream_crystal", "alchemical_white_salt", "antimagic_crystal" -> material(id, 1);
                case "moon_salt" -> itemById("forbidden_hex:forbidden_hex_moon_salt", 1);
                default -> RedMaterialItems.item(id) == null ? ItemStack.EMPTY : new ItemStack(RedMaterialItems.item(id).get());
            };
            if (stack.isEmpty()) return List.of();
            result.add(stack);
        }
        return result;
    }

    private ItemStack material(String id, int count) {
        var item = FamiliarMaterialItems.item(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(item.get(), count);
    }

    private ItemStack activatedMaterial(String id, Item item, int count) {
        ItemStack stack = new ItemStack(item, count);
        stack.getOrCreateTag().putBoolean(FamiliarMaterialItems.ACTIVATED_TAG, true);
        stack.getOrCreateTag().putString(FamiliarMaterialItems.ACTIVATION_TRAIT_TAG, "activated:" + id);
        return stack;
    }

    private ItemStack itemById(String id, int count) {
        try {
            Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(id));
            return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
        } catch (IllegalArgumentException ignored) {
            return ItemStack.EMPTY;
        }
    }

    private boolean isPhilosopher(ItemStack stack) {
        ItemStack philosopher = itemById("forbidden_hex:forbidden_hex_philosophers_stone", 1);
        return !stack.isEmpty() && !philosopher.isEmpty() && stack.is(philosopher.getItem());
    }

    private boolean isAllowedGenericInput(ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.RAW_GOLD) || isPhilosopher(stack)) return false;
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return !path.equals("source_transmutation_furnace") && !path.equals("armor_forge")
                && !path.startsWith("armor_template_") && !path.startsWith("familiar_template_")
                && !path.startsWith("forged_");
    }

    private boolean hasInput() {
        for (int slot = 0; slot < INPUT_COUNT; slot++) if (!items.get(slot).isEmpty()) return true;
        return false;
    }

    private static boolean[] consumedOnly(int slot) {
        boolean[] consume = new boolean[INPUT_COUNT];
        consume[slot] = true;
        return consume;
    }

    private ItemStack resolveOutput(ItemStack input) {
        if (!input.hasTag() || !input.getTag().contains(OUTPUT_TAG, Tag.TAG_STRING)) return ItemStack.EMPTY;
        String id = input.getTag().getString(OUTPUT_TAG);
        if (id.isBlank()) return ItemStack.EMPTY;
        ItemStack output = itemById(id, 1);
        if (output.isEmpty()) return ItemStack.EMPTY;
        if (input.getTag().contains("TransmutationOutputTag", Tag.TAG_COMPOUND)) {
            output.setTag(input.getTag().getCompound("TransmutationOutputTag").copy());
        }
        output.getOrCreateTag().putInt(ENERGY_TAG, TransmutationEnergyTiers.values()[tier].energy());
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

    private record Match(ItemStack output, boolean[] consume) {
        boolean consume(int slot) { return consume[slot]; }
    }

    @Override public Component getDisplayName() { return Component.translatable("block.forbidden_hex.source_transmutation_furnace"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) { return new SourceTransmutationFurnaceMenu(id, inventory, this, data); }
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
        if (slot < 0 || slot >= SLOTS || slot == OUTPUT || status == STATUS_PROCESSING) return;
        if (!canPlaceItem(slot, stack)) return;
        items.set(slot, stack.copyWithCount(Math.min(stack.getCount(), 64)));
        setChanged();
    }
    @Override public void clearContent() { items.clear(); setChanged(); }
    @Override public boolean stillValid(Player player) {
        return level != null && level.getBlockEntity(worldPosition) == this
                && player.distanceToSqr(worldPosition.getX() + .5, worldPosition.getY() + .5, worldPosition.getZ() + .5) <= 64.0D;
    }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        if (status == STATUS_PROCESSING || stack.isEmpty()) return false;
        return slot >= 0 && slot < INPUT_COUNT;
    }
    @Override public int[] getSlotsForFace(Direction face) {
        if (face == Direction.DOWN) return new int[]{OUTPUT};
        if (face == Direction.UP) return new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8};
        return new int[0];
    }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction face) {
        return face == Direction.UP && canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) { return slot == OUTPUT && face == Direction.DOWN; }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        ContainerHelper.saveAllItems(tag, items);
        tag.putInt("SlotLayoutVersion", LAYOUT_VERSION);
        tag.putInt("Progress", progress);
        tag.putInt("Duration", duration);
        tag.putInt("Tier", tier);
        tag.putInt("Status", status);
        if (pendingOutput != null) tag.put("PendingOutput", pendingOutput.save(new CompoundTag()));
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        items.clear();
        ContainerHelper.loadAllItems(tag, items);
        progress = Math.max(0, tag.getInt("Progress"));
        duration = Math.max(0, tag.getInt("Duration"));
        tier = Math.max(0, Math.min(2, tag.getInt("Tier")));
        status = Math.max(0, Math.min(STATUS_OUTPUT_BLOCKED, tag.getInt("Status")));
        pendingOutput = tag.contains("PendingOutput", Tag.TAG_COMPOUND) ? ItemStack.of(tag.getCompound("PendingOutput")) : null;
        if (pendingOutput != null && pendingOutput.isEmpty()) pendingOutput = null;
    }
}
