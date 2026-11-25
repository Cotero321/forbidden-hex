package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.ForbiddenItemTags;
import net.minecraft.world.item.ItemStack;

public final class ArmorForgeRules {
    public static final long LIGHT_HELMET = 1000, LIGHT_CHEST = 2000, LIGHT_LEGS = 1500, LIGHT_BOOTS = 800;
    public static final long HEAVY_HELMET = 1200, HEAVY_CHEST = 2400, HEAVY_LEGS = 1800, HEAVY_BOOTS = 1000;
    public static final long ROBE_HELMET = 1000, ROBE_CHEST = 2200, ROBE_BOTTOM = 1700, ROBE_BOOTS = 800;
    private ArmorForgeRules() { }

    public static long sourceCost(ArmorStyle style, ArmorPart part) {
        return switch (style) {
            case LIGHT -> switch (part) { case HELMET -> LIGHT_HELMET; case CHEST -> LIGHT_CHEST; case LEGS -> LIGHT_LEGS; default -> LIGHT_BOOTS; };
            case HEAVY -> switch (part) { case HELMET -> HEAVY_HELMET; case CHEST -> HEAVY_CHEST; case LEGS -> HEAVY_LEGS; default -> HEAVY_BOOTS; };
            case ROBE -> switch (part) { case HELMET -> ROBE_HELMET; case CHEST -> ROBE_CHEST; case ROBE_BOTTOM -> ROBE_BOTTOM; default -> ROBE_BOOTS; };
        };
    }

    public static boolean validMaterial(ItemStack stack, net.minecraft.tags.TagKey<net.minecraft.world.item.Item> tag, int count) {
        return stack != null && !stack.isEmpty() && stack.getCount() >= count && stack.is(tag)
                && !stack.is(ForbiddenItemTags.MATERIAL_ACTIVATED);
    }

    public static boolean sameMaterial(ItemStack stack, String id) {
        if (stack == null || stack.isEmpty() || id == null) return false;
        var key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key != null && key.toString().equals(id);
    }
}
