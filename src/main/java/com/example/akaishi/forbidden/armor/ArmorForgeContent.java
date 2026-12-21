package com.example.akaishi.forbidden.armor;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.EnumMap;
import java.util.Map;

public final class ArmorForgeContent {
    public static RegistrySupplier<Block> BLOCK;
    public static RegistrySupplier<Item> BLOCK_ITEM;
    public static RegistrySupplier<Item> FORGING_HAMMER;
    public static RegistrySupplier<BlockEntityType<ArmorForgeBlockEntity>> BLOCK_ENTITY;
    public static RegistrySupplier<MenuType<ArmorForgeMenu>> MENU;
    private static final Map<String, RegistrySupplier<Item>> ARMOR = new java.util.LinkedHashMap<>();

    private ArmorForgeContent() { }

    public static void addCreativeItems(net.minecraft.world.item.CreativeModeTab.Output output) {
        output.accept(BLOCK_ITEM.get());
        output.accept(FORGING_HAMMER.get());
        for (ArmorForgePart part : ArmorForgePart.values()) output.accept(part.template());
        com.example.akaishi.forbidden.weapon.WeaponForgeContent.addCreativeItems(output);
        EmberNetherArmorContent.addCreativeItems(output);
    }

    @SuppressWarnings("unchecked")
    public static void register() {
        var manager = RegistrarManager.get(AkaishiMod.MOD_ID);
        var blocks = manager.get(Registries.BLOCK);
        var items = manager.get(Registries.ITEM);
        BLOCK = blocks.register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_forge"), ArmorForgeBlock::new);
        BLOCK_ITEM = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_forge"), () -> new BlockItem(BLOCK.get(), new Item.Properties()));
        FORGING_HAMMER = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "forging_hammer"), ForgingHammerItem::new);
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values()) {
            if (style == ArmorStyle.ROBE && part != ArmorPart.HELMET && part != ArmorPart.CHEST && part != ArmorPart.ROBE_BOTTOM && part != ArmorPart.BOOTS) continue;
            if (style != ArmorStyle.ROBE && part == ArmorPart.ROBE_BOTTOM) continue;
            String id = style.id() + "_" + part.id();
            ARMOR.put(id, items.register(new ResourceLocation(AkaishiMod.MOD_ID, "forged_" + id),
                    () -> switch (style) {
                        case HEAVY -> new ForgedHeavyArmorItem(part);
                        case LIGHT, ROBE -> new ForgedGeoArmorItem(style, part);
                    }));
        }
        BLOCK_ENTITY = manager.get(Registries.BLOCK_ENTITY_TYPE).register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_forge"),
                () -> BlockEntityType.Builder.of(ArmorForgeBlockEntity::new, BLOCK.get()).build(null));
        MenuType<ArmorForgeMenu> menu = MenuRegistry.ofExtended((id, inv, buf) -> new ArmorForgeMenu(id, inv, buf.readBlockPos()));
        MENU = (RegistrySupplier<MenuType<ArmorForgeMenu>>) (Object) manager.get(Registries.MENU)
                .register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_forge"), () -> menu);
        ArmorTemplateItems.register();
        ArmorForgePart.register(items);
        com.example.akaishi.forbidden.weapon.WeaponForgeContent.register(items);
        EmberNetherArmorContent.register(items);
    }

    public static RegistrySupplier<Item> armor(ArmorStyle style, ArmorPart part) { return ARMOR.get(style.id() + "_" + part.id()); }
}
