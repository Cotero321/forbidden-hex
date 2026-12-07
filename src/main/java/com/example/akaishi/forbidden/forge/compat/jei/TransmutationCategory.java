package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.transmutation.TransmutationEnergyTiers;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceBlockEntity;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceContent;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

final class TransmutationCategory extends JeiCategory<TransmutationCategory.Entry> {
    record Entry(ResourceLocation id, List<List<ItemStack>> inputs, ItemStack output, TransmutationEnergyTiers cost,
                 boolean generic) {}

    TransmutationCategory(IGuiHelper gui) {
        super(gui, ForbiddenHexJeiPlugin.TRANSMUTATION, SourceTransmutationFurnaceContent.BLOCK.get(),
                SourceTransmutationFurnaceContent.BLOCK.get().getName(), 156, 94);
    }

    static List<Entry> entries(Collection<ItemStack> knownStacks) {
        var entries = new ArrayList<Entry>();
        for (var recipe : SourceTransmutationFurnaceBlockEntity.fixedRecipes()) {
            var inputs = recipe.inputs();
            var output = recipe.output();
            if (!inputs.isEmpty() && inputs.stream().noneMatch(ItemStack::isEmpty) && !output.isEmpty()) {
                var id = id(BuiltInRegistries.ITEM.getKey(output.getItem()).getPath());
                entries.add(new Entry(id, inputs.stream().map(List::of).toList(), output, recipe.cost(), false));
            }
        }
        var eligible = knownStacks.stream().filter(SourceTransmutationFurnaceBlockEntity::isAllowedGenericInput)
                .map(stack -> stack.copyWithCount(1)).toList();
        var stone = SourceTransmutationFurnaceBlockEntity.philosopherStone();
        if (!eligible.isEmpty() && !stone.isEmpty()) {
            entries.add(new Entry(id("raw_gold"), List.of(eligible, List.of(stone)), new ItemStack(Items.RAW_GOLD),
                    SourceTransmutationFurnaceBlockEntity.GENERIC_COST, true));
        }
        return entries;
    }

    private static ResourceLocation id(String output) {
        return new ResourceLocation(AkaishiMod.MOD_ID, "source_transmutation/" + output);
    }

    @Override
    public ResourceLocation getRegistryName(Entry recipe) {
        return recipe.id();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Entry recipe, IFocusGroup focuses) {
        for (int index = 0; index < recipe.inputs().size(); index++) {
            var slot = builder.addSlot(RecipeIngredientRole.INPUT, 8 + index % 3 * 20, 9 + index / 3 * 20)
                    .setStandardSlotBackground().addItemStacks(recipe.inputs().get(index));
            slot.addRichTooltipCallback((view, tooltip) -> view.getDisplayedItemStack().ifPresent(stack -> {
                if (SourceTransmutationFurnaceBlockEntity.isPhilosopher(stack)) {
                    tooltip.add(text("transmutation_catalyst"));
                } else if (FamiliarMaterialItems.isActivated(stack)) {
                    tooltip.add(text("activated"));
                } else if (recipe.generic()) {
                    tooltip.add(text("transmutation_any_input"));
                }
            }));
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, 119, 29).setOutputSlotBackground().addItemStack(recipe.output());
    }

    @Override
    public void draw(Entry recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        arrow.draw(graphics, 75, 28);
        if (recipe.generic()) label(graphics, text("transmutation_any_input"), 8, 46);
        label(graphics, Component.translatable("gui.forbidden_hex.source_workbench.cost", sourcePoints(recipe.cost().halfUnits())), 8, 68);
        label(graphics, text("processing_ticks", recipe.cost().processingTicks()), 8, 80);
    }
}
