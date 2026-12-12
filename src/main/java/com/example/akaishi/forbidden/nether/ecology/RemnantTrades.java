package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import com.example.akaishi.forbidden.item.ForbiddenMaterialItems;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementContent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.Optional;

/** Asset-backed currency only: no emerald/fire-charge substitution while the icon is pending. */
public final class RemnantTrades {
    public static final ResourceLocation CURRENCY = new ResourceLocation("forbidden_hex", "forbidden_hex_ember_gem");
    static final int REVISION = 4;
    private RemnantTrades() { }

    public static Optional<Item> currency() { return BuiltInRegistries.ITEM.getOptional(CURRENCY); }

    public static MerchantOffers create(RemnantRoutine.Profession profession, Item currency) {
        MerchantOffers offers = new MerchantOffers();
        switch (profession) {
            case GROCER -> {
                offers.add(offer(NetherVegetation.DUSKROOT_PLANKS.get().asItem(), 24, currency, 1));
                offers.add(offer(Items.COAL, 16, currency, 1));
                offers.add(offer(currency, 2, Items.BREAD, 6));
                offers.add(offer(currency, 1, Items.TORCH, 12));
                offers.add(offer(currency, 2, Items.BUCKET, 1));
                offers.add(offer(ForbiddenMaterialItems.remnantOldToken.get(), 4, currency, 1));
            }
            case HERDER -> {
                offers.add(offer(Items.WHEAT, 24, currency, 1));
                offers.add(offer(Items.LEATHER, 12, currency, 1));
                offers.add(offer(currency, 3, Items.COOKED_PORKCHOP, 6));
                offers.add(offer(currency, 2, Items.LEATHER, 4));
                offers.add(offer(UpperFarmContent.VELVET_BEAN.get(), 16, currency, 1));
                offers.add(offer(currency, 2, Items.LEAD, 1));
            }
            case ARTISAN -> {
                offers.add(offer(Items.QUARTZ, 12, currency, 1));
                offers.add(offer(Items.COAL, 16, currency, 1));
                offers.add(offer(currency, 6, Items.IRON_AXE, 1));
                offers.add(offer(currency, 7, Items.IRON_SWORD, 1));
                offers.add(offer(currency, 5, Items.SHIELD, 1));
                offers.add(offer(currency, 2, Items.IRON_HOE, 1));
            }
            case FARMER -> {
                offers.add(offer(UpperFarmContent.ASH_WHEAT.get(), 20, currency, 1));
                offers.add(offer(UpperFarmContent.COPPERHEART_POTATO.get(), 16, currency, 1));
                offers.add(offer(currency, 1, UpperFarmContent.CropKind.WHEAT.seed(), 3));
            }
            case COOK -> {
                offers.add(offer(UpperFarmContent.LANTERN_FRUIT.get(), 12, currency, 1));
                offers.add(offer(UpperFarmContent.RUST_PEPPER.get(), 12, currency, 1));
                for (var meat : java.util.List.of(UpperFarmContent.WITHERED_BEEF, UpperFarmContent.WITHERED_MUTTON,
                        UpperFarmContent.WITHERED_PORKCHOP, UpperFarmContent.WITHERED_HOGLIN_RIB))
                    offers.add(offer(meat.get(), 8, currency, 1));
                offers.add(offer(currency, 1, UpperFarmContent.FLATBREAD.get(), 3));
                offers.add(offer(currency, 2, UpperFarmContent.PEPPER_ROAST.get(), 2));
            }
            case WEAVER -> {
                offers.add(offer(UpperFarmContent.EMBER_WOOL.get().asItem(), 12, currency, 1));
                offers.add(offer(currency, 3, UpperSettlementContent.EMBER_WOOL_BED.get().asItem(), 1));
            }
        }
        return offers;
    }

    /** Append extensions to legacy merchant NBT without resetting trades already used by the player. */
    static void extend(WitheredRemnantEntity resident, MerchantOffers saved, Item currency) {
        appendMissing(saved, create(resident.profession(), currency));
    }

    private static void appendMissing(MerchantOffers saved, MerchantOffers additions) {
        for (var offer : additions) {
            if (saved.stream().noneMatch(existing -> existing.getBaseCostA().is(offer.getBaseCostA().getItem())
                    && existing.getResult().is(offer.getResult().getItem()))) saved.add(offer);
        }
    }

    static void addLocalOffers(WitheredRemnantEntity resident, MerchantOffers saved, Item currency) {
        if (!resident.level().dimension().equals(EmberGate.EMBER)) return;
        MerchantOffers offers = new MerchantOffers();
        switch (resident.profession()) {
            case GROCER -> offers.add(offer(currency, 1, EmberMasonry.SALT.get().asItem(), 3));
            case COOK -> offers.add(offer(EmberMasonry.SALT.get().asItem(), 8, currency, 1));
            case HERDER -> offers.add(offer(currency, 1, UpperFarmContent.WITHERED_MUTTON.get(), 3));
            case FARMER -> offers.add(offer(EmberMasonry.CLAY.get().asItem(), 32, currency, 1));
            case WEAVER -> offers.add(offer(currency, 1, UpperFarmContent.EMBER_WOOL.get().asItem(), 4));
            case ARTISAN -> {
                offers.add(offer(EmberMasonry.SULFUR.get().asItem(), 4, currency, 1));
                offers.add(offer(currency, 2, EmberMasonry.GLASS.get().asItem(), 6));
            }
        }
        appendMissing(saved, offers);
    }

    static void rotateSeed(MerchantOffers offers) {
        var crops = UpperFarmContent.CropKind.values();
        for (int i=0;i<offers.size();i++) for (int j=0;j<crops.length;j++) {
            var trade = offers.get(i);
            if (trade.getResult().is(crops[j].seed()) && currency().filter(trade.getBaseCostA()::is).isPresent()) {
                offers.set(i, offer(trade.getBaseCostA().getItem(),1,crops[(j+1)%crops.length].seed(),3));
                return;
            }
        }
    }

    private static MerchantOffer offer(Item input, int amount, Item output, int count) {
        return new MerchantOffer(new ItemStack(input, amount), new ItemStack(output, count), 8, 0, 0.0F);
    }
}
