package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.SourceAltarBlock;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure.Layout;
import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import com.example.akaishi.forbidden.wand.WandAssemblyRecipe;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import com.example.akaishi.forbidden.wand.WandPartItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

final class CodexSourceAltarPage {
    private static final String KEY = "gui.forbidden_hex.codex.held.source_altar.";
    private static final ResourceLocation CHAPTER = new ResourceLocation(AkaishiMod.MOD_ID, "source_energy");
    private static final ResourceLocation RECIPE =
            new ResourceLocation(AkaishiMod.MOD_ID, "forbidden_hex_source_altar");
    private static final int INK = CodexHeldPages.INK;
    private static final int SLOT = 0x427C6048;
    private static final int SLOT_FILL = 0x26FFF2C9;
    private static final int[][] SOURCE_RING = {{27, 45}, {40, 51}, {46, 64}, {40, 77},
            {27, 83}, {14, 77}, {8, 64}, {14, 51}};
    private static SourceCrafting assembly;
    private static Set<String> assemblyMaterials;
    private static SourceCrafting.DisplayInputs assemblyInputs;

    private CodexSourceAltarPage() {
    }

    static boolean applies(CodexHeldIndex.Entry entry) {
        return entry.state().readable() && CHAPTER.equals(entry.node().id());
    }

    static boolean isOpen(CodexHeldNav.View view) {
        if (view.level() != CodexHeldNav.Level.BODY) {
            return false;
        }
        var entry = CodexHeldIndex.entry(view.volume(), view.entry());
        return applies(entry) && view.page() == CodexHeldPages.textSpreads(entry);
    }

    static List<BlockPos> members(Layout layout) {
        return SourceAltarBlock.PART.getPossibleValues().stream().sorted().map(layout::member).toList();
    }

    static BlockState altarState() {
        return SourceAltarContent.SOURCE_ALTAR.get().defaultBlockState();
    }

    static void draw(CodexHeldPages.Page page, int index) {
        if (index % 2 == 0) {
            page.center(text("title"), 8, 1.05f, INK);
            float y = page.wrap(text("quote"), 6, 26, 68, 74, 0.65f, 7, INK, false);
            page.center(text("author"), y + 3, 0.62f, INK);
            page.wrap(text("addition"), 6, y + 18, 68, 119, 0.65f, 7, INK, false);
        } else {
            page.center(text("craft"), 5, 0.78f, INK);
            drawRecipe(page);
            page.center(text("projection"), 58, 0.75f, INK);
            drawPlan(page);
            page.center(Component.translatable(KEY + "key", CodexBookKeys.PROJECTION.getTranslatedKeyMessage()),
                    83, 0.59f, INK);
            page.wrap(text("placement"), 6, 93, 68, 120, 0.56f, 6, INK, false);
            page.center(text("warning"), 120, 0.58f, INK);
        }
        page.center(Component.translatable("gui.forbidden_hex.codex.held.page", index + 1),
                CodexHeldPages.FOOT, 0.5f, INK);
    }

    private static void drawRecipe(CodexHeldPages.Page page) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getRecipeManager().byKey(RECIPE).orElse(null) instanceof ShapedRecipe recipe)
                || recipe.getRecipeWidth() > 3 || recipe.getRecipeHeight() > 3) {
            page.center(text("recipe_unavailable"), 31, 0.62f, INK);
            return;
        }

        drawGrid(page, level, recipe, 0);
    }

    static void drawGrid(CodexHeldPages.Page page, ClientLevel level, CraftingRecipe recipe, float yOffset) {
        int width = recipe instanceof ShapedRecipe shaped ? shaped.getRecipeWidth() : 3;
        int height = recipe instanceof ShapedRecipe shaped ? shaped.getRecipeHeight() : 3;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                float x = 13 + column * 13;
                float y = yOffset + 20 + row * 13;
                slot(page, x, y, 12);
                int index = row * width + column;
                if (row < height && column < width && index < recipe.getIngredients().size()) {
                    drawIngredient(page, level, recipe.getIngredients().get(index), x, y);
                }
            }
        }

        drawResult(page, recipe.getResultItem(level.registryAccess()), 49, yOffset + 31);
    }

    static void drawSourceRing(CodexHeldPages.Page page, ClientLevel level, SourceCrafting recipe) {
        var inputs = visibleInputs(recipe);
        slot(page, 27, 64, 12);
        drawIngredient(page, level, inputs.center(), 27, 64);
        for (int index = 0; index < SOURCE_RING.length; index++) {
            int[] position = SOURCE_RING[index];
            slot(page, position[0], position[1], 12);
            if (index < inputs.ring().size()) {
                drawIngredient(page, level, inputs.ring().get(index), position[0], position[1]);
            }
        }
        drawResult(page, recipe.getResultItem(level.registryAccess()), 52, 64);
        int units = recipe.halfUnits();
        String cost = units / 2 + (units % 2 == 0 ? "" : ".5");
        page.center(Component.translatable("gui.forbidden_hex.source_workbench.cost", cost), 102, 0.65f, INK);
    }

    private static SourceCrafting.DisplayInputs visibleInputs(SourceCrafting recipe) {
        if (!(recipe instanceof WandAssemblyRecipe)) return recipe.displayInputs();
        Set<String> seen = CodexHeldIndex.materials();
        if (assembly != recipe || assemblyMaterials != seen) {
            var inputs = recipe.displayInputs();
            assemblyInputs = new SourceCrafting.DisplayInputs(discoveredParts(inputs.center(), seen),
                    inputs.ring().stream().map(ingredient -> discoveredParts(ingredient, seen)).toList());
            assembly = recipe;
            assemblyMaterials = seen;
        }
        return assemblyInputs;
    }

    private static Ingredient discoveredParts(Ingredient ingredient, Set<String> seen) {
        return Ingredient.of(Arrays.stream(ingredient.getItems()).filter(stack -> {
            if (!(stack.getItem() instanceof WandPartItem item)) return false;
            var part = WandPartCatalog.get(item.def().id());
            return part != null && seen.contains(CodexMaterials.key(part.materialItem(), part.activated()));
        }));
    }

    private static void drawIngredient(CodexHeldPages.Page page, ClientLevel level, Ingredient ingredient, float x, float y) {
        ItemStack[] choices = ingredient.getItems();
        if (choices.length == 0) return;
        int choice = (int) ((level.getGameTime() / 30) % choices.length);
        page.recipeSlot(choices[choice], x, y, 12, 10);
    }

    private static void drawResult(CodexHeldPages.Page page, ItemStack result, float arrow, float y) {
        slot(page, 67, y, 15);
        page.recipeSlot(result, 67, y, 15, 14);
        page.line(Component.literal("→").getVisualOrderText(), arrow, y - 4, 0.85f, INK);
        page.line(Component.literal("×" + result.getCount()).getVisualOrderText(), 62, y + 10, 0.65f, INK);
    }

    private static void drawPlan(CodexHeldPages.Page page) {
        for (BlockPos position : members(new Layout(BlockPos.ZERO, Direction.NORTH))) {
            slot(page, 31 + position.getX() * 9, 68 + position.getZ() * 9, 8);
        }
    }

    private static void slot(CodexHeldPages.Page page, float x, float y, float size) {
        float radius = size / 2;
        page.box(x - radius, y - radius, x + radius, y + radius, SLOT);
        page.box(x - radius + 0.6f, y - radius + 0.6f, x + radius - 0.6f, y + radius - 0.6f, SLOT_FILL);
    }

    private static Component text(String key) {
        return Component.translatable(KEY + key);
    }
}
