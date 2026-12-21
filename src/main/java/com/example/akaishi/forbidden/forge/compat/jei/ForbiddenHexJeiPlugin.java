package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.alchemy.AlchemyContent;
import com.example.akaishi.forbidden.alchemy.AlchemyContent.Kind;
import com.example.akaishi.forbidden.alchemy.AlchemyRecipe;
import com.example.akaishi.forbidden.alchemy.AlchemyUpgradeRecipe;
import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.altar.workbench.SourceCraftingRecipe;
import com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchContent;
import com.example.akaishi.forbidden.brewing.BrewingBlocks;
import com.example.akaishi.forbidden.brewing.BrewingFumeItem;
import com.example.akaishi.forbidden.brewing.BrewingItems;
import com.example.akaishi.forbidden.brewing.WitchOvenRecipe;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserContent;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterContent;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceContent;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.ingredients.subtypes.IIngredientSubtypeInterpreter;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IExtraIngredientRegistration;
import mezz.jei.api.registration.IModIngredientRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Comparator;
import java.util.List;

@JeiPlugin
public final class ForbiddenHexJeiPlugin implements IModPlugin {
    private JeiIdentification identification;
    private static final ResourceLocation UID = new ResourceLocation(AkaishiMod.MOD_ID, "jei");
    static final RecipeType<SourceCrafting> SOURCE = RecipeType.create(AkaishiMod.MOD_ID, "source_workbench", SourceCrafting.class);
    static final RecipeType<AlchemyRecipe> CRUSHING = RecipeType.create(AkaishiMod.MOD_ID, "crushing", AlchemyRecipe.class);
    static final RecipeType<AlchemyRecipe> DISTILLING = RecipeType.create(AkaishiMod.MOD_ID, "distilling", AlchemyRecipe.class);
    static final RecipeType<WitchOvenRecipe> OVEN = RecipeType.create(AkaishiMod.MOD_ID, "witch_oven", WitchOvenRecipe.class);
    static final RecipeType<ActivationCategory.Entry> ACTIVATION = RecipeType.create(
            AkaishiMod.MOD_ID, "activation_infuser", ActivationCategory.Entry.class);
    static final RecipeType<TransmutationCategory.Entry> TRANSMUTATION = RecipeType.create(
            AkaishiMod.MOD_ID, "source_transmutation_furnace", TransmutationCategory.Entry.class);
    static final RecipeType<ItemStack> LIFE_FURNACE = RecipeType.create(AkaishiMod.MOD_ID, "life_furnace", ItemStack.class);
    static final RecipeType<BiomassConversionCategory.Entry> BIOMASS_CONVERSION = RecipeType.create(
            AkaishiMod.MOD_ID, "biomass_converter", BiomassConversionCategory.Entry.class);

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerIngredients(IModIngredientRegistration registration) {
        registration.register(UnidentifiedMaterial.TYPE, List.of(),
                new UnidentifiedMaterial.Helper(), new UnidentifiedMaterial.Renderer());
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        if (identification != null) onRuntimeUnavailable();
        identification = new JeiIdentification(runtime);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @Override
    public void onRuntimeUnavailable() {
        if (identification != null) {
            MinecraftForge.EVENT_BUS.unregister(this);
            identification = null;
        }
    }

    @SubscribeEvent
    public void updateIdentification(TickEvent.ClientTickEvent event) {
        if (identification != null) identification.tick(event);
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(BrewingItems.FUME.get(), (stack, context) -> {
            var kind = BrewingFumeItem.kind(stack);
            return kind == null ? "" : kind.toString();
        });
        for (var material : FamiliarMaterialItems.definitions().values()) {
            registration.registerSubtypeInterpreter(material.item().get(), (stack, context) ->
                    FamiliarMaterialItems.isActivated(stack) ? "activated" : IIngredientSubtypeInterpreter.NONE);
        }
    }

    @Override
    public void registerExtraIngredients(IExtraIngredientRegistration registration) {
        registration.addExtraItemStacks(ActivationCategory.entries().stream()
                .map(ActivationCategory.Entry::output).toList());
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
                new SourceWorkbenchCategory(gui),
                new AlchemyCategory(gui, CRUSHING, machine(Kind.MANUAL_CRUSHER), "crushing"),
                new AlchemyCategory(gui, DISTILLING, machine(Kind.DISTILLER), "distilling"),
                new WitchOvenCategory(gui),
                new ActivationCategory(gui),
                new TransmutationCategory(gui),
                new LifeFurnaceCategory(gui),
                new BiomassConversionCategory(gui));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        var manager = level.getRecipeManager();
        registration.addRecipes(SOURCE, manager.getAllRecipesFor(SourceWorkbenchContent.RECIPES.get()).stream()
                .filter(recipe -> recipe instanceof SourceCraftingRecipe || recipe instanceof AlchemyUpgradeRecipe)
                .sorted(Comparator.comparing(Recipe::getId))
                .toList());

        var alchemy = manager.getAllRecipesFor(AlchemyContent.RECIPES.get()).stream()
                .sorted(Comparator.comparing(AlchemyRecipe::id))
                .toList();
        registration.addRecipes(CRUSHING, alchemy.stream()
                .filter(recipe -> recipe.forMachine(Kind.MANUAL_CRUSHER, recipe.mode())).toList());
        registration.addRecipes(DISTILLING, alchemy.stream()
                .filter(recipe -> recipe.forMachine(Kind.DISTILLER, recipe.mode())).toList());
        registration.addRecipes(OVEN, WitchOvenCategory.entries(level));
        registration.addRecipes(ACTIVATION, ActivationCategory.entries());
        registration.addRecipes(TRANSMUTATION, TransmutationCategory.entries(registration.getIngredientManager().getAllItemStacks()));
        registration.addRecipes(LIFE_FURNACE, List.of(new ItemStack(LifeFurnaceContent.BIOMASS.get())));
        registration.addRecipes(BIOMASS_CONVERSION, BiomassConversionCategory.entries());
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalysts(SOURCE, SourceWorkbenchContent.BLOCK.get());
        registration.addRecipeCatalysts(CRUSHING, machine(Kind.MANUAL_CRUSHER), machine(Kind.SOURCE_CRUSHER));
        registration.addRecipeCatalysts(DISTILLING, machine(Kind.DISTILLER), machine(Kind.SOURCE_DISTILLER));
        registration.addRecipeCatalysts(OVEN, BrewingBlocks.OVEN.get());
        registration.addRecipeCatalysts(ACTIVATION, ActivationInfuserContent.BLOCK.get());
        registration.addRecipeCatalysts(TRANSMUTATION, SourceTransmutationFurnaceContent.BLOCK.get());
        registration.addRecipeCatalysts(LIFE_FURNACE, LifeFurnaceContent.BLOCK.get());
        registration.addRecipeCatalysts(BIOMASS_CONVERSION, BiomassConverterContent.BLOCK.get());
    }

    private static Block machine(Kind kind) {
        return AlchemyContent.BLOCKS.get(kind).get();
    }
}
