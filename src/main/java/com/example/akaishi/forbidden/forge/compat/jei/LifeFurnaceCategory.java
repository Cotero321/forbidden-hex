package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

final class LifeFurnaceCategory extends JeiCategory<ItemStack> {
    LifeFurnaceCategory(IGuiHelper gui) {
        super(gui, ForbiddenHexJeiPlugin.LIFE_FURNACE, LifeFurnaceContent.BLOCK.get(),
                LifeFurnaceContent.BLOCK.get().getName(), 156, 65);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ItemStack output, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.OUTPUT, 123, 13).setOutputSlotBackground().addItemStack(output)
                .addRichTooltipCallback((slot, tooltip) -> tooltip.add(text("biomass_source_recorded")));
    }

    @Override
    public void draw(ItemStack output, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        label(graphics, text("biomass_living_mobs"), 8, 9);
        label(graphics, text("biomass_health", LifeFurnaceRules.HEALTH_PER_BIOMASS), 8, 21);
        label(graphics, text("biomass_energy_pulse", LifeFurnaceRules.ENERGY_PER_DAMAGE), 8, 43);
        label(graphics, text("biomass_interval", LifeFurnaceRules.DAMAGE_INTERVAL_TICKS), 8, 55);
    }
}
