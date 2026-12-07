package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.magic.ClientMagicData;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class CodexHeldReferencePages {
    private static final String KEY = "gui.forbidden_hex.codex.held.";
    private static final int INK = CodexHeldPages.INK;
    private static final int CORE = 0xFF2E2343;
    private static final int CHALK = 0xFF805C9E;
    private static final int PEDESTAL = 0xFF996D3D;
    private static final int STABILIZER = 0xFF526D69;
    private static final ResourceLocation SOUL_CRYSTAL = new ResourceLocation(AkaishiMod.MOD_ID, "soul_crystal");
    private static final Map<RecipePagesKey, List<Recipe<?>>> RECIPE_PAGES = new HashMap<>();
    private static Set<String> cachedMaterials = Set.of();
    private record RecipePagesKey(ResourceLocation node, int visibleStages) {}

    private CodexHeldReferencePages() {}

    static int count(CodexHeldIndex.Entry entry) {
        int faces = recipes(entry).size() + CodexWordPages.count(entry)
                + (hasStructure(entry) ? 1 : 0) + (CodexProjectionPlans.hasGuide(entry) ? 1 : 0);
        return (faces + 1) / 2;
    }

    static void draw(CodexHeldPages.Page page, CodexHeldIndex.Entry entry, int index, int reference) {
        List<? extends Recipe<?>> recipes = recipes(entry);
        int recipeIndex = reference - CodexWordPages.count(entry);
        if (recipeIndex < 0) {
            CodexWordPages.draw(page, reference);
        } else if (recipeIndex < recipes.size()) {
            var level = Minecraft.getInstance().level;
            if (level != null) {
                Recipe<?> recipe = recipes.get(recipeIndex);
                var result = recipe.getResultItem(level.registryAccess());
                if (masked(recipe, level)) {
                    CodexWordPages.obscure(page, 11, 10, 58, 1, reference + 13L);
                    CodexWordPages.obscure(page, 7, 35, 66, 7, recipe.getId().hashCode());
                } else if (recipe instanceof SourceCrafting source) {
                    page.fit(result.getHoverName(), 23, 44, 0.85f, 0.6f, 8, INK);
                    page.center(Component.translatable("block.forbidden_hex.source_workbench"), 8, 0.85f, INK);
                    CodexSourceAltarPage.drawSourceRing(page, level, source);
                } else if (recipe instanceof CraftingRecipe crafting) {
                    page.fit(result.getHoverName(), 23, 44, 0.85f, 0.6f, 8, INK);
                    page.center(text("recipe.title"), 8, 0.85f, INK);
                    CodexSourceAltarPage.drawGrid(page, level, crafting, 30);
                    if (recipe instanceof ShapelessRecipe) {
                        page.center(text("recipe.shapeless"), 90, 0.62f, INK);
                    }
                }
            }
        } else if (recipeIndex == recipes.size() + (hasStructure(entry) ? 1 : 0)
                && CodexProjectionPlans.hasGuide(entry)) {
            CodexProjectionPlans.drawGuide(page, entry);
        } else if (recipeIndex == recipes.size() && hasStructure(entry)) {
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

    private static boolean masked(Recipe<?> recipe, ClientLevel level) {
        var result = recipe.getResultItem(level.registryAccess());
        if (result.is(AkaishiMagicItems.core(MagicSource.SAN).get())) return !CodexHeldIndex.learned(SOUL_CRYSTAL);
        for (int index = 0; index < MagicInkTable.size(); index++) {
            if (result.is(AkaishiMagicItems.ink(MagicInkTable.order().get(index)).get())) {
                return ClientMagicData.snapshot().level() < MagicInkTable.requiredLevel(index);
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void recipesUpdated(RecipesUpdatedEvent event) {
        RECIPE_PAGES.clear();
    }

    private static List<Recipe<?>> recipes(CodexHeldIndex.Entry entry) {
        var level = Minecraft.getInstance().level;
        if (level == null || !entry.state().readable() || entry.progress().visibleStages() == 0) {
            return List.of();
        }
        boolean progressive = switch (entry.node().id().getPath()) {
            case "wand", "wand_parts", "wand_refined", "inks", "magic_cores" -> true;
            default -> false;
        };
        if (!progressive && entry.state() != CodexHeldIndex.State.KNOWN) return List.of();
        if (cachedMaterials != CodexHeldIndex.materials()) {
            cachedMaterials = CodexHeldIndex.materials();
            RECIPE_PAGES.clear();
        }
        var key = new RecipePagesKey(entry.node().id(), entry.progress().visibleStages());
        return RECIPE_PAGES.computeIfAbsent(key, ignored -> collectRecipes(level, entry));
    }

    private static List<Recipe<?>> collectRecipes(ClientLevel level, CodexHeldIndex.Entry entry) {
        var manager = level.getRecipeManager();
        List<Recipe<?>> result = new ArrayList<>();
        for (var id : entry.node().recipes()) {
            if (entry.progress().visibleStages() < recipeStage(entry.node().id().getPath(), id.getPath())) continue;
            var recipe = manager.byKey(id).orElse(null);
            if (recipe instanceof SourceCrafting || recipe instanceof ShapelessRecipe ||
                    recipe instanceof ShapedRecipe shaped && shaped.getRecipeWidth() <= 3 && shaped.getRecipeHeight() <= 3) {
                result.add(recipe);
            }
        }
        String path = entry.node().id().getPath();
        if (path.equals("wand") || path.equals("wand_parts") || path.equals("wand_refined")) {
            var knowledge = SourceCrafting.key(path);
            for (var part : WandPartCatalog.all().values()) {
                if (!cachedMaterials.contains(CodexMaterials.key(part.materialItem(), part.activated()))) continue;
                var id = new ResourceLocation(AkaishiMod.MOD_ID, "wand_parts/" + part.id().substring("forbidden_hex_wand_".length()));
                if (manager.byKey(id).orElse(null) instanceof SourceCrafting source && knowledge.equals(source.knowledge())) {
                    result.add(source);
                }
            }
        }
        return List.copyOf(result);
    }

    private static int recipeStage(String node, String recipe) {
        return switch (node) {
            case "candles" -> recipe.equals("source_forbidden_hex_candelabrum") ? 1 : 2;
            case "altar_implements" -> recipe.equals("source_forbidden_hex_chalice") ? 1 : 2;
            case "magic_cores" -> recipe.equals("source_forbidden_hex_magic_core_blank") ? 1 : 2;
            case "soul_crystal" -> recipe.equals("soul_crystal_tier") ? 2 : 1;
            case "forbidden_codex" -> 2;
            default -> 1;
        };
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
