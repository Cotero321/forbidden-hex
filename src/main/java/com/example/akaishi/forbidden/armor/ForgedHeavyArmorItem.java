package com.example.akaishi.forbidden.armor;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import java.util.List;

public final class ForgedHeavyArmorItem extends ForgedGeoArmorItem {
    public ForgedHeavyArmorItem(ArmorPart part) {
        super(ArmorStyle.HEAVY, part);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        CompoundTag data = stack.getTag();
        if (data == null || usesAssemblyComponents(stack)) return;
        String primary = data.getString(METAL);
        String secondary = data.getString(SECONDARY_METAL);
        boolean splitChest = part() == ArmorPart.CHEST && hasBackPlate(data);
        if (splitChest) {
            addMaterial(tooltip, "front_plate", primary, data.getBoolean(METAL_ACTIVATED));
            addMaterial(tooltip, "back_plate", data.getString(BACK_PLATE_METAL), data.getBoolean(BACK_PLATE_ACTIVATED));
        } else {
            addMaterial(tooltip, "primary", primary, false);
        }
        addMaterial(tooltip, "secondary", secondary.isEmpty() ? primary : secondary,
                splitChest && isSecondaryMetalActivated(data));
        addMaterial(tooltip, "lining", data.getString(LEATHER), splitChest && data.getBoolean(LEATHER_ACTIVATED));
        addMaterial(tooltip, "stitching", data.getString(THREAD), splitChest && data.getBoolean(THREAD_ACTIVATED));
    }

    private static void addMaterial(List<Component> tooltip, String role, String material, boolean activated) {
        if (material.isEmpty()) return;
        ResourceLocation id = ResourceLocation.tryParse(material);
        if (id != null) {
            BuiltInRegistries.ITEM.getOptional(id).ifPresent(item -> {
                Component name = item.getDescription();
                if (activated) name = Component.translatable("tooltip.forbidden_hex.forged_heavy.activated", name);
                tooltip.add(Component.translatable("tooltip.forbidden_hex.forged_heavy." + role, name));
            });
        }
    }

}
