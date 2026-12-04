package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.forbidden.alchemy.AlchemyRecipe;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

final class AlchemyCategory extends JeiCategory<AlchemyRecipe> {
    AlchemyCategory(IGuiHelper gui, RecipeType<AlchemyRecipe> type, ItemLike machine, String name) {
        super(gui, type, machine, text(name), 156, 65);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, AlchemyRecipe recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 3, 14).setStandardSlotBackground()
                .addItemStacks(displayStacks(recipe.input()));
        if (recipe.reagent() != null) {
            builder.addSlot(RecipeIngredientRole.INPUT, 23, 14).setStandardSlotBackground()
                    .addItemStacks(displayStacks(recipe.reagent()));
        }
        if (recipe.bottles() > 0) {
            builder.addSlot(RecipeIngredientRole.INPUT, 43, 14).setStandardSlotBackground()
                    .addItemStack(new ItemStack(Items.GLASS_BOTTLE, recipe.bottles()));
        }
        for (int index = 0; index < recipe.outputs().size(); index++) {
            var yield = recipe.outputs().get(index);
            var stack = yield.stack();
            int fixedCount = yield.min() * recipe.equivalents();
            if (yield.chance() == 1 && yield.min() == yield.max() && fixedCount <= stack.getMaxStackSize()) {
                stack.setCount(fixedCount);
            }
            String amount = yield.min() == yield.max() ? Integer.toString(yield.min()) : yield.min() + "–" + yield.max();
            builder.addSlot(RecipeIngredientRole.OUTPUT, 107 + index % 2 * 22, 4 + index / 2 * 22)
                    .setStandardSlotBackground().addItemStack(stack)
                    .addRichTooltipCallback((slot, tooltip) ->
                            tooltip.add(text("yield", amount, percent(yield.chance()))));
        }
    }

    @Override
    public void draw(AlchemyRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        arrow.draw(graphics, 71, 13);
        if (recipe.process().equals("crushing")) {
            label(graphics, text(recipe.mode() == 0 ? "coarse" : "fine"), 3, 45);
        } else {
            label(graphics, text(recipe.process().equals("refining") ? "refine_heat" : "distill_heat"), 3, 45);
        }
        if (recipe.equivalents() > 1) {
            label(graphics, text("rolls", recipe.equivalents()), 3, 55);
        }
    }
}
