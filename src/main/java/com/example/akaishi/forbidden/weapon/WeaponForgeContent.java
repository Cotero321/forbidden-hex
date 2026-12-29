package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;

import java.util.EnumMap;

/** Called once from ArmorForgeContent.register, using its existing item registrar. */
public final class WeaponForgeContent {
    private static final EnumMap<WeaponForgeAssembly, RegistrySupplier<Item>> WEAPONS =
            new EnumMap<>(WeaponForgeAssembly.class);

    private WeaponForgeContent() { }

    public static void register(Registrar<Item> items) {
        // Resolve and validate the entire assembly table before registering any weapon or part.
        WeaponForgeAssembly[] recipes = WeaponForgeAssembly.values();
        WeaponForgePart.register(items);
        for (WeaponForgeAssembly recipe : recipes) {
            WEAPONS.put(recipe, items.register(new ResourceLocation(AkaishiMod.MOD_ID, "forged_" + recipe.id()),
                    () -> new ForgedWeaponItem(recipe)));
        }
    }

    /** Finished weapons and fabricated parts enter survival only through the forge. */
    public static void addCreativeItems(CreativeModeTab.Output output) {
        for (WeaponForgePart part : WeaponForgePart.values()) output.accept(part.template());
    }

    public static RegistrySupplier<Item> weapon(WeaponForgeAssembly recipe) {
        return WEAPONS.get(recipe);
    }
}
