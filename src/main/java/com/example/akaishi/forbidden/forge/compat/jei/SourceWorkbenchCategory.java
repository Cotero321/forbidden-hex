package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.altar.workbench.SourceCraftingRecipe;
import com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchContent;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class SourceWorkbenchCategory extends JeiCategory<SourceCrafting> {
    private static final int[][] RING = {{30, 3}, {50, 11}, {58, 31}, {50, 51},
            {30, 59}, {10, 51}, {2, 31}, {10, 11}};

    SourceWorkbenchCategory(IGuiHelper gui) {
        super(gui, ForbiddenHexJeiPlugin.SOURCE, SourceWorkbenchContent.BLOCK.get(),
                Component.translatable("block.forbidden_hex.source_workbench"), 156, 101);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, SourceCrafting recipe, IFocusGroup focuses) {
        Ingredient center;
        List<Ingredient> ring;
        if (recipe instanceof SourceCraftingRecipe workbench) {
            center = workbench.center();
            ring = workbench.ring();
        } else {
            // The upgrade serializer is shapeless. Its machine is the workbench's required center.
            ring = new ArrayList<>(recipe.getIngredients());
            center = ring.stream().filter(ingredient ->
                            Arrays.stream(ingredient.getItems()).anyMatch(recipe::acceptsCenter))
                    .findFirst().orElse(Ingredient.EMPTY);
            ring.remove(center);
        }
        builder.addSlot(RecipeIngredientRole.INPUT, 30, 31).setStandardSlotBackground().addIngredients(center);
        for (int index = 0; index < ring.size(); index++) {
            builder.addSlot(RecipeIngredientRole.INPUT, RING[index][0], RING[index][1])
                    .setStandardSlotBackground().addIngredients(ring.get(index));
        }
        var level = Minecraft.getInstance().level;
        if (level != null) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, 121, 31).setOutputSlotBackground()
                    .addItemStack(recipe.getResultItem(level.registryAccess()));
        }
    }

    @Override
    public void draw(SourceCrafting recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        arrow.draw(graphics, 82, 30);
        label(graphics, Component.translatable("gui.forbidden_hex.source_workbench.cost", sourcePoints(recipe.halfUnits())), 82, 55);
        var knowledge = recipe.knowledge();
        if (knowledge != null) {
            String path = knowledge.getPath();
            Component entry = Component.translatable("codex." + knowledge.getNamespace() + ".node."
                    + path.substring(path.lastIndexOf('/') + 1) + ".name");
            graphics.drawWordWrap(Minecraft.getInstance().font,
                    Component.translatable("gui.forbidden_hex.source_workbench.knowledge", entry), 2, 82, 152, 0x404040);
        }
    }
}
