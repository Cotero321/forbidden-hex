package com.example.akaishi.forbidden.familiar.item;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/** Drops produced by the Chimera boss and used by later red-transmutation recipes. */
public final class ChimeraDropItems {
    public static RegistrySupplier<Item> HIDE;
    public static RegistrySupplier<Item> HEART;

    private ChimeraDropItems() { }

    public static void register() {
        var items = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM);
        HIDE = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "chimera_hide"),
                () -> new Item(new Item.Properties().stacksTo(64)));
        HEART = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "chimera_heart"),
                () -> new Item(new Item.Properties().stacksTo(1)));
    }
}
