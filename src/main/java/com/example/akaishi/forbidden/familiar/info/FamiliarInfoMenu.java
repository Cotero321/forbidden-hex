package com.example.akaishi.forbidden.familiar.info;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookLoadout;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.familiar.FamiliarRuntimeService;
import com.example.akaishi.forbidden.familiar.FamiliarTemplateSkillService;
import com.example.akaishi.forbidden.familiar.item.FamiliarBoundGearItem;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.soul.SoulAffinity;
import dev.architectury.registry.menu.ExtendedMenuProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.function.IntSupplier;

/** Server-authoritative familiar information and mode control menu. */
public final class FamiliarInfoMenu extends AbstractContainerMenu {
    public static RegistrySupplier<MenuType<FamiliarInfoMenu>> MENU;
    public static final int EQUIPMENT_SLOT = 0;
    public static final int ACCESSORY_SLOT = 1;
    public static final int INVENTORY_START = 2;
    public static final int HOTBAR_START = INVENTORY_START + 27;
    private static final FamiliarMode[] MODES = FamiliarMode.values();
    private final DataSlot bookTraits;
    private static final SoulAffinity[] AFFINITIES = SoulAffinity.values();
    private static final FamiliarProfileStat[] PROFILE_STATS = FamiliarProfileStat.values();
    private final Level level;
    private final Player viewer;
    private final DataSlot mode;
    private final DataSlot resonance;
    private final DataSlot secondAffinity;
    private final DataSlot secondResonance;
    private final DataSlot statsReady;
    private final DataSlot bookCombatLocked;
    private final WideValue templateEnergy;
    private final WideValue templateCapacity;
    private final WideValue templateSkillAmount;
    private final DataSlot templateCooldownSeconds;
    private final DataSlot[] profileLow = new DataSlot[PROFILE_STATS.length];
    private final DataSlot[] profileHigh = new DataSlot[PROFILE_STATS.length];
    private final int familiarId;
    private final FamiliarEntity familiar;
    private final GearInventory gearInventory;

