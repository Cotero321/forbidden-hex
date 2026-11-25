package com.example.akaishi.forbidden.familiar.refit;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public final class FamiliarRefitterContent {
    public static final ResourceLocation ID = new ResourceLocation(AkaishiMod.MOD_ID, "familiar_refitter");
    public static RegistrySupplier<Block> BLOCK;
    public static RegistrySupplier<Item> ITEM;
    public static RegistrySupplier<MenuType<FamiliarRefitterMenu>> MENU;

    private FamiliarRefitterContent() { }

    @SuppressWarnings("unchecked")
    public static void register() {
        var manager = RegistrarManager.get(AkaishiMod.MOD_ID);
        BLOCK = manager.get(Registries.BLOCK).register(ID, FamiliarRefitterBlock::new);
        ITEM = manager.get(Registries.ITEM).register(ID, () -> new BlockItem(BLOCK.get(), new Item.Properties()));
        MenuType<FamiliarRefitterMenu> menu = MenuRegistry.ofExtended((id, inventory, buffer) ->
                new FamiliarRefitterMenu(id, inventory, ContainerLevelAccess.NULL));
        MENU = (RegistrySupplier<MenuType<FamiliarRefitterMenu>>) (Object) manager.get(Registries.MENU)
                .register(ID, () -> menu);
    }
}
