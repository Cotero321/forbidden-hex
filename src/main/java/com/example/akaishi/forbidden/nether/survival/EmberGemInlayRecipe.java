package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.forbidden.item.ForbiddenMaterialItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

final class EmberGemInlayRecipe extends CustomRecipe {
    EmberGemInlayRecipe(ResourceLocation id, CraftingBookCategory category) { super(id, category); }

    private static ItemStack findTool(CraftingContainer grid) {
        ItemStack tool = ItemStack.EMPTY;
        boolean gem = false;
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ItemStack stack = grid.getItem(slot);
            if (stack.isEmpty()) continue;
            if (!gem && stack.is(ForbiddenMaterialItems.emberGem.get())) gem = true;
            else if (tool.isEmpty() && (stack.is(UpperMiningContent.PICKAXE.get()) || stack.is(UpperMiningContent.SWORD.get()))
                    && !UpperMiningContent.inlaid(stack)) tool = stack;
            else return ItemStack.EMPTY;
        }
        return gem ? tool : ItemStack.EMPTY;
    }

    @Override public boolean matches(CraftingContainer grid, Level level) { return !findTool(grid).isEmpty(); }

    @Override public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) {
        ItemStack tool = findTool(grid);
        if (tool.isEmpty()) return ItemStack.EMPTY;
        ItemStack inlaid = tool.copyWithCount(1);
        inlaid.getOrCreateTag().putBoolean(UpperMiningContent.INLAID, true);
        return inlaid;
    }

    @Override public boolean canCraftInDimensions(int width, int height) { return width * height >= 2; }
    @Override public RecipeSerializer<?> getSerializer() { return UpperMiningContent.GEM_INLAY.get(); }
}
