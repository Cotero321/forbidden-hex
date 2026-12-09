package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import com.example.akaishi.forbidden.familiar.core.FamiliarPartSlot;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.familiar.machine.FamiliarRefit;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import com.example.akaishi.forbidden.familiar.refit.FamiliarRefitterContent;
import com.example.akaishi.forbidden.familiar.refit.FamiliarRefitterMenu;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class FamiliarRefitGameTests {
    private static final List<String> ORIGINAL = List.of("starfall_iron", "hardened_leather", "windwhisper_thread", "moonlight_brocade", "flawless_silver");

    private FamiliarRefitGameTests() { }

    private static ServerPlayer player(GameTestHelper helper) {
        return FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "refit-test"));
    }

    private static ItemStack contract(ServerPlayer owner, List<String> materials) {
        FamiliarData data = new FamiliarData();
        data.setOwner(owner.getUUID());
        data.setTemplate(FamiliarTemplateId.WOLF);
        data.setLevel(8);
        data.setExperience(987);
        data.setMood(63);
        data.setAffinity("pride");
        data.setSecondAffinity("wrath");
        data.setSecondResonanceTier(2);
        data.setChimeraRequirement("claws");
        data.setChimeraStatModifiers(new double[]{.10, -.04, .06, 0, 0, 0});
        data.setEquipment(new ItemStack(Items.IRON_SWORD));
        data.setMaterials(materials);
        data.setMaterialBiomassCost(23);
        var contract = new ItemStack(FamiliarContent.FAMILIAR_CONTRACT.get());
        FamiliarContractItem.writeData(contract, data);
        contract.getTag().getCompound(FamiliarContractItem.DATA_KEY).putString("FutureMetadata", "keep");
        return contract;
    }

    private static void supply(ServerPlayer player, int slot, int count) {
        player.getInventory().setItem(slot, new ItemStack(LifeFurnaceContent.BIOMASS.get(), count));
    }

    @GameTest(template = "source_altar_empty")
    public static void refitChargesOnlyChangedSlotAndPreservesContract(GameTestHelper helper) {
        var owner = player(helper);
        var staged = new SimpleContainer(FamiliarRefit.SLOT_COUNT);
        var contract = contract(owner, ORIGINAL);
        var old = contract.getTag().copy();
        staged.setItem(0, contract);
        // The same canonical material, in its original state, is not a replacement.
        staged.setItem(1, FamiliarPartSlot.EYES.craft(FamiliarMaterialItems.stack("starfallen_iron")));
        staged.setItem(4, FamiliarPartSlot.LIMBS.craft(FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("starfallen_iron"))));
        supply(owner, 0, 1);
        supply(owner, 2, 6);
        var quote = FamiliarRefit.quote(staged, owner);
        helper.assertTrue(quote.status() == FamiliarRefit.Status.READY && quote.biomass() == 3 && contract.getTag().equals(old), "Quote mutated inputs or charged an unchanged slot");
        helper.assertTrue(FamiliarRefit.apply(staged, owner).status() == FamiliarRefit.Status.DONE, "A legal refit was rejected");
        var actual = FamiliarContractItem.readData(staged.getItem(0));
        helper.assertTrue(actual.materials().equals(List.of("starfall_iron", "hardened_leather", "windwhisper_thread", "starfallen_iron", "flawless_silver"))
                && actual.isMaterialActivated(3) && actual.activatedMaterialSlots() == 8, "Wrong slot or activation identity");
        var edited = contract.getTag().copy();
        for (var tag : List.of(old, edited)) {
            var data = tag.getCompound(FamiliarContractItem.DATA_KEY);
            data.remove("Materials"); data.remove("MaterialBiomassCost"); data.remove("ActivatedMaterialSlots");
            data.remove("SourceEnergyCapacity"); data.remove("SourceEnergy");
        }
        helper.assertTrue(edited.equals(old) && staged.getItem(1).getCount() == 1 && staged.getItem(4).isEmpty(), "Refit rewrote unrelated NBT or consumed the wrong item");
        helper.assertTrue(owner.getInventory().getItem(0).isEmpty() && owner.getInventory().getItem(2).getCount() == 4
                && FamiliarRefit.apply(staged, owner).status() == FamiliarRefit.Status.NO_CHANGES, "Wrong split debit or repeat debit");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void refitRejectsForeignActiveUnfundedAndSpoofedInputs(GameTestHelper helper) {
        var owner = player(helper);
        var visitor = player(helper);
        var staged = new SimpleContainer(FamiliarRefit.SLOT_COUNT);
        var pact = contract(owner, ORIGINAL);
        staged.setItem(0, pact);
        var replacement = FamiliarPartSlot.EYES.craft(FamiliarMaterialItems.stack("aurum"));
        staged.setItem(1, replacement);
        supply(owner, 0, 4);
        supply(visitor, 0, 32);
        var old = pact.getTag().copy();
        helper.assertTrue(FamiliarRefit.apply(staged, visitor).status() == FamiliarRefit.Status.NOT_OWNER, "Visitor could refit a foreign contract");
        helper.assertTrue(FamiliarRefit.apply(staged, owner).status() == FamiliarRefit.Status.MISSING_BIOMASS, "Refit accepted 4 biomass for a cost of 5");
        var data = pact.getTag().getCompound(FamiliarContractItem.DATA_KEY);
        data.putUUID("ActiveEntity", UUID.randomUUID());
        helper.assertTrue(FamiliarRefit.apply(staged, owner).status() == FamiliarRefit.Status.NOT_STORED, "Active UUID was ignored");
        data.remove("ActiveEntity");
        data.putBoolean("DeathPending", true);
        helper.assertTrue(FamiliarRefit.apply(staged, owner).status() == FamiliarRefit.Status.NOT_STORED, "Death-pending contract could be refit");
        data.putBoolean("DeathPending", false);
        var spoof = FamiliarMaterialItems.stack("starfallen_iron");
        spoof.getOrCreateTag().putString("FamiliarMaterial", "aurum");
        helper.assertTrue(FamiliarPartSlot.EYES.craft(spoof).isEmpty(), "Forged material identity entered fabrication");
        staged.setItem(1, FamiliarPartSlot.HEAD.craft(FamiliarMaterialItems.stack("aurum")));
        helper.assertTrue(FamiliarRefit.apply(staged, owner).status() == FamiliarRefit.Status.INVALID_MATERIAL, "Head part accepted in the eyes slot");
        helper.assertTrue(pact.getTag().equals(old) && staged.getItem(1).getCount() == 1
                && owner.getInventory().getItem(0).getCount() == 4 && visitor.getInventory().getItem(0).getCount() == 32,
                "A rejected request changed an item, pact or balance");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void refitMigratesAllLegacySlotsWithoutLosingActivationOnRecall(GameTestHelper helper) {
        var owner = player(helper);
        var staged = new SimpleContainer(FamiliarRefit.SLOT_COUNT);
        var pact = contract(owner, List.of("white_salt", "hardened_leather", "soul_bone", "moonlight_brocade", "flawless_silver"));
        staged.setItem(0, pact);
        pact.getTag().getCompound(FamiliarContractItem.DATA_KEY).putInt("ActivatedMaterialSlots", 2 | 32);
        staged.setItem(1, FamiliarPartSlot.EYES.craft(FamiliarMaterialItems.stack("starfallen_iron")));
        supply(owner, 0, 15);
        helper.assertTrue(FamiliarRefit.apply(staged, owner).status() == FamiliarRefit.Status.LEGACY_REMAINS
                && !staged.getItem(1).isEmpty() && owner.getInventory().getItem(0).getCount() == 15, "Partial legacy repair consumed its inputs");
        staged.setItem(3, FamiliarPartSlot.BODY.craft(FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("windwhisper_thread"))));
        helper.assertTrue(FamiliarRefit.apply(staged, owner).status() == FamiliarRefit.Status.DONE, "Complete legacy repair failed");
        var serialized = ItemStack.of(pact.save(new CompoundTag()));
        var restored = FamiliarContractItem.readData(serialized);
        helper.assertTrue(restored.activatedMaterialSlots() == 6 && !restored.hasLegacyAuxiliaryMaterials()
                && restored.replacedLegacyMaterials().getString("0").equals("white_salt")
                && restored.replacedLegacyMaterials().getString("2").equals("soul_bone")
                && owner.getInventory().getItem(0).getCount() == 9, "Legacy migration or item reload lost identity, activation or exact cost");
        var entity = AkaishiForbiddenEntities.FAMILIAR.get().create(helper.getLevel());
        helper.assertTrue(entity != null, "Familiar entity factory returned null");
        entity.applyFamiliarData(restored);
        var recalled = FamiliarData.load(entity.toFamiliarData().save());
        helper.assertTrue(recalled.activatedMaterialSlots() == 6 && recalled.materials().equals(restored.materials())
                && recalled.replacedLegacyMaterials().equals(restored.replacedLegacyMaterials()), "Entity snapshot lost persisted slot data");
        entity.discard();
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void refitterMenuStagesSettlesAndReturnsItems(GameTestHelper helper) {
        var owner = player(helper);
        var menu = openRefitter(helper, owner);
        var contract = contract(owner, ORIGINAL);
        owner.getInventory().setItem(0, contract);
        owner.getInventory().setItem(1, FamiliarPartSlot.HEAD.craft(FamiliarMaterialItems.stack("hardened_leather")));
        owner.getInventory().setItem(2, FamiliarPartSlot.EYES.craft(FamiliarMaterialItems.stack("starfall_iron")).copyWithCount(3));
        supply(owner, 3, 5);
        int playerSlots = FamiliarRefit.SLOT_COUNT;
        helper.assertTrue(!menu.quickMoveStack(owner, playerSlots).isEmpty()
                && !menu.quickMoveStack(owner, playerSlots + 2).isEmpty()
                && menu.quickMoveStack(owner, playerSlots + 2).isEmpty()
                && !menu.quickMoveStack(owner, playerSlots + 1).isEmpty()
                && menu.getSlot(3).getItem().isEmpty(), "Shift-click did not stage exactly one item per source");
        menu.broadcastChanges();
        helper.assertTrue(menu.status() == FamiliarRefit.Status.NO_CHANGES, "Unchanged materials should not be charged");
        // A direct placement may put a different material family into the third column.
        owner.getInventory().setItem(4, FamiliarPartSlot.BODY.craft(FamiliarMaterialItems.stack("starfall_iron")));
        helper.assertTrue(menu.getSlot(3).mayPlace(owner.getInventory().getItem(4)), "Third column rejected a different material family");
        menu.clicked(playerSlots + 4, 0, net.minecraft.world.inventory.ClickType.PICKUP, owner);
        menu.clicked(3, 0, net.minecraft.world.inventory.ClickType.PICKUP, owner);
        menu.broadcastChanges();
        helper.assertTrue(menu.status() == FamiliarRefit.Status.READY && menu.biomass() == 3, "Wrong quote from menu");
        helper.assertTrue(menu.clickMenuButton(owner, FamiliarRefitterMenu.APPLY)
                && menu.status() == FamiliarRefit.Status.DONE && menu.getSlot(3).getItem().isEmpty(), "Menu did not settle the refit");
        helper.assertTrue(owner.getInventory().getItem(3).getCount() == 2
                && !menu.clickMenuButton(owner, FamiliarRefitterMenu.APPLY), "Repeated click charged twice");
        var updated = menu.getSlot(0).getItem().copy();
        helper.assertTrue(FamiliarContractItem.readData(updated).materials().get(2).equals("starfallen_iron"), "Contract was not updated");
        menu.removed(owner);
        menu.removed(owner);
        helper.assertTrue(owner.getInventory().countItem(updated.getItem()) == 1
                && owner.getInventory().contains(updated)
                && owner.getInventory().countItem(FamiliarPartSlot.EYES.item()) == 3
                && owner.getInventory().countItem(FamiliarPartSlot.HEAD.item()) == 1,
                "Closing did not return exactly the updated contract and unused materials");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void refitterMenuIsPrivateAndInvalidatesOnDistanceOrRemoval(GameTestHelper helper) {
        var owner = player(helper);
        var visitor = player(helper);
        var menu = openRefitter(helper, owner);
        var other = openRefitter(helper, visitor);
        menu.getSlot(0).set(contract(owner, ORIGINAL));
        menu.getSlot(1).set(FamiliarPartSlot.EYES.craft(FamiliarMaterialItems.stack("hardened_leather")));
        supply(owner, 0, 5);
        helper.assertTrue(other.getSlot(0).getItem().isEmpty() && !menu.clickMenuButton(visitor, FamiliarRefitterMenu.APPLY),
                "Another player could access private staging");
        Vec3 start = owner.position();
        owner.setPos(start.add(9, 0, 0));
        helper.assertTrue(!menu.stillValid(owner) && !menu.clickMenuButton(owner, FamiliarRefitterMenu.APPLY), "Distant player could refit");
        owner.setPos(start);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.AIR);
        helper.assertTrue(!menu.stillValid(owner) && !menu.clickMenuButton(owner, FamiliarRefitterMenu.APPLY)
                && menu.quickMoveStack(owner, 0).isEmpty(), "Removed machine accepted an action");
        menu.removed(owner);
        other.removed(visitor);
        helper.assertTrue(owner.getInventory().getItem(0).getCount() == 5
                && owner.getInventory().countItem(FamiliarContent.FAMILIAR_CONTRACT.get()) == 1
                && owner.getInventory().countItem(FamiliarPartSlot.EYES.item()) == 1,
                "Invalidating the menu lost an item or charged biomass");
        helper.succeed();
    }

    private static FamiliarRefitterMenu openRefitter(GameTestHelper helper, ServerPlayer player) {
        BlockPos local = new BlockPos(1, 1, 1);
        helper.setBlock(local, FamiliarRefitterContent.BLOCK.get());
        BlockPos pos = helper.absolutePos(local);
        player.setPos(Vec3.atCenterOf(pos));
        var menu = new FamiliarRefitterMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), pos));
        player.containerMenu = menu;
        return menu;
    }
}
