package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class CodexHeldReferencePages {
    private static final String KEY = "gui.forbidden_hex.codex.held.";
    private static final int INK = CodexHeldPages.INK;
    private static final int CORE = 0xFF2E2343;
    private static final int CHALK = 0xFF805C9E;
    private static final int PEDESTAL = 0xFF996D3D;
    private static final int STABILIZER = 0xFF526D69;
    private static final Map<PagesKey, List<CodexGuideReferences.Reference>> PAGES = new HashMap<>();
    private static final CodexGuideReferences.Reference BLANK =
            new CodexGuideReferences.Reference(null, 0, (page, level) -> {}, null);
    private static ClientLevel cachedLevel;
    private static long cachedVisibility;
    private static long revision;

    record RecipeLink(ResourceLocation node, ResourceLocation recipe) {}
    record ProducerLink(CodexHeldNav.View view, boolean source) {}
    private static Map<Item, List<RecipeLink>> recipeLinks = Map.of();
    private static ClientLevel linkLevel;

    private record PagesKey(ResourceLocation node, int visibleStages) {}

    private CodexHeldReferencePages() {}

    static int count(CodexHeldIndex.Entry entry) {
        int faces = prefixFaces(entry) + references(entry).size();
        return (faces + 1) / 2;
    }

    static void draw(CodexHeldPages.Page page, CodexHeldIndex.Entry entry, int index, int reference) {
        int face = reference - CodexWordPages.count(entry);
        if (face < 0) {
            CodexWordPages.draw(page, entry, reference);
        } else if (hasStructure(entry) && face-- == 0) {
            if ("ritual_layout".equals(entry.node().id().getPath())) {
                drawRitual(page);
            } else {
                page.center(text("plan.mother"), 8, 0.85f, INK);
                page.center(Component.translatable(KEY + "plan.mother_key",
                        CodexBookKeys.PROJECTION.getTranslatedKeyMessage()), 29, 0.7f, INK);
                page.wrap(Component.translatable(KEY + "plan.mother_use",
                        com.example.akaishi.forbidden.forge.client.projection.ProjectionKeys.BUILD.getTranslatedKeyMessage()),
                        6, 49, 68, 115, 0.65f, 7, INK, false);
            }
        } else if (CodexProjectionGuides.hasGuide(entry) && face-- == 0) {
            CodexProjectionGuides.drawGuide(page, entry);
        } else {
            var level = Minecraft.getInstance().level;
            var pages = references(entry);
            if (level == null || face < 0 || face >= pages.size() || pages.get(face) == BLANK) return;
            pages.get(face).diagram().draw(page, level);
        }
        page.center(Component.translatable(KEY + "page", index + 1), CodexHeldPages.FOOT, 0.5f, INK);
    }

    static List<CodexGuideReferences.MobDrop> currentMobDrops() {
        var view = CodexHeldBook.view();
        var player = Minecraft.getInstance().player;
        if (view.level() != CodexHeldNav.Level.BODY || player == null || !CodexHeldBook.isReading(player)) return List.of();
        var entry = CodexHeldIndex.entry(view.volume(), view.entry());
        int start = 2 * (view.page() - CodexHeldPages.textSpreads(entry))
                - (CodexSourceAltarPage.applies(entry) ? 2 : 0)
                - prefixFaces(entry);
        var pages = references(entry);
        List<CodexGuideReferences.MobDrop> result = new ArrayList<>(2);
        for (int face = Math.max(0, start); face < Math.min(start + 2, pages.size()); face++) {
            var drop = pages.get(face).mobDrop();
            if (drop == null || drop.entity() == null) continue;
            result.add(drop.visibleCopy());
        }
        return List.copyOf(result);
    }

    @SubscribeEvent
    public static void recipesUpdated(RecipesUpdatedEvent event) {
        reset();
    }

    static void reset() {
        linkLevel = null;
        cachedLevel = null;
        recipeLinks = Map.of();
        clear();
    }

    static List<RecipeLink> links(Item item) {
        var level = Minecraft.getInstance().level;
        if (level == null) return List.of();
        if (linkLevel != level) {
            var byItem = new HashMap<Item, List<RecipeLink>>();
            var manager = level.getRecipeManager();
            var recipes = manager.getRecipes().stream().sorted(Comparator.comparing(Recipe::getId)).toList();
            for (var node : CodexTable.all()) {
                for (var recipe : recipes) {
                    var id = recipe.getId();
                    boolean wandPart = id.getPath().startsWith("wand_parts/")
                            && recipe instanceof SourceCrafting source
                            && SourceCrafting.key(node.id().getPath()).equals(source.knowledge());
                    if (wandPart || node.recipes().contains(id) || CodexGuideReferences.extraRecipe(node.id().getPath(), id)) {
                        var output = recipe.getResultItem(level.registryAccess());
                        if (!output.isEmpty()) byItem.computeIfAbsent(output.getItem(), ignored -> new ArrayList<>())
                                .add(new RecipeLink(CodexTopicReferences.owner(node.id(),
                                        new CodexGuideReferences.Key(CodexGuideReferences.Kind.RECIPE, id)), id));
                    }
                }
            }
            recipeLinks = byItem;
            linkLevel = level;
        }
        return recipeLinks.getOrDefault(item, List.of());
    }

    /** Resolve the authored output or drop diagram against this reader's current pages. */
    static ProducerLink producer(ItemStack material) {
        if (material.isEmpty() || !CodexIdentification.identified(material)) return null;
        var target = CodexLinkCatalog.item(material);
        if (target == null || target.reference() == null) return null;
        var view = CodexHeldIndex.locate(CodexTopicReferences.owner(target.node(), target.reference()));
        if (view == null) return null;
        var entry = CodexHeldIndex.entry(view.volume(), view.entry());
        // The diagram may be readable before the prose marker in the item catalog.
        // spread() uses the reader's stage-filtered references and the visible result.
        int page = spread(entry, target.reference());
        if (page < 0) return null;
        boolean source = target.reference().kind() == CodexGuideReferences.Kind.DROP
                || target.reference().kind() == CodexGuideReferences.Kind.SOURCE;
        return new ProducerLink(new CodexHeldNav.View(CodexHeldNav.Level.BODY, view.volume(), view.entry(), page), source);
    }

    static int spread(CodexHeldIndex.Entry entry, CodexGuideReferences.Key key) {
        return spread(entry, key, 0);
    }

    static int spread(CodexHeldIndex.Entry entry, CodexGuideReferences.Key key, int occurrence) {
        var pages = references(entry);
        for (int i = 0; i < pages.size(); i++) {
            if (!key.equals(pages.get(i).key())) continue;
            if (occurrence-- != 0) continue;
            if (key.kind() == CodexGuideReferences.Kind.RECIPE) {
                var level = Minecraft.getInstance().level;
                var recipe = level.getRecipeManager().byKey(key.id());
                if (recipe.isEmpty()) return -1;
                var output = recipe.get().getResultItem(level.registryAccess());
                if (CodexGuideReferences.masked(output) || !CodexGuideReferences.visible(output)) return -1;
            }
            return CodexHeldPages.textSpreads(entry) + (CodexSourceAltarPage.applies(entry) ? 1 : 0)
                    + (prefixFaces(entry) + i) / 2;
        }
        return -1;
    }

    static void clear() {
        PAGES.clear();
        revision++;
    }

    static long revision() { return revision; }

    static List<CodexGuideReferences.Reference> references(CodexHeldIndex.Entry entry) {
        var level = Minecraft.getInstance().level;
        if (level == null || !entry.state().readable()) return List.of();
        long visibility = CodexHeldIndex.visibilityRevision() + CodexIdentification.revision();
        if (cachedLevel != level || cachedVisibility != visibility) {
            cachedLevel = level;
            cachedVisibility = visibility;
            clear();
        }
        var key = new PagesKey(entry.node().id(), entry.progress().visibleStages());
        return PAGES.computeIfAbsent(key, ignored -> arrange(entry, CodexGuideReferences.collect(level, entry)));
    }

    static int prefixFaces(CodexHeldIndex.Entry entry) {
        return CodexWordPages.count(entry) + (hasStructure(entry) ? 1 : 0)
                + (CodexProjectionGuides.hasGuide(entry) ? 1 : 0);
    }

    private static List<CodexGuideReferences.Reference> arrange(CodexHeldIndex.Entry entry,
                                                                List<CodexGuideReferences.Reference> references) {
        var pages = new ArrayList<CodexGuideReferences.Reference>();
        int prefix = prefixFaces(entry);
        for (var reference : references) {
            boolean right = (prefix + pages.size()) % 2 == 1;
            boolean leftHasProjection = pages.isEmpty() || pages.get(pages.size() - 1).mobDrop() != null;
            if (right && reference.mobDrop() != null && leftHasProjection) pages.add(BLANK);
            pages.add(reference);
        }
        return List.copyOf(pages);
    }

    private static boolean hasStructure(CodexHeldIndex.Entry entry) {
        return entry.state() == CodexHeldIndex.State.KNOWN && switch (entry.node().id().getPath()) {
            case "black_goat_mother", "ritual_layout" -> true;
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
        RitualLayout.CHALK.forEach(offset -> CodexChalkRunes.draw(page, offset[0], offset[1],
                13.75f + (offset[0] + RitualLayout.REACH) * 6.5f,
                24.75f + (offset[1] + RitualLayout.REACH) * 6.5f, 6, CHALK));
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
        if (key.equals("chalk")) {
            CodexChalkRunes.draw(page, 1, 0, 12.5f, y + 2.5f, 5, color);
        } else {
            page.box(10, y, 15, y + 5, color);
        }
        page.wrap(text("plan." + key), 19, y, 54, y + 8, 0.62f, 6, INK, false);
    }

    private static Component text(String key) {
        return Component.translatable(KEY + key);
    }
}
