package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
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
            }
            case HERDER -> {
                offers.add(offer(Items.WHEAT, 24, currency, 1));
                offers.add(offer(Items.LEATHER, 12, currency, 1));
                offers.add(offer(currency, 3, Items.COOKED_PORKCHOP, 6));
                offers.add(offer(currency, 2, Items.LEATHER, 4));
            }
            case ARTISAN -> {
                offers.add(offer(Items.QUARTZ, 12, currency, 1));
                offers.add(offer(Items.COAL, 16, currency, 1));
                offers.add(offer(currency, 6, Items.IRON_AXE, 1));
                offers.add(offer(currency, 7, Items.IRON_SWORD, 1));
                offers.add(offer(currency, 5, Items.SHIELD, 1));
            }
        }
        return offers;
    }

    private static MerchantOffer offer(Item input, int amount, Item output, int count) {
        return new MerchantOffer(new ItemStack(input, amount), new ItemStack(output, count), 8, 0, 0.0F);
    }
}
