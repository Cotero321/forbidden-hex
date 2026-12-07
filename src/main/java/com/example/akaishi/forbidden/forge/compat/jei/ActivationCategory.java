package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserBlockEntity;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserContent;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ActivationCategory extends JeiCategory<ActivationCategory.Entry> {
    record Entry(ResourceLocation id, ItemStack input, int biomassCost, ItemStack output) {}

    ActivationCategory(IGuiHelper gui) {
        super(gui, ForbiddenHexJeiPlugin.ACTIVATION, ActivationInfuserContent.BLOCK.get(),
                ActivationInfuserContent.BLOCK.get().getName(), 156, 57);
    }

    static List<Entry> entries() {
        var entries = new ArrayList<Entry>();
        var materials = FamiliarMaterialItems.definitions().values().stream()
                .sorted(Comparator.comparing(FamiliarMaterialItems.Definition::id)).toList();
        for (var material : materials) {
            var input = new ItemStack(material.item().get());
            int biomassCost = FamiliarMaterialItems.activationBiomassCost(input);
            if (biomassCost <= 0) continue;

            var output = FamiliarMaterialItems.activatedCopy(input);
            if (!output.isEmpty()) {
                var id = new ResourceLocation(AkaishiMod.MOD_ID, "activation_infuser/" + material.id());
                entries.add(new Entry(id, input, biomassCost, output));
            }
        }
        return entries;
    }

    @Override
    public ResourceLocation getRegistryName(Entry recipe) {
        return recipe.id();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Entry recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 8, 10).setStandardSlotBackground().addItemStack(recipe.input());
        builder.addSlot(RecipeIngredientRole.INPUT, 33, 10).setStandardSlotBackground()
                .addItemStack(new ItemStack(LifeFurnaceContent.BIOMASS.get(), recipe.biomassCost()));
        builder.addSlot(RecipeIngredientRole.OUTPUT, 106, 10).setOutputSlotBackground().addItemStack(recipe.output())
                .addRichTooltipCallback((slot, tooltip) -> tooltip.add(text("activated")));
    }

    @Override
    public void draw(Entry recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        arrow.draw(graphics, 65, 9);
        long halfUnits = ActivationInfuserBlockEntity.SOURCE_ENERGY_HALF_UNITS;
        label(graphics, Component.translatable("gui.forbidden_hex.source_workbench.cost", sourcePoints(halfUnits)), 8, 34);
        label(graphics, text("processing_ticks", ActivationInfuserBlockEntity.PROCESSING_TICKS), 8, 46);
        Component activated = text("activated");
        int width = Minecraft.getInstance().font.width(activated);
        label(graphics, activated, 114 - width / 2, 34);
    }
}
