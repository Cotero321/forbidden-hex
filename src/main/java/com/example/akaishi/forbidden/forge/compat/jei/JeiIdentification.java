package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.alchemy.AlchemyRecipe;
import com.example.akaishi.forbidden.brewing.WitchOvenRecipe;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import com.example.akaishi.forbidden.forge.client.ClientCodexIdentityState;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import com.example.akaishi.forbidden.wand.WandPartItem;
import com.example.akaishi.forbidden.forge.client.codex.CodexIdentification;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Owns only the entries removed by this integration, for the lifetime of one JEI runtime. */
final class JeiIdentification {
    private final IJeiRuntime runtime;
    private final List<Material> materials = new ArrayList<>();
    private final List<RecipeGroup<?>> recipes = new ArrayList<>();
    private long revision = Long.MIN_VALUE;

    private enum State { HIDDEN, OBSERVED, IDENTIFIED }

    private static final class Material {
        final UnidentifiedMaterial alias;
        State state = State.IDENTIFIED;

        Material(UnidentifiedMaterial alias) { this.alias = alias; }
    }

    JeiIdentification(IJeiRuntime runtime) {
        this.runtime = runtime;
        var manager = runtime.getIngredientManager();
        var helper = manager.getIngredientHelper(VanillaTypes.ITEM_STACK);
        for (ItemStack stack : manager.getAllItemStacks()) {
            if (tracked(stack)) {
                materials.add(new Material(UnidentifiedMaterial.of(stack, helper.getUniqueId(stack, UidContext.Ingredient))));
            }
        }
        runtime.getJeiHelpers().getAllRecipeTypes().forEach(this::collect);
        refresh();
    }

