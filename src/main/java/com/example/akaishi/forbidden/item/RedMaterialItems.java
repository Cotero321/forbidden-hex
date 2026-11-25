package com.example.akaishi.forbidden.item;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Stable identities for red-transmutation ingredients that had no registered item yet. */
public final class RedMaterialItems {
    private static final Map<String, RegistrySupplier<Item>> ITEMS = new LinkedHashMap<>();

    private RedMaterialItems() { }

    public static void register() {
        var items = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM);
        register(items, "transmutation_core");
        register(items, "ash_crystal");
        register(items, "source_energy_crystal");
        register(items, "starlight_stone");
        register(items, "red_material");
    }

    private static void register(dev.architectury.registry.registries.Registrar<Item> items, String id) {
        ITEMS.put(id, items.register(new ResourceLocation(AkaishiMod.MOD_ID, id),
                () -> new Item(new Item.Properties())));
    }

    public static RegistrySupplier<Item> item(String id) {
        return ITEMS.get(id);
    }

    public static Map<String, RegistrySupplier<Item>> items() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(ITEMS));
    }
}
