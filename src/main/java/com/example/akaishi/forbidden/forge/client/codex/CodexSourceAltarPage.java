package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.SourceAltarBlock;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure.Layout;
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

import java.util.List;

final class CodexSourceAltarPage {
    private static final String KEY = "gui.forbidden_hex.codex.held.source_altar.";
    private static final ResourceLocation CHAPTER = new ResourceLocation(AkaishiMod.MOD_ID, "source_energy");
    private static final ResourceLocation RECIPE =
            new ResourceLocation(AkaishiMod.MOD_ID, "forbidden_hex_source_altar");
    private static final int INK = CodexHeldPages.INK;
    private static final int SLOT = 0x427C6048;
    private static final int SLOT_FILL = 0x26FFF2C9;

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
                    Ingredient ingredient = recipe.getIngredients().get(index);
                    ItemStack[] choices = ingredient.getItems();
                    if (choices.length > 0) {
                        int choice = (int) ((level.getGameTime() / 30) % choices.length);
                        page.recipeSlot(choices[choice], x, y, 12, 10);
                    }
                }
            }
        }

        ItemStack result = recipe.getResultItem(level.registryAccess());
        slot(page, 67, yOffset + 31, 15);
        page.recipeSlot(result, 67, yOffset + 31, 15, 14);
        page.line(Component.literal("→").getVisualOrderText(), 49, yOffset + 27, 0.85f, INK);
        page.line(Component.literal("×" + result.getCount()).getVisualOrderText(), 62, yOffset + 41, 0.65f, INK);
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
