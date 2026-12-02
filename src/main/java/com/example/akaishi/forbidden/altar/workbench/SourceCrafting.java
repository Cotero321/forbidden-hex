package com.example.akaishi.forbidden.altar.workbench;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import org.jetbrains.annotations.Nullable;

public interface SourceCrafting extends Recipe<CraftingContainer> {
    int halfUnits();

    @Nullable ResourceLocation knowledge();

    default boolean acceptsCenter(ItemStack stack) { return !stack.isEmpty(); }

    @Override default RecipeType<?> getType() { return SourceWorkbenchContent.RECIPES.get(); }

    static ResourceLocation key(String node) {
        return new ResourceLocation("forbidden_hex", "codex/" + node);
    }
}
