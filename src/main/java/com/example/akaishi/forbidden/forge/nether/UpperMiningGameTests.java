package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.alchemy.AlchemyMaterials;
import com.example.akaishi.forbidden.alchemy.AlchemyRecipe;
import com.example.akaishi.forbidden.item.ForbiddenMaterialItems;
import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class UpperMiningGameTests {
    private UpperMiningGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void emberToolsKeepUpgradesAndMiningTier(GameTestHelper h) {
        var level = h.getLevel();
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, 2, 2);
        for (Item item : new Item[]{UpperMiningContent.PICKAXE.get(), UpperMiningContent.SWORD.get()}) {
            var original = new ItemStack(item);
            original.setDamageValue(129);
            original.setHoverName(Component.literal("Ember"));
            original.enchant(Enchantments.UNBREAKING, 2);
            grid.setItem(1, original);
            grid.setItem(2, new ItemStack(ForbiddenMaterialItems.emberGem.get()));
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
            var result = recipe.assemble(grid, level.registryAccess());
            h.assertTrue(original.getMaxDamage() == 300 && result.is(item) && result.getMaxDamage() == 315
                    && result.getDamageValue() == 129 && result.getHoverName().equals(original.getHoverName())
                    && result.getEnchantmentLevel(Enchantments.UNBREAKING) == 2, "Inlay lost original tool data");
            grid.setItem(1, result);
            h.assertTrue(!recipe.matches(grid, level), "Second inlay accepted");
        }
        var pick = new ItemStack(UpperMiningContent.PICKAXE.get());
        var stone = new ItemStack(Items.STONE_PICKAXE);
        var ironOre = UpperMiningContent.EMBER_IRON_ORE.get();
        var gemOre = UpperMiningContent.EMBER_GEM_ORE.get();
        h.assertTrue(stone.isCorrectToolForDrops(ironOre.defaultBlockState()) && !stone.isCorrectToolForDrops(gemOre.defaultBlockState())
                && pick.isCorrectToolForDrops(gemOre.defaultBlockState())
                && !pick.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState()), "Ore or tool tier exceeded iron");
        var silk = pick.copy();
        silk.enchant(Enchantments.SILK_TOUCH, 1);
        checkDrop(h, ironOre, pick, UpperMiningContent.RAW_EMBER_IRON.get());
        checkDrop(h, gemOre, pick, ForbiddenMaterialItems.emberGem.get());
        checkDrop(h, ironOre, silk, ironOre.asItem());
        checkDrop(h, gemOre, silk, gemOre.asItem());
        h.succeed();
    }

    private static void checkDrop(GameTestHelper h, Block ore, ItemStack pick, Item expected) {
        var drops = Block.getDrops(ore.defaultBlockState(), h.getLevel(), h.absolutePos(BlockPos.ZERO), null, null, pick);
        h.assertTrue(drops.size() == 1 && drops.get(0).is(expected) && drops.get(0).getCount() == 1, "Wrong " + ore + " loot " + drops);
    }

    @GameTest(template = "brewing_empty")
    public static void emberRefiningAndSalvage(GameTestHelper h) {
        for (String mode : new String[]{"coarse", "fine"}) {
            var gem = recipe(h, "ember_gem_" + mode);
            var products = gem.products(1, h.getLevel().random, false);
            h.assertTrue(gem.input().test(new ItemStack(ForbiddenMaterialItems.emberGem.get()))
                    && products.get(0).is(UpperMiningContent.EMBER_CRYSTAL_DUST.get()) && products.get(0).getCount() == 2, "Gem dust yield");
            for (Item tool : new Item[]{Items.IRON_PICKAXE, Items.IRON_SWORD}) {
                var stack = new ItemStack(tool);
                stack.setDamageValue(stack.getMaxDamage() - 1);
                stack.enchant(Enchantments.UNBREAKING, 1);
                boolean pick = tool == Items.IRON_PICKAXE;
                var salvage = recipe(h, (pick ? "salvage_iron_pickaxe_" : "salvage_iron_sword_") + mode);
                var dust = salvage.products(1, h.getLevel().random, false).get(0);
                h.assertTrue(salvage.input().test(stack) && dust.is(AlchemyMaterials.item("tiny_iron_dust"))
                        && dust.getCount() == (pick ? 2 : 1), "Damaged tool salvage");
            }
        }
        var raw = recipe(h, "raw_ember_iron_fine").products(1, h.getLevel().random, false);
        h.assertTrue(raw.get(0).is(AlchemyMaterials.item("fine_iron_dust")) && raw.get(0).getCount() == 2
                && raw.get(1).is(AlchemyMaterials.item("tiny_hematite_dust")) && raw.get(1).getCount() == 1, "Raw iron dust/refining");
        var refining = recipe(h, "refine_deflagration").reagent();
        h.assertTrue(refining.test(new ItemStack(UpperMiningContent.EMBER_CRYSTAL_DUST.get()))
                && refining.test(new ItemStack(AlchemyMaterials.item("fine_sulfur_dust"))), "Deflagration reagent alternatives");
        h.succeed();
    }

    private static AlchemyRecipe recipe(GameTestHelper h, String path) {
        return (AlchemyRecipe) h.getLevel().getRecipeManager().byKey(new ResourceLocation("forbidden_hex", "alchemy/" + path)).orElseThrow();
    }
}
