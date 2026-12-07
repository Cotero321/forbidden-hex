package com.example.akaishi.forbidden.altar.workbench;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public interface SourceCrafting extends Recipe<CraftingContainer> {
    int halfUnits();

    @Nullable ResourceLocation knowledge();

    default boolean acceptsCenter(ItemStack stack) { return !stack.isEmpty(); }

    default DisplayInputs displayInputs() {
        if (this instanceof SourceCraftingRecipe recipe) {
            return new DisplayInputs(recipe.center(), recipe.ring());
        }
        List<Ingredient> ring = new ArrayList<>(getIngredients());
        for (int index = 0; index < ring.size(); index++) {
            if (Arrays.stream(ring.get(index).getItems()).anyMatch(this::acceptsCenter)) {
                Ingredient center = ring.remove(index);
                return new DisplayInputs(center, List.copyOf(ring));
            }
        }
        return new DisplayInputs(Ingredient.EMPTY, List.copyOf(ring));
    }

    record DisplayInputs(Ingredient center, List<Ingredient> ring) {}

    @Override default RecipeType<?> getType() { return SourceWorkbenchContent.RECIPES.get(); }

    static ResourceLocation key(String node) {
        return new ResourceLocation("forbidden_hex", "codex/" + node);
    }
}
