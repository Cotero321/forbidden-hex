package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.forbidden.brewing.WitchOvenRecipe;
import com.example.akaishi.forbidden.brewing.BrewingBlocks;
import com.example.akaishi.forbidden.brewing.BrewingIngredient;
import com.example.akaishi.forbidden.brewing.BrewingRecipes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;

final class WitchOvenCategory extends JeiCategory<WitchOvenRecipe> {
    private record InputKey(Item item, CompoundTag tag) {}
    private record Fallback(WitchOvenRecipe recipe, List<ItemStack> inputs) {
        WitchOvenRecipe group() {
            var ingredient = new BrewingIngredient(Ingredient.of(inputs.stream()), new CompoundTag());
            return new WitchOvenRecipe(recipe.id(), ingredient, recipe.result(), recipe.fume(),
                    recipe.cookingTicks(), recipe.fumeChance());
        }
    }

    WitchOvenCategory(IGuiHelper gui) {
        super(gui, ForbiddenHexJeiPlugin.OVEN, BrewingBlocks.OVEN.get(),
                BrewingBlocks.OVEN.get().getName(), 156, 56);
    }

    static List<WitchOvenRecipe> entries(Level level) {
        var manager = level.getRecipeManager();
        var entries = new ArrayList<>(manager.getAllRecipesFor(BrewingRecipes.OVEN.get()));
        entries.sort(Comparator.comparing(WitchOvenRecipe::id));
        var declaredIds = entries.stream().map(WitchOvenRecipe::id).collect(Collectors.toSet());
        var tried = new HashSet<InputKey>();
        var fallbacks = new TreeMap<ResourceLocation, Fallback>();
        for (var smelting : manager.getAllRecipesFor(RecipeType.SMELTING)) {
            for (var ingredient : smelting.getIngredients()) {
                for (var candidate : ingredient.getItems()) {
                    if (candidate.isEmpty() || !(candidate.isEdible() || candidate.is(ItemTags.LOGS))) continue;
                    if (!tried.add(new InputKey(candidate.getItem(), candidate.getTag()))) continue;

                    var input = candidate.copyWithCount(1);
                    WitchOvenRecipe.find(new SimpleContainer(input), level)
                            .filter(recipe -> !declaredIds.contains(recipe.id()))
                            .ifPresent(recipe -> fallbacks.computeIfAbsent(recipe.id(),
                                    id -> new Fallback(recipe, new ArrayList<>())).inputs().add(input));
                }
            }
        }
        fallbacks.values().stream().map(Fallback::group).forEach(entries::add);
        return entries;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, WitchOvenRecipe recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 5, 10).setStandardSlotBackground()
                .addItemStacks(displayStacks(recipe.input()));
        builder.addSlot(RecipeIngredientRole.OUTPUT, 105, 10).setOutputSlotBackground().addItemStack(recipe.result());
        var fume = recipe.fume();
        if (!fume.isEmpty()) {
            builder.addSlot(RecipeIngredientRole.INPUT, 29, 10).setStandardSlotBackground()
                    .addItemStack(new ItemStack(Items.GLASS_BOTTLE, fume.getCount()))
                    .addRichTooltipCallback((slot, tooltip) -> tooltip.add(text("fume_bottles")));
            builder.addSlot(RecipeIngredientRole.OUTPUT, 133, 10).setStandardSlotBackground().addItemStack(fume)
                    .addRichTooltipCallback((slot, tooltip) -> tooltip.add(text("base_chance", percent(recipe.fumeChance()))));
        }
    }

    @Override
    public void draw(WitchOvenRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        arrow.draw(graphics, 64, 9);
        label(graphics, text("oven_time", recipe.cookingTicks()), 5, 35);
        label(graphics, text("oven_fuel"), 5, 47);
    }
}
