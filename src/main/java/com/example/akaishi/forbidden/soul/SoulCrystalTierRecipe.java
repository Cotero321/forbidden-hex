package com.example.akaishi.forbidden.soul;

import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.NonNullList;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;

import java.util.List;

/** Deterministic same-affinity crystal fusion: I+I -> II and II+II -> III. */
public final class SoulCrystalTierRecipe extends ShapelessRecipe implements SourceCrafting {
    public SoulCrystalTierRecipe(ResourceLocation id, String group) {
        super(id, group, CraftingBookCategory.MISC, new ItemStack(SoulContent.SOUL_CRYSTAL.get()),
                NonNullList.of(Ingredient.EMPTY, Ingredient.of(SoulContent.SOUL_CRYSTAL.get()),
                        Ingredient.of(SoulContent.SOUL_CRYSTAL.get())));
    }

    private SoulCrystalData.Data inputs(CraftingContainer grid) {
        ItemStack first = ItemStack.EMPTY;
        ItemStack second = ItemStack.EMPTY;
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ItemStack stack = grid.getItem(slot);
            if (stack.isEmpty()) continue;
            if (!stack.is(SoulContent.SOUL_CRYSTAL.get()) || stack.getCount() != 1) return null;
            if (first.isEmpty()) first = stack;
            else if (second.isEmpty()) second = stack;
            else return null;
        }
        if (first.isEmpty() || second.isEmpty()) return null;
        SoulCrystalData.Data a = SoulCrystalData.read(first.getTag() == null ? new net.minecraft.nbt.CompoundTag() : first.getTag());
        SoulCrystalData.Data b = SoulCrystalData.read(second.getTag() == null ? new net.minecraft.nbt.CompoundTag() : second.getTag());
        if (!a.hasAffinity() || a.neutralized() || a.affinity() != b.affinity() || b.neutralized()
                || a.resonanceTier() != b.resonanceTier() || a.resonanceTier() >= 3) return null;
        return a;
    }

    @Override public boolean matches(CraftingContainer container, Level level) { return inputs(container) != null; }

    @Override public ItemStack assemble(CraftingContainer container, RegistryAccess registryAccess) {
        SoulCrystalData.Data input = inputs(container);
        if (input == null) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(SoulContent.SOUL_CRYSTAL.get());
        SoulCrystalData.Data other = secondInput(container);
        SoulCrystalData.write(result.getOrCreateTag(), new SoulCrystalData.Data(
                SoulCrystalData.clampAlignment(input.alignment() + other.alignment()),
                input.resonanceTier() + 1, input.affinity(),
                SoulScoreLedger.merge(input.scores(), other.scores()), false, false));
        return result;
    }

    private SoulCrystalData.Data secondInput(CraftingContainer grid) {
        boolean skipped = false;
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ItemStack stack = grid.getItem(slot);
            if (stack.isEmpty()) continue;
            if (!skipped) { skipped = true; continue; }
            return SoulCrystalData.read(stack.getTag() == null ? new net.minecraft.nbt.CompoundTag() : stack.getTag());
        }
        throw new IllegalStateException("Validated soul crystal recipe lost its second input");
    }

    @Override public RecipeSerializer<?> getSerializer() { return SoulContent.TIER_SERIALIZER.get(); }
    @Override public net.minecraft.world.item.crafting.RecipeType<?> getType() { return SourceCrafting.super.getType(); }
    @Override public int halfUnits() { return 80; }
    @Override public ResourceLocation knowledge() { return SourceCrafting.key("soul_crystal"); }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean acceptsCenter(ItemStack stack) { return stack.is(SoulContent.SOUL_CRYSTAL.get()); }

    public static final class Serializer implements RecipeSerializer<SoulCrystalTierRecipe> {
        @Override public SoulCrystalTierRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new SoulCrystalTierRecipe(id, json.has("group") ? json.get("group").getAsString() : "");
        }
        @Override public SoulCrystalTierRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new SoulCrystalTierRecipe(id, buffer.readUtf());
        }
        @Override public void toNetwork(FriendlyByteBuf buffer, SoulCrystalTierRecipe recipe) { buffer.writeUtf(recipe.getGroup()); }
    }
}
