package com.example.akaishi.forbidden.armor;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.Map;

public final class ArmorTemplateItems {
    private static final String STYLE = "ArmorStyle";
    private static final String PART = "ArmorPart";
    private static final Map<String, RegistrySupplier<Item>> ITEMS = new java.util.LinkedHashMap<>();

    private ArmorTemplateItems() { }

    public static void register() {
        var items = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM);
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values()) {
            if (style == ArmorStyle.ROBE && part != ArmorPart.HELMET && part != ArmorPart.CHEST
                    && part != ArmorPart.ROBE_BOTTOM && part != ArmorPart.BOOTS) continue;
            if (style != ArmorStyle.ROBE && part == ArmorPart.ROBE_BOTTOM) continue;
            registerOne(items, style, part);
        }
    }

    private static void registerOne(dev.architectury.registry.registries.Registrar<Item> items, ArmorStyle style, ArmorPart part) {
        String id = style.id() + "_" + part.id();
        ITEMS.put(id, items.register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_template_" + id),
                () -> new Item(new Item.Properties().stacksTo(1))));
    }

    public static RegistrySupplier<Item> item(ArmorStyle style, ArmorPart part) { return ITEMS.get(style.id() + "_" + part.id()); }

    public static ItemStack stack(ArmorStyle style, ArmorPart part) {
        RegistrySupplier<Item> supplier = item(style, part);
        if (supplier == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(supplier.get());
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(STYLE, style.id());
        tag.putString(PART, part.id());
        return stack;
    }

    public static boolean matches(ItemStack stack, ArmorStyle style, ArmorPart part) {
        RegistrySupplier<Item> supplier = item(style, part);
        return supplier != null && stack != null && stack.getCount() == 1 && stack.is(supplier.get());
    }

    static boolean isHeavyTemplate(ItemStack stack) {
        for (ArmorPart part : ArmorPart.values()) {
            if (matches(stack, ArmorStyle.HEAVY, part)) return true;
        }
        return false;
    }

    static boolean acceptsSecondaryMetal(ItemStack stack) {
        for (ArmorStyle style : ArmorStyle.values()) {
            if (style.secondaryMetals() == 0) continue;
            for (ArmorPart part : ArmorPart.values()) {
                if (matches(stack, style, part)) return true;
            }
        }
        return false;
    }
}
