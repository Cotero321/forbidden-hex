package com.example.akaishi.forbidden.altar.workbench;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.RecipeMatcher;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public record SourceCraftingRecipe(ResourceLocation id, Ingredient center, List<Ingredient> ring,
                                  ItemStack result, int halfUnits, @Nullable ResourceLocation knowledge)
        implements SourceCrafting {

    @Override public boolean matches(CraftingContainer grid, Level level) {
        if (grid.getContainerSize() != SourceWorkbenchMenu.INPUTS || !acceptsCenter(grid.getItem(0))) return false;
        List<ItemStack> inputs = new ArrayList<>();
        for (int i = 1; i < grid.getContainerSize(); i++) {
            ItemStack input = grid.getItem(i);
            if (!input.isEmpty()) inputs.add(input);
        }
        return inputs.size() == ring.size() && (inputs.isEmpty() || RecipeMatcher.findMatches(inputs, ring) != null);
    }

    @Override public boolean acceptsCenter(ItemStack stack) { return center.test(stack); }
    @Override public boolean canCraftInDimensions(int width, int height) { return width * height >= 1 + ring.size(); }
    @Override public ResourceLocation getId() { return id; }
    @Override public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) { return result.copy(); }
    @Override public ItemStack getResultItem(RegistryAccess registries) { return result.copy(); }
    @Override public RecipeSerializer<?> getSerializer() { return SourceWorkbenchContent.SERIALIZER.get(); }
    @Override public boolean isSpecial() { return true; }

    @Override public NonNullList<Ingredient> getIngredients() {
        var ingredients = NonNullList.<Ingredient>create();
        ingredients.add(center);
        ingredients.addAll(ring);
        return ingredients;
    }

    public static final class Serializer implements RecipeSerializer<SourceCraftingRecipe> {
        @Override public SourceCraftingRecipe fromJson(ResourceLocation id, JsonObject json) {
            Ingredient center = Ingredient.fromJson(GsonHelper.getNonNull(json, "center"));
            List<Ingredient> ring = new ArrayList<>();
            for (var element : GsonHelper.getAsJsonArray(json, "ingredients")) ring.add(Ingredient.fromJson(element));
            int cost = json.has("source_cost") ? GsonHelper.getAsInt(json, "source_cost")
                    : Math.multiplyExact(2, GsonHelper.getAsInt(json, "source"));
            ResourceLocation key = json.has("knowledge") ? new ResourceLocation(GsonHelper.getAsString(json, "knowledge")) : null;
            ItemStack result = ShapedRecipe.itemStackFromJson(GsonHelper.getAsJsonObject(json, "result"));
            if (ring.size() > 8 || cost <= 0 || result.isEmpty() || result.getCount() > result.getMaxStackSize()) {
                throw new JsonParseException("Invalid source workbench recipe " + id);
            }
            return new SourceCraftingRecipe(id, center, List.copyOf(ring), result, cost, key);
        }

        @Override public SourceCraftingRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            Ingredient center = Ingredient.fromNetwork(buf);
            List<Ingredient> ring = buf.readList(Ingredient::fromNetwork);
            return new SourceCraftingRecipe(id, center, List.copyOf(ring), buf.readItem(), buf.readVarInt(),
                    buf.readNullable(FriendlyByteBuf::readResourceLocation));
        }

        @Override public void toNetwork(FriendlyByteBuf buf, SourceCraftingRecipe recipe) {
            recipe.center.toNetwork(buf);
            buf.writeCollection(recipe.ring, (wire, part) -> part.toNetwork(wire));
            buf.writeItem(recipe.result);
            buf.writeVarInt(recipe.halfUnits);
            buf.writeNullable(recipe.knowledge, FriendlyByteBuf::writeResourceLocation);
        }
    }
}
