package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.ForgeTier;
import net.minecraftforge.common.TierSortingRegistry;

import java.util.List;

public final class UpperMiningContent {
    public static RegistrySupplier<Block> EMBER_IRON_ORE, EMBER_GEM_ORE;
    public static RegistrySupplier<Item> RAW_EMBER_IRON, EMBER_IRON_INGOT, EMBER_CRYSTAL_DUST, PICKAXE, SWORD;
    static RegistrySupplier<RecipeSerializer<?>> GEM_INLAY;
    static final String INLAID = "forbidden_hex_ember_inlay";

    private UpperMiningContent() { }

    public static void register() {
        var manager = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID);
        Registrar<Block> blocks = manager.get(Registries.BLOCK);
        Registrar<Item> items = manager.get(Registries.ITEM);
        EMBER_IRON_ORE = AkaishiBlockRegistrar.registerMachineBlock(blocks, "ember_iron_ore",
                () -> new Block(oreProperties()));
        EMBER_GEM_ORE = AkaishiBlockRegistrar.registerMachineBlock(blocks, "ember_gem_ore",
                () -> new DropExperienceBlock(oreProperties(), UniformInt.of(2, 5)));
        RAW_EMBER_IRON = items.register(id("raw_ember_iron"), () -> new Item(new Item.Properties()));
        EMBER_IRON_INGOT = items.register(id("ember_iron_ingot"), () -> new Item(new Item.Properties()));
        EMBER_CRYSTAL_DUST = items.register(id("ember_crystal_dust"), () -> new Item(new Item.Properties()));
        Tier metal = TierSortingRegistry.registerTier(new ForgeTier(2, 300, 6.5F, 2.5F, 14,
                TagKey.create(Registries.BLOCK, id("needs_ember_iron_tool")), () -> Ingredient.of(EMBER_IRON_INGOT.get())),
                id("ember_iron"), List.of(Tiers.IRON), List.of(Tiers.DIAMOND));
        PICKAXE = items.register(id("ember_iron_pickaxe"), () -> new PickaxeItem(metal, 1, -2.8F, new Item.Properties()) {
            @Override public int getMaxDamage(ItemStack stack) { return toolDurability(stack); }
            @Override public void appendHoverText(ItemStack stack, Level level, List<Component> text, TooltipFlag flag) {
                text.add(inlayHint(stack));
            }
        });
        SWORD = items.register(id("ember_iron_sword"), () -> new SwordItem(metal, 3, -2.4F, new Item.Properties()) {
            @Override public int getMaxDamage(ItemStack stack) { return toolDurability(stack); }
            @Override public void appendHoverText(ItemStack stack, Level level, List<Component> text, TooltipFlag flag) {
                text.add(inlayHint(stack));
            }
        });
        GEM_INLAY = manager.get(Registries.RECIPE_SERIALIZER).register(id("ember_gem_inlay"),
                () -> new SimpleCraftingRecipeSerializer<>(EmberGemInlayRecipe::new));
    }

    private static BlockBehaviour.Properties oreProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).strength(3F, 3F)
                .sound(SoundType.NETHER_ORE).requiresCorrectToolForDrops();
    }

    private static ResourceLocation id(String path) { return new ResourceLocation(AkaishiForbiddenMod.MOD_ID, path); }

    static boolean inlaid(ItemStack stack) { return stack.hasTag() && stack.getTag().getBoolean(INLAID); }
    private static int toolDurability(ItemStack stack) { return inlaid(stack) ? 315 : 300; }
    private static Component inlayHint(ItemStack stack) {
        return Component.translatable(inlaid(stack) ? "item.forbidden_hex.ember_inlay.set" : "item.forbidden_hex.ember_inlay.hint")
                .withStyle(net.minecraft.ChatFormatting.GRAY);
    }

    public static void addMaterials(CreativeModeTab.Output output) {
        output.accept(EMBER_IRON_ORE.get());
        output.accept(EMBER_GEM_ORE.get());
        for (var item : List.of(RAW_EMBER_IRON, EMBER_IRON_INGOT, EMBER_CRYSTAL_DUST)) output.accept(item.get());
    }

    public static void addTools(CreativeModeTab.Output output) {
        output.accept(PICKAXE.get());
        output.accept(SWORD.get());
    }
}
