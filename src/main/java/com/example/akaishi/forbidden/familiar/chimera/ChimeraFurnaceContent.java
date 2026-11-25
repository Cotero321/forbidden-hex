package com.example.akaishi.forbidden.familiar.chimera;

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

public final class ChimeraFurnaceContent {
    public static RegistrySupplier<Block> BLOCK;
    public static RegistrySupplier<Item> ITEM;
    public static RegistrySupplier<BlockEntityType<ChimeraFurnaceBlockEntity>> BLOCK_ENTITY;
    public static RegistrySupplier<MenuType<ChimeraFurnaceMenu>> MENU;
    private ChimeraFurnaceContent() { }
    @SuppressWarnings("unchecked")
    public static void register() {
        var manager = RegistrarManager.get(AkaishiMod.MOD_ID);
        BLOCK = manager.get(Registries.BLOCK).register(new ResourceLocation(AkaishiMod.MOD_ID, "chimera_furnace"), ChimeraFurnaceBlock::new);
        ITEM = manager.get(Registries.ITEM).register(new ResourceLocation(AkaishiMod.MOD_ID, "chimera_furnace"), () -> new BlockItem(BLOCK.get(), new Item.Properties()));
        BLOCK_ENTITY = manager.get(Registries.BLOCK_ENTITY_TYPE).register(new ResourceLocation(AkaishiMod.MOD_ID, "chimera_furnace"), () -> BlockEntityType.Builder.of(ChimeraFurnaceBlockEntity::new, BLOCK.get()).build(null));
        MenuType<ChimeraFurnaceMenu> menu = MenuRegistry.ofExtended((id, inv, buf) -> {
            buf.readBlockPos();
            return new ChimeraFurnaceMenu(id, inv, null);
        });
        MENU = (RegistrySupplier<MenuType<ChimeraFurnaceMenu>>) (Object) manager.get(Registries.MENU).register(new ResourceLocation(AkaishiMod.MOD_ID, "chimera_furnace"), () -> menu);
    }
}