    void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && CodexIdentification.revision() != revision) refresh();
    }

    private void refresh() {
        revision = CodexIdentification.revision();
        var hide = new ArrayList<ItemStack>();
        var show = new ArrayList<ItemStack>();
        var showAliases = new ArrayList<UnidentifiedMaterial>();
        var hideAliases = new ArrayList<UnidentifiedMaterial>();
        for (Material material : materials) {
            ItemStack stack = material.alias.specimen();
            State next = state(stack);
            if (next == material.state) continue;
            if (material.state == State.IDENTIFIED) hide.add(stack);
            if (material.state == State.OBSERVED) hideAliases.add(material.alias);
            if (next == State.IDENTIFIED) show.add(stack);
            if (next == State.OBSERVED) showAliases.add(material.alias);
            material.state = next;
        }
        var ingredients = runtime.getIngredientManager();
        if (!hide.isEmpty()) ingredients.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, hide);
        if (!hideAliases.isEmpty()) ingredients.removeIngredientsAtRuntime(UnidentifiedMaterial.TYPE, hideAliases);
        if (!show.isEmpty()) ingredients.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, show);
        if (!showAliases.isEmpty()) ingredients.addIngredientsAtRuntime(UnidentifiedMaterial.TYPE, showAliases);
        for (var group : recipes) group.refresh(runtime.getRecipeManager());
    }

    private <T> void collect(RecipeType<T> type) {
        var entries = new ArrayList<RecipeGate<T>>();
        var manager = runtime.getRecipeManager();
        manager.createRecipeLookup(type).get().forEach(recipe -> {
            var chapter = chapter(type, recipe);
            var slots = materialSlots(recipe);
            if (chapter != null || !slots.isEmpty()) entries.add(new RecipeGate<>(recipe, chapter, slots));
        });
        if (!entries.isEmpty()) recipes.add(new RecipeGroup<>(type, entries));
    }

    private static ResourceLocation chapter(RecipeType<?> type, Object recipe) {
        if (recipe instanceof SourceCrafting source && source.knowledge() != null) {
            ResourceLocation key = source.knowledge();
            return new ResourceLocation(key.getNamespace(), key.getPath().replaceFirst("^codex/", ""));
        }
        if (!type.getUid().getNamespace().equals(AkaishiMod.MOD_ID)) return null;
        String path = switch (type.getUid().getPath()) {
            case "activation_infuser" -> "familiar";
            case "source_transmutation_furnace", "biomass_converter" -> "transmutation";
            case "life_furnace" -> "life_fusion";
            case "witch_oven" -> "oven";
            case "crushing" -> "crushing";
            case "distilling" -> "distilling";
            default -> null;
        };
        return path == null ? null : new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    private static WandPartCatalog.Entry materialOfPart(ItemStack stack) {
        return stack.getItem() instanceof WandPartItem part ? WandPartCatalog.get(part.def().id()) : null;
    }

    private static State state(ItemStack stack) {
        var part = materialOfPart(stack);
        if (part != null) {
            return ClientCodexIdentityState.identified(part.materialItem(), part.activated()) ? State.IDENTIFIED : State.HIDDEN;
        }
        if (CodexIdentification.identified(stack)) return State.IDENTIFIED;
        return CodexIdentification.encountered(stack) ? State.OBSERVED : State.HIDDEN;
    }

    private static boolean tracked(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var part = materialOfPart(stack);
        String material = part == null ? BuiltInRegistries.ITEM.getKey(stack.getItem()).toString() : part.materialItem();
        return CodexMaterials.requiresChapter(material);
    }

    private static List<List<ItemStack>> materialSlots(Object recipe) {
        var slots = new ArrayList<List<ItemStack>>();
        if (recipe instanceof AlchemyRecipe alchemy) {
            slots.add(JeiCategory.displayStacks(alchemy.input()));
            if (alchemy.reagent() != null) slots.add(JeiCategory.displayStacks(alchemy.reagent()));
            for (var output : alchemy.outputs()) slots.add(List.of(output.stack()));
        } else if (recipe instanceof WitchOvenRecipe oven) {
            slots.add(JeiCategory.displayStacks(oven.input()));
            slots.add(List.of(oven.result()));
            slots.add(List.of(oven.fume()));
        } else if (recipe instanceof Recipe<?> crafting && Minecraft.getInstance().level != null) {
            slots.add(List.of(crafting.getResultItem(Minecraft.getInstance().level.registryAccess())));
            for (var ingredient : crafting.getIngredients()) slots.add(Arrays.asList(ingredient.getItems()));
        } else if (recipe instanceof TransmutationCategory.Entry transmutation) {
            slots.addAll(transmutation.inputs());
            slots.add(List.of(transmutation.output()));
        } else if (recipe instanceof ActivationCategory.Entry activation) {
            slots.add(List.of(activation.input()));
            slots.add(List.of(activation.output()));
        } else if (recipe instanceof BiomassConversionCategory.Entry conversion) {
            slots.add(List.of(conversion.input()));
            slots.add(List.of(conversion.output()));
        } else if (recipe instanceof ItemStack stack) {
            slots.add(List.of(stack));
        }
        return slots.stream().filter(slot -> !slot.isEmpty() && slot.stream().allMatch(JeiIdentification::tracked)).toList();
    }

    private static final class RecipeGate<T> {
        final T recipe;
        final ResourceLocation chapter;
        final List<List<ItemStack>> materials;
        boolean hidden;

        RecipeGate(T recipe, ResourceLocation chapter, List<List<ItemStack>> materials) {
            this.recipe = recipe;
            this.chapter = chapter;
            this.materials = materials;
        }

        boolean allowed() {
            return (chapter == null || CodexIdentification.learned(chapter))
                    && materials.stream().allMatch(slot -> slot.stream().anyMatch(stack -> state(stack) == State.IDENTIFIED));
        }
    }

    private record RecipeGroup<T>(RecipeType<T> type, List<RecipeGate<T>> entries) {
        void refresh(IRecipeManager manager) {
            var hide = new ArrayList<T>();
            var show = new ArrayList<T>();
            for (var entry : entries) {
                boolean hidden = !entry.allowed();
                if (hidden != entry.hidden) {
                    (hidden ? hide : show).add(entry.recipe);
                    entry.hidden = hidden;
                }
            }
            if (!hide.isEmpty()) manager.hideRecipes(type, hide);
            if (!show.isEmpty()) manager.unhideRecipes(type, show);
        }
    }
}
