package com.example.akaishi.forbidden.ember;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class EmberMineralContent {
    public static RegistrySupplier<Block> RED_FIRE_ESSENCE_ORE;
    public static RegistrySupplier<Item> RED_FIRE_ESSENCE;
    public static RegistrySupplier<Item> RESIN, ALLOY_SCRAP, CRYSTAL_CLUSTER, MOLTEN_NODULE;

    private EmberMineralContent() {}

    public static void register() {
        var manager = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID);
        RESIN = material("duskroot_resin");
        ALLOY_SCRAP = material("ancient_alloy_scrap");
        CRYSTAL_CLUSTER = material("magic_stone_cluster");
        MOLTEN_NODULE = material("molten_nodule");
        RED_FIRE_ESSENCE_ORE = AkaishiBlockRegistrar.registerMachineBlock(manager.get(Registries.BLOCK),
                "red_fire_essence_ore", () -> new DropExperienceBlock(
                        BlockBehaviour.Properties.copy(Blocks.DEEPSLATE_DIAMOND_ORE).requiresCorrectToolForDrops(),
                        UniformInt.of(2, 5)));
        RED_FIRE_ESSENCE = manager.get(Registries.ITEM).register(
                new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "red_fire_essence"), () -> new Item(new Item.Properties()));
    }

    private static RegistrySupplier<Item> material(String id) {
        return RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.ITEM).register(
                new ResourceLocation(AkaishiForbiddenMod.MOD_ID, id), () -> new Item(new Item.Properties()));
    }
}