    private FamiliarInfoMenu(int id, Inventory inventory, int familiarId) {
        super(MENU.get(), id);
        this.familiarId = familiarId;
        viewer = inventory.player;
        level = viewer.level();
        familiar = level.isClientSide ? null : resolve(level, familiarId);
        gearInventory = new GearInventory(inventory);
        gearInventory.initialize();
        mode = synced(-1, () -> familiar.mode().ordinal());
        resonance = synced(0, () -> familiar.resonanceTier());
        secondAffinity = synced(-1, () -> SoulAffinity.byId(familiar.secondAffinity()).map(SoulAffinity::ordinal).orElse(-1));
        secondResonance = synced(0, () -> familiar.secondResonanceTier());
        for (FamiliarProfileStat stat : PROFILE_STATS) {
            int index = stat.ordinal();
            // Vanilla's menu data packet sends a signed short per slot.
            profileLow[index] = synced(0, () -> stat.encode(familiar) & 0xFFFF);
            profileHigh[index] = synced(0, () -> stat.encode(familiar) >> 16);
        }
        templateEnergy = syncedWide(() -> familiar.sourceEnergy());
        templateCapacity = syncedWide(() -> familiar.sourceEnergyCapacity());
        templateSkillAmount = syncedWide(() -> Float.floatToIntBits(FamiliarTemplateSkillService.skillAmount(familiar)));
        templateCooldownSeconds = synced(0, () -> (FamiliarTemplateSkillService.cooldown(familiar, viewer) + 19) / 20);
        statsReady = synced(0, () -> 1);
        bookTraits = synced(0, () -> familiar.bookTraitMask());
        bookCombatLocked = synced(0, () -> familiar.bookCombatLocked() ? 1 : 0);
        addSlot(gearSlot(viewer, FamiliarBoundGearItem.SlotType.EQUIPMENT, EQUIPMENT_SLOT, 202, 170));
        addSlot(gearSlot(viewer, FamiliarBoundGearItem.SlotType.ACCESSORY, ACCESSORY_SLOT, 202, 207));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, 9 + row * 9 + col, 12 + col * 18, 154 + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 12 + col * 18, 212));
    }

    private DataSlot synced(int initial, IntSupplier serverValue) {
        DataSlot data = level.isClientSide ? DataSlot.standalone() : new DataSlot() {
            @Override public int get() { return familiar == null ? initial : serverValue.getAsInt(); }
            @Override public void set(int ignored) {}
        };
        if (level.isClientSide) data.set(initial);
        return addDataSlot(data);
    }

    private record WideValue(DataSlot low, DataSlot high) {
        int get() { return (high.get() << 16) | (low.get() & 0xFFFF); }
    }

    private WideValue syncedWide(IntSupplier value) {
        return new WideValue(synced(0, () -> value.getAsInt() & 0xFFFF), synced(0, () -> value.getAsInt() >> 16));
    }

    public static void register() {
        FamiliarNameNetwork.register();
        FamiliarBookNetwork.register();
        MenuType<FamiliarInfoMenu> type = MenuRegistry.ofExtended((id, inv, buf) ->
                new FamiliarInfoMenu(id, inv, buf.readVarInt()));
        MENU = (RegistrySupplier<MenuType<FamiliarInfoMenu>>) (Object) RegistrarManager.get(AkaishiMod.MOD_ID)
                .get(Registries.MENU).register(new ResourceLocation(AkaishiMod.MOD_ID, "familiar_info"), () -> type);
    }

    public static void open(ServerPlayer player, FamiliarEntity familiar) {
        if (player == null || familiar == null || !familiar.isAlive() || player.level() != familiar.level()
                || !familiar.isOwnedBy(player) || player.distanceToSqr(familiar) > 64.0D) return;
        MenuRegistry.openExtendedMenu(player, new ExtendedMenuProvider() {
            @Override public Component getDisplayName() { return Component.translatable("gui.forbidden_hex.familiar_info.title"); }
            @Override public void saveExtraData(FriendlyByteBuf buffer) { buffer.writeVarInt(familiar.getId()); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player ignored) {
                return new FamiliarInfoMenu(id, inventory, familiar.getId());
            }
        });
    }

    private static FamiliarEntity resolve(Level level, int id) {
        if (level == null || id < 0) return null;
        return level.getEntity(id) instanceof FamiliarEntity entity ? entity : null;
    }

    private Slot gearSlot(Player player, FamiliarBoundGearItem.SlotType expected, int slot,
                          int x, int y) {
        return new Slot(gearInventory, slot, x, y) {
            @Override public boolean mayPlace(ItemStack stack) {
                if (!level.isClientSide && !acceptsInteraction(player)) return false;
                FamiliarBoundGearItem gear = FamiliarBoundGearItem.of(stack);
                if (gear == null || gear.slotType() != expected) return false;
                return player.level().isClientSide || gear.canBindTo(stack, familiar, player);
            }

            @Override public boolean mayPickup(Player candidate) {
                return (level.isClientSide || acceptsInteraction(candidate)) && super.mayPickup(candidate);
            }

            @Override public void set(ItemStack stack) {
                if (!level.isClientSide) {
                    if (!acceptsInteraction(player)) return;
                    if (!stack.isEmpty()) {
                        FamiliarBoundGearItem gear = FamiliarBoundGearItem.of(stack);
                        if (gear == null || gear.slotType() != expected || !gear.canBindTo(stack, familiar, player)) return;
                        gear.bindTo(stack, familiar, player);
                    }
                }
                super.set(stack);
            }
        };
    }

    private void syncGear(ServerPlayer player) {
        if (familiar == null || !familiar.isOwnedBy(player)) return;
        ItemStack equipment = gearInventory.getItem(EQUIPMENT_SLOT);
        ItemStack accessory = gearInventory.getItem(ACCESSORY_SLOT);
        familiar.setGear(FamiliarBoundGearItem.SlotType.EQUIPMENT, equipment);
        familiar.setGear(FamiliarBoundGearItem.SlotType.ACCESSORY, accessory);
    }

    private final class GearInventory extends SimpleContainer {
        private final Inventory playerInventory;
        private boolean initializing;

        private GearInventory(Inventory playerInventory) {
            super(2);
            this.playerInventory = playerInventory;
        }

        private void initialize() {
            initializing = true;
            if (familiar != null) {
                super.setItem(EQUIPMENT_SLOT, familiar.equipment());
                super.setItem(ACCESSORY_SLOT, familiar.accessory());
            }
            initializing = false;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            if (initializing || familiar == null || playerInventory.player.level().isClientSide
                    || !(playerInventory.player instanceof ServerPlayer serverPlayer)
                    || !familiar.isOwnedBy(serverPlayer)) return;
            syncGear(serverPlayer);
        }
    }

    public FamiliarEntity familiar() { return level.isClientSide ? resolve(level, familiarId) : familiar; }
    public int familiarId() { return familiarId; }
    public boolean hasMode() { return mode.get() >= 0 && mode.get() < MODES.length; }
    public FamiliarMode mode() { return hasMode() ? MODES[mode.get()] : FamiliarMode.FOLLOW; }
    public int resonanceTier() { return resonance.get(); }
    public SoulAffinity secondAffinity() {
        int index = secondAffinity.get();
        return index >= 0 && index < AFFINITIES.length ? AFFINITIES[index] : null;
    }
    public int secondResonanceTier() { return secondResonance.get(); }
    public boolean profileReady() { return statsReady.get() == 1; }
    public boolean bookCombatLocked() { return bookCombatLocked.get() != 0; }
    public boolean learned(FamiliarBookSkill skill) {
        FamiliarEntity entity = familiar();
        return entity != null && entity.bookLoadout().learned(skill);
    }

    @Nullable
    public FamiliarBookSkill equipped(int slot) {
        FamiliarEntity entity = familiar();
        return entity == null ? null : entity.bookLoadout().equipped(slot);
    }

    public int bookTraits() { return bookTraits.get(); }
    public int templateEnergy() { return templateEnergy.get(); }
    public int templateCapacity() { return templateCapacity.get(); }
    public float templateSkillAmount() { return Float.intBitsToFloat(templateSkillAmount.get()); }
    public int templateCooldownSeconds() { return templateCooldownSeconds.get(); }
    public int profileStat(FamiliarProfileStat stat) {
        int index = stat.ordinal();
        return (profileHigh[index].get() << 16) | (profileLow[index].get() & 0xFFFF);
    }

    public boolean rename(ServerPlayer player, String requestedName) {
        if (!acceptsInteraction(player) || requestedName == null || requestedName.length() > FamiliarData.MAX_NAME_LENGTH) return false;
        String name = FamiliarData.normalizeName(requestedName);
        if (!requestedName.isBlank() && name.isEmpty()) return false;
        familiar.setCustomName(name.isEmpty() ? null : Component.literal(name));
        ItemStack contract = FamiliarRuntimeService.findContractForEntity(player, familiar.getUUID());
        if (contract != null) {
            FamiliarData data = FamiliarContractItem.readData(contract);
            data.setCustomName(name);
            FamiliarContractItem.writeData(contract, data);
            player.getInventory().setChanged();
        }
        return true;
    }

    @Override public boolean stillValid(Player player) {
        if (player != viewer || player.level() != level) return false;
        if (level.isClientSide) return true;
        return familiar != null && familiar.isAlive() && familiar.isOwnedBy(player)
                && player.distanceToSqr(familiar) <= 64.0D;
    }

    private boolean acceptsInteraction(Player player) {
        return !level.isClientSide && player.containerMenu == this && stillValid(player) && !player.isSpectator();
    }

    @Override public void clicked(int slotId, int button, ClickType type, Player player) {
        if (level.isClientSide || acceptsInteraction(player)) super.clicked(slotId, button, type, player);
    }

    @Override public boolean clickMenuButton(Player player, int buttonId) {
        if (!acceptsInteraction(player) || buttonId < 0) return false;
        if (buttonId >= MODES.length) return false;
        familiar.setMode(MODES[buttonId]);
        player.displayClientMessage(Component.translatable("familiar.forbidden_hex.mode_changed",
                Component.translatable(familiar.mode().translationKey())), true);
        return true;
    }

    boolean applyBookAction(ServerPlayer player, FamiliarBookSkill skill, int slot, String recipe) {
        if (!acceptsInteraction(player) || !player.isAlive() || familiar.deathPending() || skill == null
                || !skill.supports(familiar.template(), familiar.bookTraitMask()) || familiar.bookCombatLocked()) return false;
        if (slot == -2 && skill == FamiliarBookSkill.CRAFT_SUPPLIES && (!familiar.hasEquippedSkill(skill)
                || !com.example.akaishi.forbidden.familiar.FamiliarCraftSupplies.select(player, familiar, recipe))) return false;
        if (slot == -2) return com.example.akaishi.forbidden.familiar.FamiliarBookOrders.arm(familiar, player, skill);
        FamiliarBookLoadout current = familiar.bookLoadout();
        FamiliarBookLoadout next = current.withAction(skill, slot, familiar.levelValue(), familiar.template(), familiar.bookTraitMask());
        if (next == current) return false;
        if (slot == -1 && !consumeBook(player.getInventory(), skill.item())) return false;
        familiar.setBookLoadout(next);
        return true;
    }

    private static boolean consumeBook(Inventory inventory, Item book) {
        for (ItemStack stack : inventory.items) {
            if (!stack.isEmpty() && stack.is(book)) {
                stack.shrink(1);
                inventory.setChanged();
                return true;
            }
        }
        return false;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if ((!level.isClientSide && !acceptsInteraction(player)) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack source = slot.getItem();
        ItemStack original = source.copy();
        if (index < INVENTORY_START) {
            if (!moveItemStackTo(source, INVENTORY_START, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            FamiliarBoundGearItem gear = FamiliarBoundGearItem.of(source);
            if (gear == null) return ItemStack.EMPTY;
            int destination = gear.slotType() == FamiliarBoundGearItem.SlotType.EQUIPMENT ? EQUIPMENT_SLOT : ACCESSORY_SLOT;
            Slot target = slots.get(destination);
            if (target.hasItem() || !target.mayPlace(source)) return ItemStack.EMPTY;
            ItemStack one = source.copyWithCount(1);
            target.set(one);
            source.shrink(1);
        }
        if (source.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }
}
