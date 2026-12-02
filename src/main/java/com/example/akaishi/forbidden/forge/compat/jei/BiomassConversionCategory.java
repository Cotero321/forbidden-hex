package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterBlockEntity;
import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterContent;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

final class BiomassConversionCategory extends JeiCategory<BiomassConversionCategory.Entry> {
    record Entry(ItemStack input, ItemStack output) {}

    BiomassConversionCategory(IGuiHelper gui) {
        super(gui, ForbiddenHexJeiPlugin.BIOMASS_CONVERSION, BiomassConverterContent.BLOCK.get(),
                BiomassConverterContent.BLOCK.get().getName(), 156, 78);
    }

    static List<Entry> entries() {
        return List.of(LifeFurnaceContent.BIOMASS.get(), LifeFurnaceContent.COMPRESSED_BIOMASS.get()).stream()
                .map(item -> new ItemStack(item, BiomassConverterBlockEntity.REQUIRED_INPUT))
                .map(input -> new Entry(input, BiomassConverterBlockEntity.resolveOutput(input))).toList();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Entry recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 31, 9).setStandardSlotBackground().addItemStack(recipe.input());
        builder.addSlot(RecipeIngredientRole.OUTPUT, 111, 9).setOutputSlotBackground().addItemStack(recipe.output());
    }

    @Override
    public void draw(Entry recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        arrow.draw(graphics, 65, 8);
        String cost = sourcePoints(BiomassConverterBlockEntity.SOURCE_ENERGY_HALF_UNITS);
        label(graphics, recipe.output().getHoverName(), 8, 33);
        label(graphics, Component.translatable("gui.forbidden_hex.source_workbench.cost", cost), 8, 45);
        label(graphics, text("processing_ticks", BiomassConverterBlockEntity.PROCESSING_TICKS), 8, 57);
        label(graphics, text("biomass_source_kept"), 8, 69);
    }
}
