package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;

/** Called once from ArmorForgeContent.register, using its existing item registrar. */
public final class WeaponForgeContent {
    public static RegistrySupplier<Item> SWORD;
    public static RegistrySupplier<Item> SPEAR;
    public static RegistrySupplier<Item> WARHAMMER;

    private WeaponForgeContent() { }

    public static void register(Registrar<Item> items) {
        WeaponForgePart.register(items);
        SWORD = register(items, WeaponForgeAssembly.SWORD);
        SPEAR = register(items, WeaponForgeAssembly.SPEAR);
        WARHAMMER = register(items, WeaponForgeAssembly.WARHAMMER);
    }

    private static RegistrySupplier<Item> register(Registrar<Item> items, WeaponForgeAssembly recipe) {
        return items.register(new ResourceLocation(AkaishiMod.MOD_ID, "forged_" + recipe.id()),
                () -> new ForgedWeaponItem(recipe));
    }

    /** Finished weapons and fabricated parts enter survival only through the forge. */
    public static void addCreativeItems(CreativeModeTab.Output output) {
        for (WeaponForgePart part : WeaponForgePart.values()) output.accept(part.template());
    }

    public static RegistrySupplier<Item> weapon(WeaponForgeAssembly recipe) {
        return switch (recipe) {
            case SWORD -> SWORD;
            case SPEAR -> SPEAR;
            case WARHAMMER -> WARHAMMER;
        };
    }
}
