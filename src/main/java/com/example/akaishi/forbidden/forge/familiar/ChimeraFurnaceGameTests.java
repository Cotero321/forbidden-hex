package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.altar.*;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.ChimeraCoreData;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.chimera.*;
import com.example.akaishi.forbidden.familiar.core.*;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import com.example.akaishi.forbidden.soul.*;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ChimeraFurnaceGameTests {
    private static final BlockPos MACHINE = new BlockPos(7, 3, 7);
    private static final double[] ROLLS = {.10, .05, -.10, .15, -.05, .02};

    private ChimeraFurnaceGameTests() { }

    private static final class Fixture implements AutoCloseable {
        final GameTestHelper helper;
        final ServerPlayer player;
        final ChimeraFurnaceBlockEntity furnace;
        final ChimeraFurnaceMenu menu;
        SourceAltarBlockEntity altar;

        Fixture(GameTestHelper helper) { this(helper, MACHINE); }
        Fixture(GameTestHelper helper, BlockPos machine) {
            this.helper = helper;
            helper.setBlock(machine, ChimeraFurnaceContent.BLOCK.get());
            furnace = (ChimeraFurnaceBlockEntity) helper.getBlockEntity(machine);
            player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "chimera-test"));
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.setPos(Vec3.atCenterOf(helper.absolutePos(machine)));
            helper.getLevel().players().add(player);
            menu = (ChimeraFurnaceMenu) furnace.createMenu(1, player.getInventory(), player);
            player.containerMenu = menu;
            reset();
        }

        FamiliarData original() {
            FamiliarData data = new FamiliarData();
            data.setOwner(player.getUUID());
            data.setTemplate(FamiliarTemplateId.WOLF);
            data.setAffinity(SoulAffinity.PRIDE.id());
            data.setResonanceTier(3);
            data.setLevel(2);
            data.setExperience(123L);
            data.setMood(63);
            data.setHunger(73);
            data.setHealth(12);
            data.setMaterials(List.of("starfallen_iron", "hardened_leather"));
            data.setMaterialBiomassCost(24);
            data.setEquipment(new ItemStack(Items.IRON_SWORD));
            data.setSourceEnergy(12);
            data.setSourceEnergyCapacity(100);
            CompoundTag runtime = new CompoundTag();
            runtime.putLong("LastTestProc", 1234);
            data.setSoulRuntime(runtime);
            return data;
        }

        void reset() {
            furnace.clearContent();
            ItemStack contract = new ItemStack(FamiliarContent.FAMILIAR_CONTRACT.get());
            FamiliarContractItem.writeData(contract, original());
            contract.setHoverName(Component.literal("Preserved pact"));
            contract.getOrCreateTag().putString("TestMarker", "preserve");
            furnace.setItem(0, contract);
            furnace.setItem(1, core(ChimeraCoreData.CLAWS));
            furnace.setItem(2, crystal(SoulAffinity.WRATH, 1, false));
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(LifeFurnaceContent.BIOMASS.get(), 11));
            player.getInventory().setItem(1, new ItemStack(LifeFurnaceContent.BIOMASS.get(), 29));
            helper.assertTrue(!furnace.getItem(0).isEmpty() && !furnace.getItem(1).isEmpty()
                    && !furnace.getItem(2).isEmpty(), "Fixture inputs did not enter real slots");
        }

        void fund() {
            BlockPos origin = new BlockPos(2, 3, 2);
            for (int i = 0; i < 6; i++) helper.setBlock(origin.offset(i % 3, 0, i / 3), SourceAltarContent.SOURCE_ALTAR.get());
            helper.setBlock(origin.above(), Blocks.DRAGON_EGG);
            helper.setBlock(origin.offset(1, 1, 0), Blocks.DRAGON_HEAD);
            helper.setBlock(origin.offset(2, 1, 0), Blocks.WITHER_SKELETON_SKULL);
            BlockPos absolute = helper.absolutePos(origin);
            SourceAltarStructure.refresh(helper.getLevel(), absolute);
            altar = (SourceAltarBlockEntity) helper.getLevel().getBlockEntity(absolute);
            CompoundTag tag = altar.saveWithoutMetadata();
            tag.putLong("SourceEnergyHalfUnits", ChimeraFurnaceBlockEntity.SOURCE_ENERGY_HALF_UNITS);
            altar.load(tag);
            for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
            helper.assertTrue(altar.isOperational() && altar.energyUnits() == ChimeraFurnaceBlockEntity.SOURCE_ENERGY_HALF_UNITS,
                    "Real source altar fixture lacks capacity or scan readiness");
            SourceEnergyNetwork.add(helper.getLevel(), absolute);
        }

        int biomass() {
            return player.getInventory().countItem(LifeFurnaceContent.BIOMASS.get());
        }

        void rejects(int mode, int status, String label) {
            CompoundTag before = furnace.saveWithoutMetadata();
            int biomass = biomass();
            long energy = altar == null ? 0 : altar.energyUnits();
            helper.assertTrue(!furnace.process(player, mode) && furnace.status() == status, label + " was accepted/wrong failure");
            CompoundTag after = furnace.saveWithoutMetadata();
            before.remove("Status"); after.remove("Status");
            helper.assertTrue(before.equals(after) && biomass() == biomass && (altar == null || altar.energyUnits() == energy),
                    label + " changed items or paid a cost");
        }

        @Override public void close() {
            player.setShiftKeyDown(false);
            menu.removed(player);
            player.containerMenu = player.inventoryMenu;
            player.getInventory().clearContent();
            helper.getLevel().players().remove(player);
            if (altar != null) SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        }
    }

    private static ItemStack core(String requirement) {
        ItemStack stack = new ItemStack(FamiliarContent.CHIMERA_CORE.get());
        ChimeraCoreData.write(stack, new ChimeraCoreData.Data(requirement, SoulAffinity.ENVY, ROLLS));
        return stack;
    }

    private static ItemStack crystal(SoulAffinity affinity, int tier, boolean neutralized) {
        ItemStack stack = new ItemStack(SoulContent.SOUL_CRYSTAL.get());
        SoulCrystalData.write(stack.getOrCreateTag(), new SoulCrystalData.Data(0, tier, affinity, new SoulScoreLedger(), neutralized, false));
        return stack;
    }

    @GameTest(template = "source_altar_empty")
    public static void directedPaysOnceAndPreservesContractProgress(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            for (int tier = 1; tier <= 3; tier++) {
                f.reset(); f.fund();
                f.furnace.setItem(2, crystal(SoulAffinity.WRATH, tier, false));
                FamiliarData expected = FamiliarContractItem.readData(f.furnace.getItem(0));
                expected.setChimeraRequirement(ChimeraCoreData.CLAWS);
                expected.setChimeraStatModifiers(ROLLS);
                expected.setSecondAffinity(SoulAffinity.WRATH.id());
                expected.setSecondResonanceTier(Math.min(3, tier + 1));
                helper.assertTrue(f.menu.clickMenuButton(f.player, 1) && f.menu.clickMenuButton(f.player, 2), "Directed operation rejected");
                ItemStack result = f.furnace.getItem(3);
                helper.assertTrue(FamiliarContractItem.readData(result).save().equals(expected.save())
                        && result.getHoverName().getString().equals("Preserved pact")
                        && result.getTag().getString("TestMarker").equals("preserve"), "Directed evolution lost original contract data");
                helper.assertTrue(f.biomass() == 8 && f.altar.energyUnits() == 0
                        && f.furnace.getItem(0).isEmpty() && f.furnace.getItem(1).isEmpty() && f.furnace.getItem(2).isEmpty(),
                        "Directed cost is not exactly 32 biomass, core, crystal and trial energy");
                helper.assertTrue(!f.menu.clickMenuButton(f.player, 2) && f.biomass() == 8 && f.furnace.getItem(3).getCount() == 1,
                        "Repeated button duplicated output or costs");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void directedExistingEvolutionRetainsOwnRequirementAndRolls(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            FamiliarData before = FamiliarContractItem.readData(f.furnace.getItem(0));
            double[] previous = {-.1, .15, 0, -.03, .12, .07};
            before.setChimeraRequirement(ChimeraCoreData.CLAWS);
            before.setChimeraStatModifiers(previous);
            before.setSecondAffinity(SoulAffinity.GREED.id());
            FamiliarContractItem.writeData(f.furnace.getItem(0), before);
            // An evolved wolf must retain claws even when the newly consumed core asks for flight.
            f.furnace.setItem(1, core(ChimeraCoreData.FLIGHT));
            f.fund();
            helper.assertTrue(f.furnace.process(f.player, 1), "Existing evolution incorrectly validated the replacement core's requirement");
            FamiliarData after = FamiliarContractItem.readData(f.furnace.getItem(3));
            helper.assertTrue(after.chimeraRequirement().equals(before.chimeraRequirement())
                    && Arrays.equals(after.chimeraStatModifiers(), previous)
                    && after.secondAffinity().equals("wrath"), "Directed mode rerolled existing chimera fields");
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void rerollPaysSixteenAndProducesOnlyLegalSoulAndRequirement(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.furnace.setItem(2, ItemStack.EMPTY); f.fund();
            helper.assertTrue(f.furnace.process(f.player, 0), "Reroll rejected valid stored contract");
            FamiliarData result = FamiliarContractItem.readData(f.furnace.getItem(3));
            SoulAffinity secondary = SoulAffinity.byId(result.secondAffinity()).orElseThrow();
            helper.assertTrue(secondary.isSin() && secondary != SoulAffinity.PRIDE && result.secondResonanceTier() == 1
                    && ChimeraCoreData.satisfies(result.template(), result.chimeraRequirement())
                    && result.level() == 2 && result.experience() == 123 && f.biomass() == 24 && f.altar.energyUnits() == 0,
                    "Reroll altered progress, crossed soul group or paid wrong costs");
            for (double roll : result.chimeraStatModifiers()) helper.assertTrue(roll >= -.1 && roll <= .15, "Roll out of bounds");
            // Reload completed machine, then use actual shift extraction; empty-result writes must clear the slot.
            CompoundTag saved = f.furnace.saveWithoutMetadata();
            f.furnace.clearContent(); f.furnace.load(saved);
            helper.assertTrue(!f.menu.quickMoveStack(f.player, 3).isEmpty() && f.furnace.getItem(3).isEmpty(), "Saved result cannot be shift extracted");
            helper.assertTrue(f.menu.quickMoveStack(f.player, 3).isEmpty(), "Repeated extraction duplicated contract");
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void invalidLifecycleAndOwnerNeverConsumeInputs(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            for (int scenario = 0; scenario < 5; scenario++) {
                f.reset();
                FamiliarData invalid = FamiliarContractItem.readData(f.furnace.getItem(0));
                switch (scenario) {
                    case 0 -> invalid.setTemplate(FamiliarTemplateId.NONE);
                    case 1 -> invalid.setActive(true);
                    case 2 -> invalid.setActiveEntity(UUID.randomUUID());
                    case 3 -> invalid.setDeathPending(true);
                    case 4 -> invalid.setOwner(UUID.randomUUID());
                }
                FamiliarContractItem.writeData(f.furnace.getItem(0), invalid);
                f.rejects(1, 1, "Invalid lifecycle/ownership " + scenario);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void invalidCoreAndDirectedSoulNeverConsumeInputs(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.furnace.setItem(1, core(ChimeraCoreData.FLIGHT)); f.rejects(1, 2, "Template mismatch");
            f.reset();
            f.furnace.getItem(1).getTag().getCompound(ChimeraCoreData.KEY).putIntArray("Modifiers", new int[2]);
            f.rejects(1, 2, "Malformed core");
            SoulAffinity[] invalid = {SoulAffinity.PRIDE, SoulAffinity.KINDNESS, null, SoulAffinity.WRATH};
            for (int i = 0; i < invalid.length; i++) {
                f.reset(); f.furnace.setItem(2, crystal(invalid[i], 3, i == 3));
                f.rejects(1, 3, "Invalid secondary " + i);
            }
            f.reset(); f.furnace.getItem(2).setCount(2); f.rejects(1, 1, "Two crystals");
            f.reset(); f.furnace.getItem(1).setCount(2); f.rejects(1, 1, "Two cores");
            f.reset(); f.rejects(0, 1, "Reroll with unused crystal");
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void insufficientBiomassDoesNotPayEnergyAndFullOutputBlocksWork(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.fund(); f.player.getInventory().getItem(1).setCount(20); // 31 total
            f.rejects(1, 4, "31 biomass");
            f.reset();
            CompoundTag saved = f.furnace.saveWithoutMetadata();
            // Persisted output is legitimate even though external insertion into result is prohibited.
            ItemStack output = f.furnace.getItem(0).copy();
            net.minecraft.nbt.ListTag list = saved.getList("Items", 10);
            CompoundTag outputTag = output.save(new CompoundTag()); outputTag.putByte("Slot", (byte) 3); list.add(outputTag);
            f.furnace.load(saved);
            f.rejects(1, 1, "Occupied output");
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void missingEnergyPreservesEveryInput(GameTestHelper helper) {
        // Vertically isolated from all altar fixtures, without clearing the shared network.
        BlockPos isolated = MACHINE.above(64);
        try (Fixture f = new Fixture(helper, isolated)) { f.rejects(1, 5, "No source energy"); }
        finally { helper.setBlock(isolated, Blocks.AIR); }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void failCodeIsNotPersistedAndLegacyCodeIsDroppedOnLoad(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            // A fresh verdict lives in memory for the open screen but never reaches the save.
            helper.assertTrue(!f.furnace.process(f.player, ChimeraFurnaceBlockEntity.REROLL) && f.furnace.status() != 0,
                    "Reroll with a soul in its socket was not rejected");
            helper.assertTrue(!f.furnace.saveWithoutMetadata().contains("Status"), "Fail code was written to the save");
            // Save from before this fix: only some inputs, plus a stored "no energy" code.
            f.furnace.setItem(ChimeraFurnaceBlockEntity.CORE, ItemStack.EMPTY);
            CompoundTag legacy = f.furnace.saveWithoutMetadata();
            legacy.putInt("Status", 5);
            f.furnace.load(legacy);
            helper.assertTrue(f.furnace.status() == 0, "Legacy fail code survived load");
            helper.assertTrue(!f.furnace.getItem(ChimeraFurnaceBlockEntity.CONTRACT).isEmpty()
                    && f.furnace.getItem(ChimeraFurnaceBlockEntity.CORE).isEmpty()
                    && !f.furnace.getItem(ChimeraFurnaceBlockEntity.CRYSTAL).isEmpty(), "Load changed the partial inputs");
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void pagesArePerViewerAndStaleDistantSpectatorCannotAct(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            ChimeraFurnaceMenu second = new ChimeraFurnaceMenu(2, f.player.getInventory(), f.furnace);
            helper.assertTrue(f.menu.clickMenuButton(f.player, 1) && f.menu.page() == 1 && second.page() == 0
                    && f.biomass() == 40, "Page selection was shared or consumed resources");
            f.player.containerMenu = second;
            helper.assertTrue(!f.menu.clickMenuButton(f.player, 2) && f.menu.quickMoveStack(f.player, 0).isEmpty(), "Stale menu could act");
            f.player.containerMenu = f.menu;
            f.player.setPos(f.player.position().add(9, 0, 0));
            helper.assertTrue(!f.menu.clickMenuButton(f.player, 2) && f.menu.quickMoveStack(f.player, 0).isEmpty(), "Distant menu could act");
            f.player.setPos(Vec3.atCenterOf(f.furnace.getBlockPos())); f.player.setGameMode(GameType.SPECTATOR);
            helper.assertTrue(!f.menu.clickMenuButton(f.player, 2), "Spectator could process");
            f.player.setGameMode(GameType.SURVIVAL);
            FamiliarData foreign = FamiliarContractItem.readData(f.furnace.getItem(0)); foreign.setOwner(UUID.randomUUID());
            FamiliarContractItem.writeData(f.furnace.getItem(0), foreign);
            f.menu.clicked(0, 0, ClickType.PICKUP, f.player);
            helper.assertTrue(f.menu.getCarried().isEmpty() && !f.furnace.getItem(0).isEmpty()
                    && f.menu.quickMoveStack(f.player, 0).isEmpty(), "Foreign contract could be taken");
            helper.assertTrue(!f.menu.clickMenuButton(f.player, 99) && f.biomass() == 40, "Unknown action consumed resources");
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void nativeSlotsTransferOnlyAllowedItems(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            int crystal = ChimeraFurnaceBlockEntity.CRYSTAL;
            int output = ChimeraFurnaceBlockEntity.RESULT;
            int hotbar = ChimeraFurnaceBlockEntity.SLOT_COUNT;
            helper.assertTrue(f.menu.slots.size() == ChimeraFurnaceBlockEntity.SLOT_COUNT + 36
                    && f.menu.getSlot(crystal).getContainerSlot() == crystal
                    && f.menu.getSlot(hotbar).container == f.player.getInventory()
                    && f.menu.getSlot(hotbar).getContainerSlot() == 0, "Native player or machine slot order differs");
            ItemStack soul = f.furnace.removeItem(crystal, 1);
            f.player.getInventory().clearContent();
            f.player.getInventory().setItem(0, soul.copyWithCount(2));
            helper.assertTrue(!f.menu.quickMoveStack(f.player, hotbar).isEmpty()
                    && f.furnace.getItem(crystal).getCount() == 1 && f.player.getInventory().getItem(0).getCount() == 1,
                    "Quick move did not place exactly one crystal into the furnace");
            f.menu.setCarried(soul.copy());
            f.menu.clicked(output, 0, ClickType.PICKUP, f.player);
            helper.assertTrue(f.furnace.getItem(output).isEmpty() && f.menu.getCarried().getCount() == 1,
                    "Output accepted a carried item");
            f.menu.setCarried(ItemStack.EMPTY);
            helper.assertTrue(!f.menu.quickMoveStack(f.player, crystal).isEmpty()
                    && f.furnace.getItem(crystal).isEmpty() && f.player.getInventory().getItem(0).getCount() == 2,
                    "Quick move did not return the crystal to the player's existing stack");
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void coreRollsStayBoundedAndMalformedDataCannotFreeReroll(GameTestHelper helper) {
        RandomSource random = RandomSource.create(829341L);
        for (FamiliarTemplateId template : FamiliarTemplateId.values()) {
            if (!template.isConfigured()) continue;
            for (SoulAffinity main : SoulAffinity.values()) for (int i = 0; i < 12; i++) {
                ChimeraCoreData.Data roll = ChimeraCoreData.randomForContract(random, template, main);
                helper.assertTrue(ChimeraCoreData.satisfies(template, roll.requirement())
                        && roll.affinity() != main && roll.affinity().isVirtue() == main.isVirtue(), "Illegal reroll candidate");
                ItemStack encoded = new ItemStack(FamiliarContent.CHIMERA_CORE.get()); ChimeraCoreData.write(encoded, roll);
                for (double value : ChimeraCoreData.read(encoded).modifiers()) helper.assertTrue(value >= -.1 && value <= .15, "Unbounded core roll");
            }
        }
        try (Fixture f = new Fixture(helper)) {
            ItemStack blank = new ItemStack(FamiliarContent.CHIMERA_CORE.get());
            blank.getItem().inventoryTick(blank, helper.getLevel(), f.player, 0, false);
            CompoundTag once = blank.getTag().copy();
            blank.getItem().inventoryTick(blank, helper.getLevel(), f.player, 0, false);
            helper.assertTrue(ChimeraCoreData.read(blank) != null && blank.getTag().equals(once), "Initialized core rolled more than once");
            blank.getTag().getCompound(ChimeraCoreData.KEY).remove("Affinity"); once = blank.getTag().copy();
            blank.getItem().inventoryTick(blank, helper.getLevel(), f.player, 0, false);
            helper.assertTrue(ChimeraCoreData.read(blank) == null && blank.getTag().equals(once), "Malformed partial core silently rerolled");
        }
        FamiliarData data = new FamiliarData();
        data.setChimeraStatModifiers(new double[]{Double.NaN, Double.POSITIVE_INFINITY, -99, 99, .05, .1});
        helper.assertTrue(Arrays.equals(FamiliarData.load(data.save()).chimeraStatModifiers(), new double[]{0, 0, -.1, .15, .05, .1}),
                "Invalid persistent rolls were not safely bounded");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void sixStatsApplyAfterReloadLevelChangeAndActualRecall(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            FamiliarData data = f.original(); data.setMaterials(List.of());
            data.setSecondAffinity("wrath"); data.setSecondResonanceTier(3);
            data.setChimeraRequirement(ChimeraCoreData.CLAWS); data.setChimeraStatModifiers(ROLLS);
            FamiliarEntity entity = AkaishiForbiddenEntities.FAMILIAR.get().create(helper.getLevel());
            helper.assertTrue(entity != null, "Familiar factory returned null");
            entity.setPos(Vec3.atCenterOf(f.furnace.getBlockPos())); entity.applyFamiliarData(data);
            try {
                for (int level : new int[]{2, 5}) {
                    entity.setLevelValue(level);
                    FamiliarStats base = FamiliarTemplateData.statsAtLevel(data.template(), level);
                    double[] actual = {entity.getMaxHealth(), entity.getAttributeValue(Attributes.ATTACK_DAMAGE), entity.spellPower(),
                            entity.getAttributeValue(Attributes.ARMOR), entity.getAttributeValue(Attributes.ATTACK_SPEED), entity.getAttributeValue(Attributes.MOVEMENT_SPEED)};
                    double[] expected = {base.maxHealth(), base.attack(), base.spellPower(), base.armor(), base.attackSpeed(), base.moveSpeed()};
                    for (int i = 0; i < 6; i++) helper.assertTrue(Math.abs(actual[i] - expected[i] * (1 + ROLLS[i])) < .00001, "Chimera stat " + i + " not applied at level " + level);
                }
                CompoundTag saved = entity.saveWithoutId(new CompoundTag()); entity.load(saved);
                FamiliarData active = entity.toFamiliarData();
                helper.assertTrue(active.secondResonanceTier() == 3 && Arrays.equals(active.chimeraStatModifiers(), ROLLS), "Entity reload lost evolution");
                ItemStack contract = new ItemStack(FamiliarContent.FAMILIAR_CONTRACT.get()); FamiliarContractItem.writeData(contract, active);
                f.player.getInventory().setItem(2, contract); f.player.setShiftKeyDown(true);
                contract.getItem().interactLivingEntity(contract, f.player, entity, InteractionHand.MAIN_HAND);
                FamiliarData recalled = FamiliarContractItem.readData(contract);
                helper.assertTrue(entity.isRemoved() && recalled.contractState() == FamiliarContractState.STORED
                        && recalled.secondResonanceTier() == 3 && recalled.chimeraRequirement().equals("claws")
                        && Arrays.equals(recalled.chimeraStatModifiers(), ROLLS), "Actual recall lost evolution fields");
                f.player.setShiftKeyDown(false);
                f.player.setItemInHand(InteractionHand.MAIN_HAND, contract);
                var result = contract.getItem().use(helper.getLevel(), f.player, InteractionHand.MAIN_HAND);
                FamiliarData summoned = FamiliarContractItem.readData(contract);
                helper.assertTrue(result.getResult().consumesAction() && summoned.activeEntity() != null
                        && helper.getLevel().getEntity(summoned.activeEntity()) instanceof FamiliarEntity, "Re-summon failed");
                FamiliarEntity resummoned = (FamiliarEntity) helper.getLevel().getEntity(summoned.activeEntity());
                helper.assertTrue(resummoned.secondResonanceTier() == 3 && Arrays.equals(resummoned.toFamiliarData().chimeraStatModifiers(), ROLLS),
                        "Re-summon lost evolution");
                resummoned.discard();
                data.setTemplate(FamiliarTemplateId.PARROT); entity.applyFamiliarData(data);
                helper.assertTrue(entity.getAttributeValue(Attributes.ATTACK_DAMAGE) == 0, "Chimera roll created physical attack on zero-attack parrot");
            } finally { entity.discard(); }
        }
        helper.succeed();
    }
}
