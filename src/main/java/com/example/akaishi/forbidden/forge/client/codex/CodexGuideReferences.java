package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.magic.ClientMagicData;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import com.example.akaishi.forbidden.wand.WandPartItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class CodexGuideReferences {
    private static final String LANG = "gui.forbidden_hex.codex.held.reference.";
    enum Kind { RECIPE, PROCESS, RITUAL, DROP, SOURCE, COMPOSED }

    record Key(Kind kind, ResourceLocation id) {
        static Key parse(String value) {
            int slash = value.indexOf('/');
            if (slash < 1) return null;
            var id = ResourceLocation.tryParse(value.substring(slash + 1));
            if (id == null) return null;
            try {
                return new Key(Kind.valueOf(value.substring(0, slash).toUpperCase(Locale.ROOT)), id);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    interface Diagram {
        void draw(CodexHeldPages.Page page, ClientLevel level);
    }

    record Reference(Key key, int stage, Diagram diagram, MobDrop mobDrop) {}

    record Drop(ItemStack stack, Component amount, Component condition) {
        Drop {
            stack = stack.copy();
        }

        @Override public ItemStack stack() {
            return stack.copy();
        }
    }

    record MobDrop(ResourceLocation source, EntityType<?> entity, List<Drop> drops) {
        MobDrop {
            drops = List.copyOf(drops);
        }

        List<Drop> visibleDrops() {
            return drops.stream().filter(drop -> visible(drop.stack)).toList();
        }

        MobDrop visibleCopy() {
            return new MobDrop(source, entity, visibleDrops());
        }
    }

    private CodexGuideReferences() {}

    static List<Reference> collect(ClientLevel level, CodexHeldIndex.Entry entry) {
        String chapter = com.example.akaishi.forbidden.codex.CodexTopics.source(entry.node().id().getPath());
        int stage = entry.progress().visibleStages();
        if (!entry.state().readable() || stage == 0) return List.of();

        List<Reference> references = new ArrayList<>();
        var sourceNode = com.example.akaishi.forbidden.codex.CodexTable.get(id(chapter));
        Set<ResourceLocation> chapterRecipes = new LinkedHashSet<>(sourceNode.recipes());
        var manager = level.getRecipeManager();
        manager.getRecipes().stream().map(Recipe::getId).filter(id -> extraRecipe(chapter, id))
                .sorted().forEach(chapterRecipes::add);
        CodexGuideProcesses.addRecipes(references, chapter, level);
        for (var id : chapterRecipes) {
            manager.byKey(id).ifPresent(recipe -> addRecipe(references, recipe, recipeStage(chapter, id.getPath())));
        }
        if (Set.of("wand", "wand_parts", "wand_refined").contains(chapter)) {
            var knowledge = SourceCrafting.key(chapter);
            WandPartCatalog.all().values().stream().sorted(Comparator.comparing(part -> part.id())).forEach(part -> {
                if (!CodexHeldIndex.knowsMaterial(CodexMaterials.key(part.materialItem(), part.activated()))) return;
                var id = id("wand_parts/" + part.id().substring("forbidden_hex_wand_".length()));
                if (manager.byKey(id).orElse(null) instanceof SourceCrafting source && knowledge.equals(source.knowledge())) {
                    addRecipe(references, source, 1);
                }
            });
        }
        CodexGuideSources.add(references, chapter);
        CodexGuideProcesses.addDynamic(references, chapter);
        CodexGuideRituals.add(references, chapter);
        references.addAll(CodexComposedPages.forChapter(sourceNode.id()));
        var markers = markers(entry);
        return references.stream().filter(ref -> entry.canReadStage(ref.stage))
                .filter(ref -> CodexTopicReferences.owner(sourceNode.id(), ref.key()).equals(entry.node().id()))
                .sorted(Comparator.comparingInt(Reference::stage).thenComparingInt(ref -> {
                    Key marker = ref.key;
                    if (marker.kind() == Kind.PROCESS && marker.id().getPath().startsWith("activation_infuser/")) {
                        marker = new Key(Kind.PROCESS, id("activation_infuser"));
                    }
                    int position = markers.indexOf(marker);
                    return position < 0 ? markers.size() : position;
                })).toList();
    }

    private static List<Key> markers(CodexHeldIndex.Entry entry) {
        return CodexGuideText.stages(entry.node().id()).stream().limit(entry.progress().visibleStages())
                .flatMap(List::stream).map(CodexGuideText.Paragraph::reference)
                .filter(java.util.Objects::nonNull).distinct().toList();
    }

    static boolean visible(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof WandPartItem item) {
            var part = WandPartCatalog.get(item.def().id());
            return part != null && CodexHeldIndex.knowsMaterial(CodexMaterials.key(part.materialItem(), part.activated()));
        }
        return CodexHeldIndex.canShowItem(stack);
    }

    static boolean printable(ItemStack stack) {
        return visible(stack) || !stack.isEmpty() && !CodexIdentification.identified(stack);
    }

    static Component caption(ItemStack stack) {
        return printable(stack) ? CodexIdentification.name(stack) : null;
    }

    static void drawChoices(CodexHeldPages.Page page, ClientLevel level, List<ItemStack> choices,
                            float x, float y, float size) {
        if (choices.isEmpty()) return;
        List<ItemStack> visible = choices.stream().filter(CodexGuideReferences::printable).toList();
        if (visible.isEmpty()) {
            page.line(Component.literal("?").getVisualOrderText(), x - 2, y - 3, 0.7f, CodexHeldPages.INK);
            return;
        }
        ItemStack choice = visible.get((int) (level.getGameTime() / 30 % visible.size()));
        page.recipeSlot(choice, x, y, size, size - 2);
        if (choice.getCount() > 1) {
            float half = size / 2;
            Component amount = Component.literal("×" + choice.getCount()).withStyle(net.minecraft.ChatFormatting.BOLD);
            float scale = Math.min(0.44f, (size - 1.2f) / Math.max(1, page.width(amount, 1)));
            float width = page.width(amount, scale);
            float left = x + half - 0.6f - width;
            float top = y + half - 3;
            page.line(amount.getVisualOrderText(), left, top, scale, CodexHeldPages.INK);
        }
    }

    static List<ItemStack> choices(Ingredient ingredient) {
        return ingredient.isEmpty() ? List.of() : List.of(ingredient.getItems());
    }

    private static void addRecipe(List<Reference> refs, Recipe<?> recipe, int stage) {
        if (recipe instanceof SourceCrafting || recipe instanceof ShapelessRecipe
                || recipe instanceof ShapedRecipe shaped && shaped.getRecipeWidth() <= 3 && shaped.getRecipeHeight() <= 3
                || recipe instanceof StonecutterRecipe || recipe instanceof AbstractCookingRecipe) {
            refs.add(new Reference(new Key(Kind.RECIPE, recipe.getId()), stage,
                    (page, level) -> drawRecipe(page, level, recipe), null));
        }
    }

    private static void drawRecipe(CodexHeldPages.Page page, ClientLevel level, Recipe<?> recipe) {
        var result = recipe.getResultItem(level.registryAccess());
        if (masked(result)) {
            CodexWordPages.obscure(page, 11, 10, 58, 1, recipe.getId().hashCode());
            CodexWordPages.obscure(page, 7, 35, 66, 7, recipe.getId().hashCode());
            return;
        }

        Component station = recipe instanceof SourceCrafting ? Component.translatable("block.forbidden_hex.source_workbench")
                : recipe instanceof StonecutterRecipe ? Component.translatable("block.minecraft.stonecutter")
                : recipe instanceof AbstractCookingRecipe ? recipe.getToastSymbol().getHoverName()
                : Component.translatable("gui.forbidden_hex.codex.held.recipe.title");
        title(page, station, CodexGuideReferences.caption(result));
        if (recipe instanceof SourceCrafting source) {
            CodexSourceAltarPage.drawSourceRing(page, level, source);
            if (source instanceof com.example.akaishi.forbidden.soul.SoulCrystalTierRecipe) {
                note(page, label("soul_tier", "I + I → II · II + II → III", "Ⅰ＋Ⅰ → Ⅱ · Ⅱ＋Ⅱ → Ⅲ"), 112);
                note(page, label("soul_match", "Same affinity · both crystals active", "同亲和 · 两枚结晶均有活性"), 122);
            }
        } else if (recipe instanceof CraftingRecipe crafting) {
            CodexSourceAltarPage.drawGrid(page, level, crafting, 30);
            if (recipe instanceof ShapelessRecipe) {
                note(page, Component.translatable("gui.forbidden_hex.codex.held.recipe.shapeless"), 90);
            }
        } else {
            drawSlot(page, level, choices(recipe.getIngredients().get(0)), 18, 53, 15);
            arrow(page, 35, 53);
            drawSlot(page, level, List.of(result), 57, 53, 15);
            if (recipe instanceof AbstractCookingRecipe cooking) {
                drawSlot(page, level, List.of(new ItemStack(net.minecraft.world.item.Items.COAL)), 18, 75, 15);
                note(page, label("fuel", "Fuel required", "需要燃料"), 89);
                note(page, ticks(cooking.getCookingTime()), 101);
            }
        }
    }

    static boolean masked(ItemStack stack) {
        if (stack.is(AkaishiMagicItems.core(MagicSource.SAN).get())) {
            return !CodexHeldIndex.learned(id("soul_crystal"));
        }
        for (int index = 0; index < MagicInkTable.size(); index++) {
            if (stack.is(AkaishiMagicItems.ink(MagicInkTable.order().get(index)).get())) {
                return ClientMagicData.snapshot().level() < MagicInkTable.requiredLevel(index);
            }
        }
        return false;
    }

    static void title(CodexHeldPages.Page page, Component title, Component subtitle) {
        page.fit(title, 8, 21, 0.82f, 0.54f, 6, CodexHeldPages.INK);
        if (subtitle != null) page.fit(subtitle, 22, 39, 0.72f, 0.5f, 7, CodexHeldPages.INK);
    }

    static void note(CodexHeldPages.Page page, Component text, float y) {
        page.fit(text, y, y + 8, 0.66f, 0.49f, 6, CodexHeldPages.INK);
    }

    static void drawSlot(CodexHeldPages.Page page, ClientLevel level, List<ItemStack> choices,
                         float x, float y, float size) {
        float half = size / 2;
        page.box(x - half, y - half, x + half, y + half, 0x427C6048);
        page.box(x - half + 0.65f, y - half + 0.65f, x + half - 0.65f, y + half - 0.65f, 0x26FFF2C9);
        drawChoices(page, level, choices, x, y, size);
    }

    static void arrow(CodexHeldPages.Page page, float x, float y) {
        page.line(Component.literal("→").getVisualOrderText(), x, y - 3, 0.82f, CodexHeldPages.INK);
    }

    static Component ticks(int ticks) {
        return label("ticks", "%s ticks", "%s 刻", ticks);
    }

    static Component label(String key, String english, String chinese, Object... args) {
        // The text team can override these labels in the normal language files.
        boolean zh = Minecraft.getInstance().getLanguageManager().getSelected().equals("zh_cn");
        return Component.translatableWithFallback(LANG + key, zh ? chinese : english, args);
    }

    static ItemStack stack(String id) {
        return stack(new ResourceLocation(id), 1);
    }

    static ItemStack stack(ResourceLocation id, int count) {
        return BuiltInRegistries.ITEM.getOptional(id).map(item -> new ItemStack(item, count)).orElse(ItemStack.EMPTY);
    }

    static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    static boolean extraRecipe(String chapter, ResourceLocation id) {
        String path = id.getPath();
        if ("minecraft".equals(id.getNamespace())) {
            return chapter.equals("brewing") && path.equals("glistering_melon_slice")
                    || chapter.equals("forbidden_codex") && path.equals("crafting_table")
                    || chapter.equals("sanity") && path.equals("brewing_stand")
                    || chapter.equals("nether_ores") && Set.of("furnace", "blast_furnace").contains(path)
                    || chapter.equals("ember_nether") && path.equals("stonecutter")
                    || chapter.equals("crucible") && path.equals("cauldron")
                    || chapter.equals("source_energy") && Set.of("polished_deepslate", "smooth_stone").contains(path)
                    || chapter.equals("soul_crystal") && path.equals("soul_torch");
        }
        if (!AkaishiMod.MOD_ID.equals(id.getNamespace())) return false;
        return switch (chapter) {
            case "words" -> path.equals("forbidden_hex_forbidden_codex");
            case "sanity" -> Set.of("source_forbidden_hex_sanity_tonic", "source_forbidden_hex_greater_sanity_tonic",
                    "forbidden_hex_golden_melon_slice").contains(path);
            case "ember_nether" -> path.matches("(duskroot_.*|.*(?:cinderstone|cinder_bricks|soulstone|soul_bricks|obsidian_scree|ash_layer|packed_ash).*)");
            case "nether_ores" -> path.matches(".*(?:silver_ingot|silver_block|raw_silver_block|sulfur_block|cinnabar_block|magic_stone_block).*");
            case "source_energy" -> path.equals("source_workbench") || path.equals("source_forbidden_hex_rune_stone")
                    || path.equals("source_forbidden_hex_charged_rune_stone");
            case "candles" -> path.equals("source_forbidden_hex_sacred_candelabrum");
            case "altar_implements" -> path.equals("source_forbidden_hex_offering_pedestal") || path.contains("ritual_dagger");
            case "crushing" -> path.startsWith("alchemy/combine_");
            case "transmutation" -> path.startsWith("materials/") || path.equals("source_activation_infuser")
                    || path.equals("source_resilient_vine_core");
            case "life_fusion" -> Set.of("materials/active_protoplasm", "materials/red_material").contains(path);
            case "armor_forge" -> path.startsWith("armor_part_template_") || path.startsWith("weapon_part_template_") || path.equals("forging_hammer");
            case "familiar" -> path.startsWith("familiar_skill_book") || path.startsWith("familiar_skill/")
                    || path.startsWith("familiar_template_") || path.startsWith("familiar_form")
                    || path.startsWith("familiar_part_template");
            case "chimera" -> path.equals("materials/chimera_stitched_hide");
            case "oven" -> path.equals("alchemy/quicklime");
            case "herbs", "brewing" -> path.contains("herb_paste") || path.contains("rune_stone")
                    || chapter.equals("brewing") && path.equals("forbidden_hex_golden_melon_slice");
            case "white_waystone_bearings", "red_meteor_strike", "ender_waystone_migration",
                    "ender_self_warp", "ender_dimension_gate" ->
                    path.equals("forbidden_hex_waystone") || path.equals("forbidden_hex_waystone_mark");
            case "ritual" -> path.startsWith("forbidden_hex_ritual_") || path.equals("forbidden_hex_life_pact")
                    || path.equals("forbidden_hex_waystone") || path.equals("forbidden_hex_waystone_mark");
            default -> false;
        };
    }

    private static int recipeStage(String chapter, String recipe) {
        return switch (chapter) {
            case "forbidden_codex" -> 2;
            case "ember_nether" -> recipe.startsWith("duskroot_") ? 2 : 3;
            case "candles" -> recipe.equals("source_forbidden_hex_candelabrum") ? 1
                    : recipe.equals("source_forbidden_hex_sacred_candelabrum") ? 3 : 2;
            case "altar_implements" -> recipe.equals("source_forbidden_hex_chalice") ? 1 : 2;
            case "armor_forge" -> recipe.startsWith("armor_part_template_") || recipe.startsWith("weapon_part_template_") ? 2 : 1;
            case "sanity" -> 2;
            case "magic_cores" -> recipe.equals("source_forbidden_hex_magic_core_blank") ? 1 : 2;
            case "soul_crystal" -> recipe.equals("soul_crystal_tier") ? 2 : 1;
            case "familiar" -> recipe.contains("skill") ? 3 : 1;
            case "transmutation" -> recipe.endsWith("activation_infuser") ? 2 : 1;
            default -> 1;
        };
    }
}
