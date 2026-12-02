package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.List;
import java.util.Objects;

final class CodexHeldReferencePages {
    private static final String KEY = "gui.forbidden_hex.codex.held.";
    private static final int INK = CodexHeldPages.INK;
    private static final int CORE = 0xFF2E2343;
    private static final int CHALK = 0xFF805C9E;
    private static final int PEDESTAL = 0xFF996D3D;
    private static final int STABILIZER = 0xFF526D69;

    private CodexHeldReferencePages() {}

    static int count(CodexHeldIndex.Entry entry) {
        int faces = recipes(entry).size() + (hasStructure(entry) ? 1 : 0);
        return (faces + 1) / 2;
    }

    static void draw(CodexHeldPages.Page page, CodexHeldIndex.Entry entry, int index, int reference) {
        List<? extends Recipe<?>> recipes = recipes(entry);
        if (reference < recipes.size()) {
            var level = Minecraft.getInstance().level;
            if (level != null) {
                Recipe<?> recipe = recipes.get(reference);
                var result = recipe.getResultItem(level.registryAccess());
                page.fit(result.getHoverName(), 23, 44, 0.85f, 0.6f, 8, INK);
                if (recipe instanceof SourceCrafting source) {
                    page.center(Component.translatable("block.forbidden_hex.source_workbench"), 8, 0.85f, INK);
                    CodexSourceAltarPage.drawSourceRing(page, level, source);
                } else if (recipe instanceof CraftingRecipe crafting) {
                    page.center(text("recipe.title"), 8, 0.85f, INK);
                    CodexSourceAltarPage.drawGrid(page, level, crafting, 30);
                    if (recipe instanceof ShapelessRecipe) {
                        page.center(text("recipe.shapeless"), 90, 0.62f, INK);
                    }
                }
            }
        } else if (reference == recipes.size() && hasStructure(entry)) {
            if ("ritual".equals(entry.node().id().getPath())) {
                drawRitual(page);
            } else {
                page.center(text("plan.mother"), 8, 0.85f, INK);
                page.center(Component.translatable(KEY + "plan.mother_key",
                        CodexBookKeys.PROJECTION.getTranslatedKeyMessage()), 29, 0.7f, INK);
                page.wrap(text("plan.mother_use"), 6, 49, 68, 115, 0.65f, 7, INK, false);
            }
        } else {
            return;
        }
        page.center(Component.translatable(KEY + "page", index + 1), CodexHeldPages.FOOT, 0.5f, INK);
    }

    private static List<? extends Recipe<?>> recipes(CodexHeldIndex.Entry entry) {
        var level = Minecraft.getInstance().level;
        if (level == null || entry.state() != CodexHeldIndex.State.KNOWN) {
            return List.of();
        }
        return entry.node().recipes().stream()
                .map(id -> level.getRecipeManager().byKey(id).orElse(null))
                .filter(Objects::nonNull)
                .filter(recipe -> recipe instanceof SourceCrafting || recipe instanceof ShapelessRecipe
                        || recipe instanceof ShapedRecipe shaped && shaped.getRecipeWidth() <= 3 && shaped.getRecipeHeight() <= 3)
                .toList();
    }

    private static boolean hasStructure(CodexHeldIndex.Entry entry) {
        return entry.state() == CodexHeldIndex.State.KNOWN && switch (entry.node().id().getPath()) {
            case "black_goat_mother", "ritual" -> true;
            default -> false;
        };
    }

    private static void drawRitual(CodexHeldPages.Page page) {
        page.center(text("plan.ritual"), 8, 0.85f, INK);
        for (int z = -RitualLayout.REACH; z <= RitualLayout.REACH; z++) {
            for (int x = -RitualLayout.REACH; x <= RitualLayout.REACH; x++) {
                cell(page, x, z, 0x217C6048);
            }
        }
        cell(page, 0, 0, CORE);
        RitualLayout.CHALK.forEach(offset -> cell(page, offset[0], offset[1], CHALK));
        RitualLayout.PEDESTALS.forEach(offset -> cell(page, offset[0], offset[1], PEDESTAL));
        RitualLayout.STABILIZER_SLOTS.forEach(offset -> cell(page, offset[0], offset[1], STABILIZER));
        legend(page, "core", 88, CORE);
        legend(page, "chalk", 97, CHALK);
        legend(page, "pedestal", 106, PEDESTAL);
        legend(page, "stabilizer", 115, STABILIZER);
    }

    private static void cell(CodexHeldPages.Page page, int x, int z, int color) {
        float left = 11 + (x + RitualLayout.REACH) * 6.5f;
        float top = 22 + (z + RitualLayout.REACH) * 6.5f;
        page.box(left, top, left + 5.5f, top + 5.5f, color);
    }

    private static void legend(CodexHeldPages.Page page, String key, float y, int color) {
        page.box(10, y, 15, y + 5, color);
        page.wrap(text("plan." + key), 19, y, 54, y + 8, 0.62f, 6, INK, false);
    }

    private static Component text(String key) {
        return Component.translatable(KEY + key);
    }
}
