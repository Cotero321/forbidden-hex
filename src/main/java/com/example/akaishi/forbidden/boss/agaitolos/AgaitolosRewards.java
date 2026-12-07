package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

public final class AgaitolosRewards {
    public static RegistrySupplier<Item> CROWN_FRAGMENT;

    private AgaitolosRewards() {
    }

    public static void register() {
        CROWN_FRAGMENT = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM)
                .register(new ResourceLocation(AkaishiMod.MOD_ID, "agaitolos_crown_fragment"),
                        () -> new Item(new Item.Properties()));
    }
}
