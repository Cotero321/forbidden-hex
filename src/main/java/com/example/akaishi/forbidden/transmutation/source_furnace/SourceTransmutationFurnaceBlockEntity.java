package com.example.akaishi.forbidden.transmutation.source_furnace;

import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer;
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
    public static final TransmutationEnergyTiers GENERIC_COST = TransmutationEnergyTiers.LOW;
    private static final String PENDING_COST_TAG = "PendingCostHalfUnits";
    private static final int LAYOUT_VERSION = 2;
    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private int progress;
    private int duration;
    private int costHalfUnits;
    private int status = STATUS_IDLE;
    @Nullable private ItemStack pendingOutput;
    private final ContainerData data = new ContainerData() {
        @Override public int get(int index) {
            return switch (index) {
                case 0 -> progress;
                case 1 -> duration;
                case 2 -> costHalfUnits;
                case 3 -> status;
                default -> 0;
            };
        }
        @Override public void set(int index, int value) {
            switch (index) {
                case 0 -> progress = Math.max(0, value);
                case 1 -> duration = Math.max(0, value);
                case 2 -> costHalfUnits = Math.max(0, value);
                case 3 -> status = Math.max(0, Math.min(STATUS_OUTPUT_BLOCKED, value));
            }
        }
        @Override public int getCount() { return 4; }
    };

    public SourceTransmutationFurnaceBlockEntity(BlockPos pos, BlockState state) {
        super(SourceTransmutationFurnaceContent.BLOCK_ENTITY.get(), pos, state);
    }

    public ContainerData data() { return data; }
    public int progress() { return progress; }
    public int duration() { return duration; }
    public int costHalfUnits() { return costHalfUnits; }
    public int status() { return status; }

    public static void tick(Level level, BlockPos pos, BlockState state, SourceTransmutationFurnaceBlockEntity furnace) {
        if (!(level instanceof ServerLevel server)) return;
        if (furnace.pendingOutput != null || furnace.status == STATUS_PROCESSING) furnace.advance(server);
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
            duration = 0;
            costHalfUnits = 0;
            status = hasInput() ? STATUS_INVALID_INPUT : STATUS_IDLE;
            return;
        }
        costHalfUnits = match.cost().halfUnits();
        duration = match.cost().processingTicks();
        if (!outputFits(match.output())) {
            status = STATUS_OUTPUT_BLOCKED;
            return;
        }
        if (!SourceEnergyNetwork.request(server, worldPosition, costHalfUnits, true)
                || !SourceEnergyNetwork.request(server, worldPosition, costHalfUnits, false)) {
            status = STATUS_WAITING_ENERGY;
            return;
        }
        for (int slot = 0; slot < INPUT_COUNT; slot++) if (match.consume(slot)) items.get(slot).shrink(1);
        pendingOutput = match.output().copy();
        progress = 0;
        status = STATUS_PROCESSING;
        setChanged();
        ModSoundRouter.broadcast(server, WorldAndUiAudioComposer.equipment(
                AkaishiForbiddenSounds.EQUIPMENT_SOURCE_FURNACE_START.get(), worldPosition, 0.8F, false));
    }

    private void advance(ServerLevel server) {
        if (pendingOutput == null) {
            progress = 0;
            duration = 0;
            costHalfUnits = 0;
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
        com.example.akaishi.forbidden.forge.CodexExperienceNotes.materialTransmuted(server, worldPosition);
        pendingOutput = null;
        progress = 0;
        duration = 0;
        costHalfUnits = 0;
        status = STATUS_IDLE;
        setChanged();
        ModSoundRouter.broadcast(server, WorldAndUiAudioComposer.equipment(
                AkaishiForbiddenSounds.EQUIPMENT_SOURCE_FURNACE_FINISH.get(), worldPosition, 0.8F, true));
    }

    private Match matchRecipe() {
        ItemStack oldInput = items.get(INPUT);
        boolean onlyLegacyInput = !oldInput.isEmpty();
        for (int slot = 1; slot < INPUT_COUNT; slot++) onlyLegacyInput &= items.get(slot).isEmpty();
        if (onlyLegacyInput) {
            Match legacy = matchLegacy(oldInput);
            if (legacy != null) return legacy;
        }

        for (FixedRecipe recipe : fixedRecipes()) {
            Match match = fixed(recipe);
            if (match != null) return match;
        }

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
        if (found != -1 && philosopherSlot != -1) return new Match(new ItemStack(Items.RAW_GOLD), consumedOnly(found), GENERIC_COST);
        return null;
    }

    private Match fixed(FixedRecipe recipe) {
        List<ItemStack> required = recipe.inputs;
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
        return new Match(recipe.output, consume, recipe.cost);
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

    public record FixedRecipe(List<ItemStack> inputs, ItemStack output, TransmutationEnergyTiers cost) {
        private FixedRecipe(List<ItemStack> inputs, ItemStack output) {
            this(inputs, output, TransmutationEnergyTiers.MEDIUM);
        }
        @Override public List<ItemStack> inputs() { return inputs.stream().map(ItemStack::copy).toList(); }
        @Override public ItemStack output() { return output.copy(); }
    }

    public static List<FixedRecipe> fixedRecipes() {
        return FixedRecipes.ALL;
    }

    private static final class FixedRecipes {
        private static final List<FixedRecipe> ALL = List.of(
                new FixedRecipe(recipe("transmutation_core", "ash_crystal", "source_energy_crystal", "dream_crystal",
                        "alchemical_white_salt", "starlight_stone", "antimagic_crystal", "moon_salt", "red_material"),
                        itemById("forbidden_hex:forbidden_hex_philosophers_stone", 1), TransmutationEnergyTiers.HIGH),
                new FixedRecipe(materialRecipe("aurum", "sinking_lead", "fool_gold_block", "blood_iron", "star_mithril",
                        "source_superconducting_gold", "conductive_alloy", "red_material", "philosophers_stone"),
                        material("sage_alloy", 4), TransmutationEnergyTiers.HIGH),
                new FixedRecipe(materialRecipe("source_superconducting_fabric", "source_weave", "source_silk", "dream_gauze",
                        "frost_spun_silk", "flourishing_brocade", "soul_binding_band", "red_material", "philosophers_stone"),
                        material("sage_brocade", 4), TransmutationEnergyTiers.HIGH),
                new FixedRecipe(materialRecipe("glow_hide", "bone_leather", "thunder_beast_hide", "pure_dragon_hide", "dream_skin",
                        "strong_acid_soft_hide", "star_dragon_hide", "red_material", "philosophers_stone"),
                        material("sage_hide", 4), TransmutationEnergyTiers.HIGH),

                expansion("leather", BrewingFumes.GLOOM_BREATH, "shadow_beast_hide"),
                expansion("leather", BrewingFumes.THUNDER_BREATH, "thunder_beast_hide"),
                expansion("leather", BrewingFumes.PURGE_BREATH, "pure_dragon_hide"),
                expansion("leather", BrewingFumes.DAWN_BREATH, "glow_hide"),
                expansion("leather", BrewingFumes.DREAM_BREATH, "dream_skin"),
                new FixedRecipe(List.of(knownItem("leather"), knownItem("soul_bone_block")), material("bone_leather", 1)),
                new FixedRecipe(List.of(knownItem("leather"), new ItemStack(AlchemyMaterials.item("sulfurous_acid"))),
                        material("strong_acid_soft_hide", 1)),

                expansion("string", BrewingFumes.DAWN_BREATH, "holy_light_thread"),
                expansion("string", BrewingFumes.FROST_POISON_BREATH, "extreme_cold_fiber"),
                expansion("string", BrewingFumes.THUNDER_BREATH, "thunder_thread"),
                expansion("string", BrewingFumes.CORROSION_BREATH, "corrupted_thread"),
                expansion("string", BrewingFumes.VITALITY_BREATH, "active_vine_silk"),
                expansion("string", BrewingFumes.UNDERPASS_BREATH, "abyssal_soft_thread"),

                expansion("windwhisper_thread", BrewingFumes.WATER_MIRROR_BREATH, "moonlight_brocade"),
                expansion("string", BrewingFumes.SUN_BREATH, "scorching_sun_brocade"),
                expansion("windwhisper_thread", BrewingFumes.UNDERPASS_BREATH, "underworld_soul_silk"),
                expansion("windwhisper_thread", BrewingFumes.PURGE_BREATH, "antimagic_silk"),
                expansion("string", BrewingFumes.FLOURISHING_BREATH, "flourishing_brocade"),
                expansion("thunder_thread", BrewingFumes.THUNDER_BREATH, "thunderlight_luo_silk"),
                expansion("string", BrewingFumes.DREAM_BREATH, "dream_gauze"),
                expansion("extreme_cold_fiber", BrewingFumes.FROST_POISON_BREATH, "frost_spun_silk"),
                new FixedRecipe(List.of(knownItem("windwhisper_thread"), knownItem("soul_bone_block")),
                        material("soul_binding_band", 1)),
                // The registered void_obsidian item is the current powder ingredient identity.
                new FixedRecipe(List.of(knownItem("windwhisper_thread"), knownItem("void_obsidian")),
                        material("void_fine_silk", 1)),
                new FixedRecipe(List.of(knownItem("windwhisper_thread"), itemById("forbidden_hex:red_material", 1),
                        new ItemStack(Items.GHAST_TEAR)), material("source_weave", 1)));
    }

    private static FixedRecipe expansion(String baseId, ResourceLocation fumeKind, String outputId) {
        return new FixedRecipe(List.of(knownItem(baseId), BrewingFumeItem.create(fumeKind)), material(outputId, 1));
    }

    private static ItemStack knownItem(String id) {
        if (id.equals("leather")) return new ItemStack(Items.LEATHER);
        if (id.equals("string")) return new ItemStack(Items.STRING);
        if (id.equals("chimera_hide")) return new ItemStack(ChimeraDropItems.HIDE.get());
        var familiar = FamiliarMaterialItems.item(id);
        return familiar == null ? ItemStack.EMPTY : new ItemStack(familiar.get());
    }

    private static List<ItemStack> materialRecipe(String... ids) {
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

    private static List<ItemStack> recipe(String... ids) {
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

    private static ItemStack material(String id, int count) {
        var item = FamiliarMaterialItems.item(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(item.get(), count);
    }

    private static ItemStack activatedMaterial(String id, Item item, int count) {
        ItemStack stack = new ItemStack(item, count);
        stack.getOrCreateTag().putBoolean(FamiliarMaterialItems.ACTIVATED_TAG, true);
        stack.getOrCreateTag().putString(FamiliarMaterialItems.ACTIVATION_TRAIT_TAG, "activated:" + id);
        return stack;
    }

    private static ItemStack itemById(String id, int count) {
        try {
            Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(id));
            return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
        } catch (IllegalArgumentException ignored) {
            return ItemStack.EMPTY;
        }
    }

    public static ItemStack philosopherStone() {
        return itemById("forbidden_hex:forbidden_hex_philosophers_stone", 1);
    }

    public static boolean isPhilosopher(ItemStack stack) {
        ItemStack philosopher = philosopherStone();
        return !stack.isEmpty() && !philosopher.isEmpty() && stack.is(philosopher.getItem());
    }

    public static boolean isAllowedGenericInput(ItemStack stack) {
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

    @Nullable
    private Match matchLegacy(ItemStack input) {
        if (!input.hasTag() || !input.getTag().contains(OUTPUT_TAG, Tag.TAG_STRING)) return null;
        String id = input.getTag().getString(OUTPUT_TAG);
        if (id.isBlank()) return null;
        ItemStack output = itemById(id, 1);
        if (output.isEmpty()) return null;
        if (input.getTag().contains("TransmutationOutputTag", Tag.TAG_COMPOUND)) {
            output.setTag(input.getTag().getCompound("TransmutationOutputTag").copy());
        }
        TransmutationEnergyTiers cost = GENERIC_COST;
        for (FixedRecipe recipe : fixedRecipes()) {
            if (recipe.output.is(output.getItem())) {
                cost = recipe.cost;
                break;
            }
        }
        output.getOrCreateTag().putInt(ENERGY_TAG, cost.halfUnits());
        return new Match(output, consumedOnly(INPUT), cost);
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

    private record Match(ItemStack output, boolean[] consume, TransmutationEnergyTiers cost) {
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
        if (slot < 0 || slot >= SLOTS || !stack.isEmpty() && !canPlaceItem(slot, stack)) return;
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
        tag.putInt("Status", status);
        if (pendingOutput != null) {
            tag.put("PendingOutput", pendingOutput.save(new CompoundTag()));
            tag.putInt(PENDING_COST_TAG, costHalfUnits);
        }
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        items.clear();
        ContainerHelper.loadAllItems(tag, items);
        progress = Math.max(0, tag.getInt("Progress"));
        duration = Math.max(0, tag.getInt("Duration"));
        status = Math.max(0, Math.min(STATUS_OUTPUT_BLOCKED, tag.getInt("Status")));
        pendingOutput = tag.contains("PendingOutput", Tag.TAG_COMPOUND) ? ItemStack.of(tag.getCompound("PendingOutput")) : null;
        if (pendingOutput != null && pendingOutput.isEmpty()) pendingOutput = null;
        if (pendingOutput == null) {
            progress = 0;
            duration = 0;
            costHalfUnits = 0;
            status = STATUS_IDLE;
        } else {
            costHalfUnits = tag.contains(PENDING_COST_TAG, Tag.TAG_INT)
                    ? Math.max(0, tag.getInt(PENDING_COST_TAG)) : switch (tag.getInt("Tier")) {
                        case 1 -> TransmutationEnergyTiers.MEDIUM.halfUnits();
                        case 2 -> TransmutationEnergyTiers.HIGH.halfUnits();
                        default -> TransmutationEnergyTiers.LOW.halfUnits();
                    };
        }
    }
}
