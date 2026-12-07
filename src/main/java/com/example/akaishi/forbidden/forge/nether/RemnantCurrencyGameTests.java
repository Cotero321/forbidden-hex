package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.item.ForbiddenMaterialItems;
import com.example.akaishi.forbidden.nether.ecology.*;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class RemnantCurrencyGameTests {
    private RemnantCurrencyGameTests() { }

    private static WitheredRemnantEntity resident(GameTestHelper h, RemnantRoutine.Profession profession) {
        var entity = AkaishiForbiddenEntities.WITHERED_REMNANT.get().create(h.getLevel());
        h.assertTrue(entity != null, "Resident factory failed");
        var feet = h.absolutePos(new BlockPos(5,3,5));
        entity.setPos(Vec3.atBottomCenterOf(feet)); entity.setNoGravity(true);
        entity.bindSettlement(feet, feet, feet, feet, profession);
        return entity;
    }

    private static int offerCount(RemnantRoutine.Profession profession) {
        return switch (profession) {
            case GROCER -> 5;
            case ARTISAN, HERDER -> 6;
            case FARMER -> 3;
            case COOK -> 8;
            case WEAVER -> 2;
        };
    }

    @GameTest(template="source_altar_empty")
    public static void registeredCurrencyBacksAllProfessionOffers(GameTestHelper h) {
        var gem = ForbiddenMaterialItems.emberGem.get();
        h.assertTrue(RemnantTrades.currency().orElseThrow() == gem && gem != Items.EMERALD
                && new ItemStack(gem).getMaxStackSize() == 64, "Real currency missing or substituted");
        for (var profession : RemnantRoutine.Profession.values()) {
            var entity = resident(h, profession);
            var offers = entity.getOffers();
            h.assertTrue(offers.size() == offerCount(profession),
                    "Missing profession offers: " + profession);
            for (var offer : offers) {
                h.assertTrue(offer.getBaseCostA().is(gem) != offer.getResult().is(gem),
                        "Each offer must buy or sell the actual gem");
                h.assertTrue(!offer.getBaseCostA().is(Items.EMERALD) && !offer.getResult().is(Items.EMERALD)
                        && offer.getMaxUses() == 8 && offer.getPriceMultiplier() == 0,
                        "Placeholder currency or unbounded stock");
            }
        }
        h.succeed();
    }

    @GameTest(template="source_altar_empty")
    public static void realSaleAndPurchaseConsumeOnlyOnePriceAndReturnRemainder(GameTestHelper h) {
        var entity = resident(h, RemnantRoutine.Profession.GROCER);
        var gem = ForbiddenMaterialItems.emberGem.get();
        var planks = NetherVegetation.DUSKROOT_PLANKS.get().asItem();
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "ember-buyer"));
        player.getInventory().clearContent(); player.setPos(entity.position()); h.getLevel().players().add(player);
        try {
            var sale = new MerchantMenu(1, player.getInventory(), entity);
            player.containerMenu = sale; entity.setTradingPlayer(player); sale.setSelectionHint(0);
            sale.getSlot(0).set(new ItemStack(planks,25));
            h.assertTrue(sale.getSlot(0).getItem().getCount() == 25 && sale.getSlot(2).getItem().is(gem), "Sale input/result missing");
            var result = sale.getSlot(2).remove(1); sale.getSlot(2).onTake(player,result); player.getInventory().add(result);
            entity.interruptTrading();
            h.assertTrue(entity.getOffers().get(0).getUses() == 1 && player.getInventory().countItem(gem) == 1
                    && player.getInventory().countItem(planks) == 1, "Sale lost/duplicated currency or change");
            player.getInventory().clearContent();
            var purchase = new MerchantMenu(2, player.getInventory(), entity);
            player.containerMenu = purchase; entity.setTradingPlayer(player); purchase.setSelectionHint(3);
            purchase.getSlot(0).set(new ItemStack(gem,2));
            h.assertTrue(purchase.getSlot(2).getItem().is(Items.TORCH) && purchase.getSlot(2).getItem().getCount() == 12,
                    "Purchase did not expose twelve torches");
            result = purchase.getSlot(2).remove(12); purchase.getSlot(2).onTake(player,result); player.getInventory().add(result);
            entity.interruptTrading();
            h.assertTrue(entity.getOffers().get(3).getUses() == 1 && player.getInventory().countItem(gem) == 1
                    && player.getInventory().countItem(Items.TORCH) == 12, "Purchase lost/duplicated currency or goods");
        } finally {
            player.containerMenu.removed(player); player.containerMenu = player.inventoryMenu;
            entity.setTradingPlayer(null); player.getInventory().clearContent(); h.getLevel().players().remove(player);
        }
        h.succeed();
    }

    @GameTest(template="source_altar_empty")
    public static void legacyEmptyOffersUpgradeOnceAndExhaustionSurvivesReload(GameTestHelper h) {
        for (var profession : RemnantRoutine.Profession.values()) {
            var original = resident(h, profession);
            var save = original.saveWithoutId(new CompoundTag());
            var empty = new CompoundTag(); empty.put("Recipes", new ListTag()); save.put("Offers", empty);
            var restored = resident(h, RemnantRoutine.Profession.GROCER); restored.load(save);
            int expected = offerCount(profession);
            h.assertTrue(restored.profession() == profession && restored.getOffers().size() == expected,
                    "Legacy empty offers upgraded to wrong profession");
            restored.getOffers().get(0).setToOutOfStock();
            var exhausted = restored.saveWithoutId(new CompoundTag());
            var again = resident(h, RemnantRoutine.Profession.GROCER); again.load(exhausted);
            h.assertTrue(again.getOffers().size() == expected && again.getOffers().get(0).isOutOfStock()
                    && again.getOffers().get(0).getResult().is(ForbiddenMaterialItems.emberGem.get()),
                    "Reload reset real stock or appended duplicate offers");
        }
        h.succeed();
    }

    @GameTest(template="source_altar_empty",timeoutTicks=50)
    public static void realCurrencyOffersRestockAtSafeWorkstation(GameTestHelper h) {
        h.setBlock(new BlockPos(5,2,5), Blocks.STONE); h.setBlock(new BlockPos(6,3,5), Blocks.CRAFTING_TABLE);
        var entity = resident(h, RemnantRoutine.Profession.ARTISAN);
        var save = entity.saveWithoutId(new CompoundTag()); var progress = new CompoundTag();
        progress.putInt("CycleTick",3000); progress.putInt("WorkTicks",599); save.put("RemnantRoutine",progress); entity.load(save);
        entity.getOffers().forEach(offer -> offer.setToOutOfStock()); h.getLevel().addFreshEntity(entity);
        h.runAtTickTime(15, () -> {
            try {
                h.assertTrue(entity.getOffers().size() == offerCount(RemnantRoutine.Profession.ARTISAN) && entity.getOffers().stream().allMatch(o -> o.getUses() == 0),
                        "Actual artisan stock did not replenish");
                h.assertTrue(entity.saveWithoutId(new CompoundTag()).getCompound("RemnantRoutine").getInt("Restocks") == 1,
                        "Actual stock replenished without consuming quota");
            } finally { entity.discard(); }
            h.succeed();
        });
    }
}
