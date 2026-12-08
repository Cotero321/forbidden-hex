package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.familiar.entity.FamiliarMaterialColors;
import com.example.akaishi.forbidden.weapon.ForgedWeaponItem;
import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import com.example.akaishi.forbidden.weapon.WeaponForgePart;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.ItemTags;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;

/** Content colors on vanilla generated-item layers; no custom rendering pipeline. */
public final class WeaponItemColors {
    private WeaponItemColors() { }

    /** Vanilla model overrides give wood, bone and metal distinct structural pixels. */
    public static void registerHandleProperties() {
        ResourceLocation property = new ResourceLocation("forbidden_hex", "weapon_handle_style");
        for (WeaponForgeAssembly recipe : WeaponForgeAssembly.values()) {
            ItemProperties.register(recipe.preview().getItem(), property,
                    (stack, level, entity, seed) -> handleStyle(ForgedWeaponItem.componentMaterial(stack, "grip")));
        }
        for (WeaponForgePart part : new WeaponForgePart[]{WeaponForgePart.SHORT_GRIP, WeaponForgePart.LONG_HAFT}) {
            ItemProperties.register(part.item(), property,
                    (stack, level, entity, seed) -> handleStyle(part.material(stack)));
        }
    }

    private static float handleStyle(ItemStack material) {
        if (material.isEmpty()) return 0F;
        if (material.is(ItemTags.PLANKS)) return 1F;
        if (material.is(Items.BONE) || material.is(Items.BONE_BLOCK)) return 2F;
        if (material.is(ForbiddenItemTags.MATERIAL_METALS)) return 3F;
        return 0F;
    }

    public static void register(RegisterColorHandlersEvent.Item event) {
        for (WeaponForgePart part : WeaponForgePart.values()) {
            event.register((stack, tint) -> tint == 0 ? materialColor(part.material(stack)) : -1, part.item());
        }
        for (WeaponForgeAssembly recipe : WeaponForgeAssembly.values()) {
            event.register((stack, tint) -> switch (tint) {
                        case 0 -> materialColor(ForgedWeaponItem.componentMaterial(stack, "grip"));
                        case 1 -> materialColor(ForgedWeaponItem.componentMaterial(stack, "head"));
                        case 2 -> materialColor(ForgedWeaponItem.componentMaterial(stack, "wrap"));
                        case 3 -> materialColor(ForgedWeaponItem.componentMaterial(stack, "fastener"));
                        case 4 -> materialColor(ForgedWeaponItem.componentMaterial(stack, "thread"));
                        default -> -1;
                    },
                    recipe.preview().getItem());
        }
    }

    private static int materialColor(ItemStack material) {
        if (material.isEmpty()) return 0xFFFFFF;
        String id = BuiltInRegistries.ITEM.getKey(material.getItem()).toString();
        if (id.equals("forbidden_hex:ember_iron_ingot")) return 0xCE9978;
        if (id.equals("minecraft:bone") || id.equals("minecraft:bone_block")) return 0xE1DDC4;
        if (material.is(ItemTags.PLANKS)) return switch (id) {
            case "minecraft:spruce_planks" -> 0xA47B50;
            case "minecraft:birch_planks" -> 0xD2C596;
            case "minecraft:jungle_planks" -> 0xB98967;
            case "minecraft:acacia_planks" -> 0xBA7751;
            case "minecraft:dark_oak_planks" -> 0x816344;
            case "minecraft:mangrove_planks" -> 0xA6655D;
            case "minecraft:cherry_planks" -> 0xE0B1AB;
            case "minecraft:crimson_planks" -> 0xA46C85;
            case "minecraft:warped_planks" -> 0x63A59E;
            case "minecraft:bamboo_planks" -> 0xCEBA70;
            default -> 0xB58D5D;
        };
        int color = FamiliarMaterialColors.colorOf(id);
        return color == -1 ? 0xFFFFFF : color;
    }
}
