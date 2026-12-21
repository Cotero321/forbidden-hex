package com.example.akaishi.forbidden.armor;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;

/**
 * 「余烬幽冥」四件套注册与创造模式栏入口。
 */
public final class EmberNetherArmorContent {
    public static RegistrySupplier<Item> HELMET;
    public static RegistrySupplier<Item> CHESTPLATE;
    public static RegistrySupplier<Item> LEGGINGS;
    public static RegistrySupplier<Item> BOOTS;

    private EmberNetherArmorContent() {
    }

    public static void register(Registrar<Item> items) {
        HELMET = items.register(id("ember_nether_helmet"), () -> new EmberNetherArmorItem(ArmorItem.Type.HELMET));
        CHESTPLATE = items.register(id("ember_nether_chestplate"), () -> new EmberNetherArmorItem(ArmorItem.Type.CHESTPLATE));
        LEGGINGS = items.register(id("ember_nether_leggings"), () -> new EmberNetherArmorItem(ArmorItem.Type.LEGGINGS));
        BOOTS = items.register(id("ember_nether_boots"), () -> new EmberNetherArmorItem(ArmorItem.Type.BOOTS));
    }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        if (HELMET != null) output.accept(HELMET.get());
        if (CHESTPLATE != null) output.accept(CHESTPLATE.get());
        if (LEGGINGS != null) output.accept(LEGGINGS.get());
        if (BOOTS != null) output.accept(BOOTS.get());
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
