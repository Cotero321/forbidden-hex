package com.example.akaishi.forbidden.familiar.activation;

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

/** Registration entry point for the material-only activation infuser. */
public final class ActivationInfuserContent {
    public static RegistrySupplier<Block> BLOCK;
    public static RegistrySupplier<Item> ITEM;
    public static RegistrySupplier<BlockEntityType<ActivationInfuserBlockEntity>> BLOCK_ENTITY;
    public static RegistrySupplier<MenuType<ActivationInfuserMenu>> MENU;

    private ActivationInfuserContent() { }

    @SuppressWarnings("unchecked")
    public static void register() {
        var manager = RegistrarManager.get(AkaishiMod.MOD_ID);
        BLOCK = manager.get(Registries.BLOCK).register(id("activation_infuser"), ActivationInfuserBlock::new);
        ITEM = manager.get(Registries.ITEM).register(id("activation_infuser"),
                () -> new BlockItem(BLOCK.get(), new Item.Properties()));
        BLOCK_ENTITY = manager.get(Registries.BLOCK_ENTITY_TYPE).register(id("activation_infuser"),
                () -> BlockEntityType.Builder.of(ActivationInfuserBlockEntity::new, BLOCK.get()).build(null));
        MenuType<ActivationInfuserMenu> menuType = MenuRegistry.ofExtended((syncId, inventory, buffer) -> {
            buffer.readBlockPos();
            return new ActivationInfuserMenu(syncId, inventory, null);
        });
        MENU = (RegistrySupplier<MenuType<ActivationInfuserMenu>>) (Object) manager.get(Registries.MENU)
                .register(id("activation_infuser"), () -> menuType);
    }

    private static ResourceLocation id(String path) { return new ResourceLocation(AkaishiMod.MOD_ID, path); }
}
