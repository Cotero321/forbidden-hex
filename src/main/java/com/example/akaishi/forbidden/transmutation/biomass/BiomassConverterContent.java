package com.example.akaishi.forbidden.transmutation.biomass;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Registration entry point for the 9:1 biomass converter. */
public final class BiomassConverterContent {
    public static RegistrySupplier<Block> BLOCK;
    public static RegistrySupplier<Item> ITEM;
    public static RegistrySupplier<BlockEntityType<BiomassConverterBlockEntity>> BLOCK_ENTITY;
    public static RegistrySupplier<MenuType<BiomassConverterMenu>> MENU;

    private BiomassConverterContent() { }

    @SuppressWarnings("unchecked")
    public static void register() {
        var manager = RegistrarManager.get(AkaishiMod.MOD_ID);
        BLOCK = manager.get(Registries.BLOCK).register(id("biomass_converter"), BiomassConverterBlock::new);
        ITEM = manager.get(Registries.ITEM).register(id("biomass_converter"),
                () -> new BlockItem(BLOCK.get(), new Item.Properties()));
        BLOCK_ENTITY = manager.get(Registries.BLOCK_ENTITY_TYPE).register(id("biomass_converter"),
                () -> BlockEntityType.Builder.of(BiomassConverterBlockEntity::new, BLOCK.get()).build(null));
        MenuType<BiomassConverterMenu> menuType = MenuRegistry.ofExtended((syncId, inventory, buffer) -> {
            buffer.readBlockPos();
            return new BiomassConverterMenu(syncId, inventory, null);
        });
        MENU = (RegistrySupplier<MenuType<BiomassConverterMenu>>) (Object) manager.get(Registries.MENU)
                .register(id("biomass_converter"), () -> menuType);
    }

    private static ResourceLocation id(String path) { return new ResourceLocation(AkaishiMod.MOD_ID, path); }
}
