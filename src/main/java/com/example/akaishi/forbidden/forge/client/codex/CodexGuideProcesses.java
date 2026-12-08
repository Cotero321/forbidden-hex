package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.alchemy.AlchemyContent;
import com.example.akaishi.forbidden.alchemy.AlchemyRecipe;
import com.example.akaishi.forbidden.armor.ArmorForgeAssembly;
import com.example.akaishi.forbidden.armor.ArmorForgeBlockEntity;
import com.example.akaishi.forbidden.armor.ArmorForgeContent;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ArmorForgeRules;
import com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout;
import com.example.akaishi.forbidden.armor.ArmorPart;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.example.akaishi.forbidden.armor.ArmorTemplateItems;
import com.example.akaishi.forbidden.armor.ForgeAssembly;
import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import com.example.akaishi.forbidden.weapon.WeaponForgePart;
import com.example.akaishi.forbidden.brewing.BrewingIngredient;
import com.example.akaishi.forbidden.brewing.CrucibleRecipe;
import com.example.akaishi.forbidden.brewing.CrucibleBlockEntity;
import com.example.akaishi.forbidden.brewing.BrewingPotionComposer;
import com.example.akaishi.forbidden.brewing.BrewingPotionData;
import com.example.akaishi.forbidden.brewing.WitchOvenRecipe;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserBlockEntity;
import com.example.akaishi.forbidden.familiar.chimera.ChimeraFurnaceBlockEntity;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.item.FamiliarTemplateItems;
import com.example.akaishi.forbidden.familiar.workbench.FamiliarWorkbenchBlockEntity;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import com.example.akaishi.forbidden.sanity.content.SanityRestorePotions;
import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterBlockEntity;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceBlockEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.tags.ItemTags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.example.akaishi.forbidden.forge.client.codex.CodexGuideReferences.*;

final class CodexGuideProcesses {
    private static final String FIRST_REFINING = "alchemy/refine_deflagration";

    private CodexGuideProcesses() {}

    static void addRecipes(List<Reference> pages, String chapter, ClientLevel level) {
        for (Recipe<?> recipe : level.getRecipeManager().getRecipes().stream()
                .sorted(Comparator.comparing(Recipe::getId)).toList()) {
            if (recipe instanceof AlchemyRecipe alchemy) {
                addAlchemy(pages, chapter, alchemy);
            } else if (recipe instanceof WitchOvenRecipe oven && (chapter.equals("oven") || chapter.equals("fume"))) {
                if (!chapter.equals("fume") || !oven.fume().isEmpty()) {
                    add(pages, oven.getId(), chapter.equals("oven") ? 2 : 1,
                            (page, world) -> oven(page, world, oven));
                }
            } else if (recipe instanceof CrucibleRecipe crucible) {
                var recipeId = crucible.getId();
                int herbStage = recipeId.equals(id("brewing/transmutation_dust")) ? 1
                        : recipeId.equals(id("brewing/plant_conversion")) || recipeId.equals(id("brewing/tree_conversion")) ? 2 : 0;
                int stage = switch (chapter) {
                    case "crucible" -> !crucible.potion() && herbStage == 0 ? 2 : 0;
                    case "herbs" -> herbStage;
                    case "brewing" -> crucible.potion() ? 1 : 0;
                    default -> 0;
                };
                if (stage > 0) add(pages, recipe.getId(), stage, (page, world) -> crucible(page, world, crucible));
            } else if (recipe instanceof SmeltingRecipe smelting && chapter.equals("oven")) {
                addOvenFallback(pages, level, smelting);
            }
        }
    }

    private static void addOvenFallback(List<Reference> pages, ClientLevel level, SmeltingRecipe recipe) {
        if (recipe.getIngredients().isEmpty()) return;
        for (ItemStack stack : choices(recipe.getIngredients().get(0))) {
            if (!stack.isEdible() && !stack.is(ItemTags.LOGS)) continue;
            var preview = WitchOvenRecipe.find(new net.minecraft.world.SimpleContainer(stack.copy()), level).orElse(null);
            if (preview == null || !preview.id().equals(recipe.getId())) continue;
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
            add(pages, id("oven/" + recipe.getId().getNamespace() + "/" + recipe.getId().getPath()
                            + "/" + item.getNamespace() + "/" + item.getPath()),
                    2, (page, world) -> oven(page, world, preview));
        }
    }

    private static void addAlchemy(List<Reference> pages, String chapter, AlchemyRecipe recipe) {
        boolean grinding = recipe.process().equals("crushing");
        boolean refining = recipe.process().equals("refining");
        if (chapter.equals("crushing") && grinding) {
            addAlchemy(pages, recipe, recipe.mode() == 0 ? 2 : 3, AlchemyContent.Kind.MANUAL_CRUSHER);
        } else if (chapter.equals("source_machines")) {
            addAlchemy(pages, recipe, refining && !recipe.id().getPath().equals(FIRST_REFINING) ? 3 : 2,
                    grinding ? AlchemyContent.Kind.SOURCE_CRUSHER : AlchemyContent.Kind.SOURCE_DISTILLER);
        } else if (chapter.equals("distilling") && !grinding) {
            addAlchemy(pages, recipe, refining && !recipe.id().getPath().equals(FIRST_REFINING) ? 3 : 2,
                    AlchemyContent.Kind.DISTILLER);
        } else if (chapter.equals("fume") && refining) {
            int stage = recipe.id().getPath().equals(FIRST_REFINING) ? 2 : 3;
            addAlchemy(pages, recipe, stage, AlchemyContent.Kind.DISTILLER);
            addAlchemy(pages, recipe, stage, AlchemyContent.Kind.SOURCE_DISTILLER);
        }
    }

    private static void addAlchemy(List<Reference> pages, AlchemyRecipe recipe, int stage, AlchemyContent.Kind kind) {
        add(pages, recipe.getId(), stage, (page, world) -> alchemy(page, world, recipe, kind));
    }

    private static void alchemy(CodexHeldPages.Page page, ClientLevel level, AlchemyRecipe recipe, AlchemyContent.Kind kind) {
        var station = AlchemyContent.BLOCKS.get(kind).get().getName();
        var output = recipe.outputs().get(0).stack();
        title(page, station, CodexGuideReferences.caption(output));
        drawSlot(page, level, ingredient(recipe.input(), 1), 16, 51, 12);
        if (!kind.crusher()) {
            drawSlot(page, level, ingredient(recipe.reagent(), 1), 8, 70, 12);
            drawSlot(page, level, bottles(recipe.bottles()), 24, 70, 12);
        }
        arrow(page, 33, 53);
        for (int index = 0; index < 4; index++) {
            var yield = index < recipe.outputs().size() ? recipe.outputs().get(index) : null;
            float x = 52 + index % 2 * 17;
            float y = 48 + index / 2 * 28;
            drawSlot(page, level, yield == null ? List.of() : List.of(yield.stack()), x, y, 14);
            if (yield != null && CodexGuideReferences.printable(yield.stack())) {
                String range = yield.min() == yield.max() ? "" + yield.min() : yield.min() + "–" + yield.max();
                page.line(Component.literal("×" + range).getVisualOrderText(), x - 7, y + 8, 0.52f, CodexHeldPages.INK);
                if (yield.chance() < 1) {
                    page.line(Component.literal(percent(yield.chance())).getVisualOrderText(),
                            x - 7, y + 14, 0.48f, CodexHeldPages.INK);
                }
            }
        }
        int duration = recipe.duration(1, kind.powered());
        if (kind.crusher()) {
            note(page, recipe.mode() == 0 ? label("coarse", "Coarse grind", "粗磨") : label("fine", "Fine grind", "细磨"), 90);
            note(page, label("equivalents", "%s rolls per slot for 1 input", "每份原料让各产物槽判定 %s 次", recipe.equivalents()), 99);
        } else if (!kind.powered()) {
            boolean refining = recipe.process().equals("refining");
            note(page, refining ? label("soul_heat", "Soul fire / lit soul campfire", "灵魂火／点燃的灵魂营火")
                    : label("distill_heat", "Fire, magma or lit campfire", "普通／灵魂火、岩浆块或点燃营火"), 91);
            if (!refining) note(page, label("water", "%s mL water", "%s mL 水", 250), 100);
        }
        if (kind.powered()) {
            int ticksPerHalfUnit = kind.crusher() ? 10 : 5;
            note(page, source((duration + ticksPerHalfUnit - 1) / ticksPerHalfUnit), 109);
            if (!kind.crusher()) note(page, label("powered_distill", "Runs on Source alone", "仅需源能驱动"), 96);
        } else if (kind.crusher()) {
            note(page, label("manual_grind", "Hold the grinder control", "持续操作粉碎手柄"), 109);
        }
        note(page, ticks(duration), 119);
    }

    private static List<ItemStack> ingredient(BrewingIngredient brewing, int count) {
        if (brewing == null) return List.of();
        var tag = brewing.requiredTag();
        return choices(brewing.ingredient()).stream().map(stack -> {
            var copy = stack.copyWithCount(count);
            if (!tag.isEmpty()) copy.getOrCreateTag().merge(tag);
            return copy;
        }).toList();
    }

    private static List<ItemStack> bottles(int count) {
        return count > 0 ? List.of(new ItemStack(Items.GLASS_BOTTLE, count)) : List.of();
    }

    private static void oven(CodexHeldPages.Page page, ClientLevel level, WitchOvenRecipe recipe) {
        var result = recipe.result();
        title(page, station("forbidden_hex_witch_oven"), CodexGuideReferences.caption(result));
        drawSlot(page, level, ingredient(recipe.input(), 1), 12, 54, 14);
        drawSlot(page, level, List.of(new ItemStack(Items.COAL)), 12, 76, 14);
        arrow(page, 31, 54);
        drawSlot(page, level, List.of(result), 53, 54, 14);
        boolean fumes = !recipe.fume().isEmpty();
        drawSlot(page, level, fumes ? List.of(recipe.fume()) : List.of(), 69, 54, 14);
        drawSlot(page, level, bottles(fumes ? 1 : 0), 69, 76, 14);
        if (fumes && CodexGuideReferences.printable(recipe.fume())) {
            note(page, label("fume_bottle", "%s fume · bottle used on success", "%s 熏气 · 成功时耗瓶",
                    percent(recipe.fumeChance())), 93);
        }
        note(page, label("fuel", "Fuel required", "需要燃料"), 106);
        note(page, ticks(recipe.cookingTicks()), 119);
    }

    private static void crucible(CodexHeldPages.Page page, ClientLevel level, CrucibleRecipe recipe) {
        boolean brewing = recipe.potion();
        boolean random = recipe.resultPool().size() > 1;
        var result = recipe.result();
        title(page, station("forbidden_hex_crucible"), random ? label("random_pool", "One random result", "随机产出一种")
                : CodexGuideReferences.caption(result));
        int columns = brewing ? 5 : 3;
        float size = brewing ? 8 : 11;
        for (int slot = 0; slot < columns * columns; slot++) {
            var input = slot < recipe.steps().size() ? ingredient(recipe.steps().get(slot), 1) : List.<ItemStack>of();
            drawSlot(page, level, input, 8 + slot % columns * size, 42 + slot / columns * size, size);
        }
        arrow(page, 46, 47);
        int outputSlots = 4;
        if (random) {
            drawSlot(page, level, recipe.resultPool(), 62, 50, 13);
            note(page, label("pool_size", "%s possible results", "%s 种可能产物", recipe.resultPool().size()), 95);
        } else {
            List<ItemStack> portions = recipe.outputs(result);
            for (int i = 0; i < outputSlots; i++) {
                var output = i < portions.size() ? List.of(portions.get(i)) : List.<ItemStack>of();
                drawSlot(page, level, output, 59 + i % 2 * 13, 47 + i / 2 * 13, 12);
            }
        }
        var plan = recipe.bottles().settle(recipe.steps().stream().map(step -> {
            var choices = ingredient(step, 1);
            return choices.isEmpty() ? ItemStack.EMPTY : choices.get(0);
        }).toList());
        drawSlot(page, level, bottles(plan.bottles()), 65, 76, 13);
        if (!plan.returns().isEmpty()) {
            drawSlot(page, level, plan.returns(), 65, 93, 11);
        }
        note(page, brewing ? label("mode_brew", "Brewing · use the slots in order", "酿造 · 按格位顺序投入")
                : label("mode_make", "Crafting mode", "制作模式"), 104);
        note(page, recipe.heat().name().equals("FIRE")
                ? label("crucible_fire", "Ordinary fire below", "下方点燃普通火")
                : label("crucible_soul", "Soul fire below", "下方点燃灵魂火"), 113);
        note(page, label("crucible_water_time", "%s mL water · %s ticks", "%s mL 水 · %s 刻",
                CrucibleBlockEntity.WATER_CAPACITY, CrucibleBlockEntity.HEATING_TICKS), 122);
    }

    static void addDynamic(List<Reference> pages, String chapter) {
        switch (chapter) {
            case "sanity" -> sanity(pages);
            case "soul_crystal" -> handCrystal(pages);
            case "inscription" -> inscription(pages);
            case "brewing" -> customBrewing(pages);
            case "transmutation" -> {
                transmutation(pages);
                activation(pages);
            }
            case "life_fusion" -> {
                lifeFurnace(pages);
                biomass(pages);
            }
            case "armor_forge" -> armor(pages);
            case "familiar" -> {
                familiar(pages);
                activation(pages);
            }
            case "chimera" -> {
                chimera(pages, false);
                chimera(pages, true);
            }
            default -> { }
        }
    }

    private static void sanity(List<Reference> pages) {
        brewing(pages, "awkward", Potions.WATER, Items.NETHER_WART, Potions.AWKWARD);
        brewing(pages, "sanity_restore", Potions.AWKWARD, Items.GLOW_INK_SAC, SanityRestorePotions.SANITY_RESTORE.get());
        brewing(pages, "strong_sanity_restore", SanityRestorePotions.SANITY_RESTORE.get(),
                Items.GLOWSTONE_DUST, SanityRestorePotions.STRONG_SANITY_RESTORE.get());
    }

    private static void brewing(List<Reference> pages, String id, Potion from, net.minecraft.world.item.Item reagent, Potion to) {
        add(pages, id("brewing/" + id), 2, (page, world) -> {
            var bottleItems = List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION);
            title(page, Component.translatable("block.minecraft.brewing_stand"),
                    PotionUtils.setPotion(new ItemStack(Items.POTION), to).getHoverName());
            drawSlot(page, world, List.of(new ItemStack(Items.BLAZE_POWDER)), 10, 42, 13);
            drawSlot(page, world, List.of(new ItemStack(reagent)), 27, 42, 13);
            for (int i = 0; i < 3; i++) {
                int x = 10 + i * 13;
                int y = i == 1 ? 78 : 70;
                var bottle = bottleItems.get(i);
                drawSlot(page, world, List.of(PotionUtils.setPotion(new ItemStack(bottle), from)), x, y, 12);
                drawSlot(page, world, List.of(PotionUtils.setPotion(new ItemStack(bottle), to)), x + 42, y, 12);
            }
            arrow(page, 40, 72);
            note(page, label("bottle_type", "Bottle type is preserved", "保留原瓶型"), 94);
            note(page, ticks(400), 108);
        });
    }

    private static void handCrystal(List<Reference> pages) {
        add(pages, id("soul_fragment_combine"), 2, (page, world) -> {
            title(page, label("in_hand", "In hand", "手持转化"), stack("forbidden_hex:soul_crystal").getHoverName());
            drawSlot(page, world, List.of(stack(id("soul_fragment"), 4)), 18, 57, 15);
            arrow(page, 36, 57);
            drawSlot(page, world, List.of(stack("forbidden_hex:soul_crystal")), 60, 57, 15);
            note(page, label("random_affinity", "Random soul affinity", "随机灵魂亲和"), 92);
        });
    }

    private static void customBrewing(List<Reference> pages) {
        composedPotion(pages, "speed", 1, Items.NETHER_WART, Items.SUGAR);
        composedPotion(pages, "splash_speed", 2, Items.NETHER_WART, Items.SUGAR, Items.GUNPOWDER);
        composedPotion(pages, "extended_speed", 2, Items.NETHER_WART, Items.SUGAR, Items.REDSTONE);
        composedPotion(pages, "converted_slowness", 2, Items.NETHER_WART, Items.SUGAR, Items.FERMENTED_SPIDER_EYE);
        composedPotion(pages, "three_effects", 3, Items.NETHER_WART, Items.NETHER_WART, Items.NETHER_WART,
                Items.SUGAR, Items.FEATHER, Items.PUFFERFISH);
    }

    private static void composedPotion(List<Reference> pages, String name, int stage,
                                       net.minecraft.world.item.Item... items) {
        var inputs = java.util.Arrays.stream(items).map(ItemStack::new).toList();
        var evaluation = BrewingPotionComposer.evaluateMaterials(inputs);
        if (!evaluation.valid() || !evaluation.complete()) return;
        var result = BrewingPotionComposer.result(evaluation);
        var potion = evaluation.potion();
        var bottles = CrucibleRecipe.BottlePolicy.POTION.settle(inputs);
        add(pages, id("crucible_custom_potion/" + name), stage, (page, world) -> {
            title(page, station("forbidden_hex_crucible"), result.getHoverName());
            for (int i = 0; i < 25; i++) {
                drawSlot(page, world, i < inputs.size() ? List.of(inputs.get(i)) : List.of(),
                        8 + i % 5 * 8, 42 + i / 5 * 8, 8);
            }
            arrow(page, 46, 47);
            for (int i = 0; i < 4; i++) {
                drawSlot(page, world, List.of(result), 59 + i % 2 * 13, 47 + i / 2 * 13, 12);
            }
            drawSlot(page, world, bottles(bottles.bottles()), 65, 76, 13);
            note(page, label("brew_capacity", "Effect capacity %s / %s", "效果容量 %s ／ %s",
                    potion.usedCapacity(), potion.capacity()), 86);
            note(page, label("brew_delivery", "Delivery: %s · %s mL per bottle", "瓶型：%s · 每瓶 %s mL",
                    delivery(potion.delivery()), BrewingPotionData.VOLUME), 95);
            note(page, label("mode_brew", "Brewing · use the slots in order", "酿造 · 按格位顺序投入"), 104);
            note(page, label("crucible_fire", "Ordinary fire below", "下方点燃普通火"), 113);
            note(page, label("crucible_water_time", "%s mL water · %s ticks", "%s mL 水 · %s 刻",
                    CrucibleBlockEntity.WATER_CAPACITY, CrucibleBlockEntity.HEATING_TICKS), 122);
        });
    }

    private static Component delivery(BrewingPotionData.Delivery delivery) {
        return switch (delivery) {
            case DRINK -> label("delivery_drink", "Drink", "饮用");
            case SPLASH -> label("delivery_splash", "Splash", "喷溅");
            case LINGERING -> label("delivery_lingering", "Lingering", "滞留");
            case DIRECT -> label("delivery_direct", "Direct", "直接施用");
        };
    }

    private static void inscription(List<Reference> pages) {
        add(pages, id("inscription/engrave"), 2, (page, world) -> {
            title(page, station("forbidden_hex_inscription_table"), label("engrave", "Engrave a known word", "刻写已知魔法词"));
            ItemStack core = stack("forbidden_hex:forbidden_hex_magic_core_blank");
            drawSlot(page, world, List.of(core), 38, 48, 14);
            drawSlot(page, world, List.of(stack("forbidden_hex:forbidden_hex_magic_brush")), 10, 66, 12);
            drawSlot(page, world, List.of(stack("forbidden_hex:forbidden_hex_ink_ember")), 23, 66, 12);
            arrow(page, 50, 68);
            drawSlot(page, world, List.of(core), 68, 75, 14);
            note(page, label("engrave_operation", "Select a word, slot and ink", "选择魔法词、刻词位置和墨水"), 95);
            note(page, label("engrave_ink", "Engraving consumes ink durability", "刻写会扣除墨水耐久"), 108);
        });
    }

    private static void lifeFurnace(List<Reference> pages) {
        add(pages, id("life_furnace/biomass"), 2, (page, world) -> {
            ItemStack output = stack("forbidden_hex:biomass");
            title(page, station("life_furnace"), CodexGuideReferences.caption(output));
            page.box(10, 46, 30, 66, 0x427C6048);
            page.line(Component.literal("♥").getVisualOrderText(), 17, 52, 0.8f, CodexHeldPages.INK);
            arrow(page, 35, 56);
            drawSlot(page, world, List.of(output), 60, 56, 15);
            note(page, label("life_furnace_area", "%s × %s × %s area from the furnace", "炉体起算，作用区 %s × %s × %s",
                    LifeFurnaceRules.STRUCTURE_WIDTH, LifeFurnaceRules.STRUCTURE_DEPTH, LifeFurnaceRules.STRUCTURE_HEIGHT), 80);
            note(page, label("life_furnace_conversion", "One biomass per %s health from one species", "同一物种每 %s 点生命值产一份生物质",
                    LifeFurnaceRules.HEALTH_PER_BIOMASS), 90);
            note(page, label("life_furnace_targets", "Exclude players, familiars and bosses", "排除玩家、使魔与首领"), 100);
            note(page, label("life_furnace_cost", "%s Source per health point", "每点生命值耗 %s 源能",
                    LifeFurnaceRules.ENERGY_PER_DAMAGE), 110);
        });
    }

    private static void transmutation(List<Reference> pages) {
        for (var recipe : SourceTransmutationFurnaceBlockEntity.fixedRecipes()) {
            ItemStack output = recipe.output();
            ResourceLocation resultId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(output.getItem());
            int stage = SourceTransmutationFurnaceBlockEntity.isPhilosopher(output) ? 3
                    : resultId.getPath().startsWith("sage_") ? 4 : 1;
            addTransmutation(pages, recipe, stage);
        }
        var candidates = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().map(ItemStack::new)
                .filter(SourceTransmutationFurnaceBlockEntity::isAllowedGenericInput).toList();
        add(pages, id("transmutation/raw_gold"), 4, (page, world) -> {
            title(page, station("source_transmutation_furnace"), new ItemStack(Items.RAW_GOLD).getHoverName());
            for (int slot = 0; slot < 9; slot++) {
                var choices = slot == 0 ? candidates : slot == 1
                        ? List.of(SourceTransmutationFurnaceBlockEntity.philosopherStone()) : List.<ItemStack>of();
                drawSlot(page, world, choices, 13 + slot % 3 * 13, 49 + slot / 3 * 13, 12);
            }
            arrow(page, 48, 62);
            drawSlot(page, world, List.of(new ItemStack(Items.RAW_GOLD)), 66, 62, 15);
            note(page, label("retained", "Catalyst stays in its slot", "触媒留在原槽"), 90);
            var cost = SourceTransmutationFurnaceBlockEntity.GENERIC_COST;
            note(page, source(cost.halfUnits()), 102);
            note(page, ticks(cost.processingTicks()), 113);
        });
    }

    private static void addTransmutation(List<Reference> pages,
                                         SourceTransmutationFurnaceBlockEntity.FixedRecipe recipe, int stage) {
        var output = recipe.output();
        var path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(output.getItem()).getPath();
        add(pages, id("transmutation/" + path), stage, (page, world) -> {
                title(page, station("source_transmutation_furnace"), CodexGuideReferences.caption(output));
                var inputs = recipe.inputs();
                for (int slot = 0; slot < 9; slot++) {
                    drawSlot(page, world, slot < inputs.size() ? List.of(inputs.get(slot)) : List.of(),
                            13 + slot % 3 * 13, 49 + slot / 3 * 13, 12);
                }
                arrow(page, 48, 62);
                drawSlot(page, world, List.of(output), 66, 62, 15);
                if (inputs.stream().anyMatch(SourceTransmutationFurnaceBlockEntity::isPhilosopher)) {
                    note(page, label("retained", "Catalyst stays in its slot", "触媒留在原槽"), 87);
                }
                note(page, label("transmutation_slots", "Inputs may occupy any slot", "投入可用任意槽位"), 97);
                note(page, source(recipe.cost().halfUnits()), 107);
                note(page, ticks(recipe.cost().processingTicks()), 117);
        });
    }

    private static void familiar(List<Reference> pages) {
        var materials = FamiliarMaterialItems.definitions().values().stream()
                .map(def -> FamiliarMaterialItems.stack(def.id())).toList();
        for (var part : com.example.akaishi.forbidden.familiar.core.FamiliarPartSlot.ORDER) {
            var accepted = materials.stream().filter(part::acceptsMaterial).toList();
            add(pages, id("familiar_parts/" + part.id()), 1, (page, world) -> {
                title(page, station("armor_forge"), part.label());
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_TEMPLATE, List.of(new ItemStack(part.templateItem())));
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_MATERIAL, accepted);
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_RESULT, List.of(new ItemStack(part.item())));
                note(page, part.materialHint(), 90);
                note(page, label("template_reused", "Template is returned", "模板可重复使用"), 106);
            });
        }
        add(pages, id("familiar/workbench"), 1, (page, world) -> {
            var templates = java.util.Arrays.stream(FamiliarTemplateId.values()).map(FamiliarTemplateItems::stack)
                    .filter(stack -> !stack.isEmpty()).toList();
            ItemStack contract = stack("forbidden_hex:familiar_contract");
            title(page, station("familiar_workbench"), contract.getHoverName());
            drawSlot(page, world, List.of(stack("forbidden_hex:soul_crystal")), 14, 47, 13);
            drawSlot(page, world, templates, 39, 47, 13);
            arrow(page, 51, 47);
            drawSlot(page, world, List.of(contract), 68, 47, 13);
            familiarSlots(page, world, 68);
            note(page, label("familiar_parts", "Eyes · head · body · limbs · trim", "眼、头、躯干、肢体、饰片"), 85);
            note(page, label("refit_cost", "Biomass from inventory · cost by part", "生物质由背包扣除，数量随部件变化"), 94);
            note(page, source(FamiliarWorkbenchBlockEntity.SOURCE_ENERGY_HALF_UNITS), 101);
            note(page, ticks(FamiliarWorkbenchBlockEntity.PROCESSING_TICKS), 113);
        });
        add(pages, id("familiar/refit"), 2, (page, world) -> {
            title(page, station("familiar_refitter"), label("refit", "Replace parts", "更换使魔部件"));
            ItemStack contract = stack("forbidden_hex:familiar_contract");
            drawSlot(page, world, List.of(contract), 15, 50, 13);
            arrow(page, 34, 50);
            drawSlot(page, world, List.of(contract), 62, 50, 13);
            familiarSlots(page, world, 72);
            note(page, label("refit_recall", "Recall your familiar before refitting", "改装前先召回自己的使魔"), 90);
            note(page, label("refit_cost", "Biomass from inventory · cost by part", "生物质由背包扣除，数量随部件变化"), 105);
        });
    }

    private static void familiarSlots(CodexHeldPages.Page page, ClientLevel world, float y) {
        var parts = com.example.akaishi.forbidden.familiar.core.FamiliarPartSlot.ORDER;
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            drawSlot(page, world, List.of(new ItemStack(part.item())), 12 + i * 14, y, 12);
        }
    }

    static ResourceLocation activationPage(String material) {
        return id("activation_infuser/" + material);
    }

    private static void activation(List<Reference> pages) {
        var materials = FamiliarMaterialItems.definitions().values().stream()
                .sorted(Comparator.comparing(FamiliarMaterialItems.Definition::id))
                .map(def -> new ItemStack(def.item().get()))
                .filter(FamiliarMaterialItems::isActivatable)
                .filter(raw -> {
                    String item = BuiltInRegistries.ITEM.getKey(raw.getItem()).toString();
                    return CodexHeldIndex.knowsMaterial(item) || CodexHeldIndex.knowsMaterial(CodexMaterials.key(item, true));
                })
                .toList();
        for (var material : materials.isEmpty() ? List.of(ItemStack.EMPTY) : materials) {
            var output = FamiliarMaterialItems.activatedCopy(material);
            int cost = FamiliarMaterialItems.activationBiomassCost(material);
            var key = material.isEmpty() ? id("activation_infuser") : activationPage(FamiliarMaterialItems.materialId(material));
            add(pages, key, 2, (page, world) -> {
                title(page, station("activation_infuser"), material.isEmpty()
                        ? label("activate", "Activate material", "活化材料") : CodexIdentification.name(material));
                drawSlot(page, world, material.isEmpty() ? List.of() : List.of(material), 16, 52, 15);
                drawSlot(page, world, List.of(stack(id("biomass"), Math.max(1, cost))), 16, 73, 15);
                arrow(page, 33, 55);
                drawSlot(page, world, output.isEmpty() ? List.of() : List.of(output), 60, 52, 15);
                if (material.isEmpty()) {
                    page.line(Component.literal("?").getVisualOrderText(), 14, 49, 0.7f, CodexHeldPages.INK);
                    page.line(Component.literal("?").getVisualOrderText(), 58, 49, 0.7f, CodexHeldPages.INK);
                    page.line(Component.literal("×?").getVisualOrderText(), 17, 77, 0.48f, CodexHeldPages.INK);
                }
                note(page, label("activate", "Activate material", "活化材料"), 89);
                note(page, source(ActivationInfuserBlockEntity.SOURCE_ENERGY_HALF_UNITS), 102);
                note(page, ticks(ActivationInfuserBlockEntity.PROCESSING_TICKS), 115);
            });
        }
    }

    private static void biomass(List<Reference> pages) {
        for (String type : List.of("biomass", "compressed_biomass")) {
            var input = stack(id(type), BiomassConverterBlockEntity.REQUIRED_INPUT);
            var result = BiomassConverterBlockEntity.resolveOutput(input);
            if (result.isEmpty()) continue;
            add(pages, id("biomass_converter/" + type), 2, (page, world) -> {
                title(page, station("biomass_converter"), CodexGuideReferences.caption(result));
                drawSlot(page, world, List.of(input), 18, 57, 15);
                arrow(page, 34, 57);
                drawSlot(page, world, List.of(result), 57, 57, 15);
                note(page, label("same_species", "Use biomass from one species", "使用同一来源生物的生物质"), 87);
                note(page, source(BiomassConverterBlockEntity.SOURCE_ENERGY_HALF_UNITS), 101);
                note(page, ticks(BiomassConverterBlockEntity.PROCESSING_TICKS), 114);
            });
        }
    }

    private static void armor(List<Reference> pages) {
        for (WeaponForgePart part : WeaponForgePart.values()) {
            add(pages, id("weapon_parts/" + part.id()), 2, (page, world) -> {
                title(page, station("armor_forge"), Component.translatable(part.item().getDescriptionId()));
                var inputs = choices(Ingredient.of(TagKey.create(Registries.ITEM, part.materialTagId()))).stream()
                        .filter(part::acceptsMaterial).map(stack -> stack.copyWithCount(part.inputCount())).toList();
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_TEMPLATE, List.of(new ItemStack(part.template())));
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_MATERIAL, inputs);
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_RESULT, List.of(new ItemStack(part.item(), part.outputCount())));
                note(page, part.materialHint(), 90);
                note(page, label("template_reused", "Template is returned", "模板可重复使用"), 106);
            });
        }
        for (WeaponForgeAssembly assembly : WeaponForgeAssembly.values()) {
            addAssembly(pages, assembly, "weapon_assembly/" + assembly.name().toLowerCase(java.util.Locale.ROOT));
        }
        for (ArmorForgePart part : ArmorForgePart.values()) {
            add(pages, id("armor_parts/" + part.id()), 2, (page, world) -> {
                ItemStack result = new ItemStack(part.item(), part.outputCount());
                title(page, station("armor_forge"), result.getHoverName());
                Ingredient materials = Ingredient.of(TagKey.create(Registries.ITEM, part.materialTagId()));
                var inputs = choices(materials).stream().filter(part::acceptsMaterial)
                        .map(stack -> stack.copyWithCount(part.inputCount())).toList();
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_TEMPLATE, List.of(new ItemStack(part.template())));
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_MATERIAL, inputs);
                forgeSlot(page, world, ArmorForgeSlotLayout.PART_RESULT, List.of(result));
                note(page, part.materialHint(), 90);
                note(page, label("template_reused", "Template is returned", "模板可重复使用"), 106);
            });
        }
        for (ArmorForgeAssembly assembly : ArmorForgeAssembly.values()) {
            addAssembly(pages, assembly, "armor_assembly/" + assembly.name().toLowerCase(java.util.Locale.ROOT));
        }
        for (ArmorForgeAssembly assembly : ArmorForgeAssembly.values()) {
            ArmorStyle style = assembly.style();
            ArmorPart part = assembly.equipment();
            if (ArmorForgeBlockEntity.isConverted(style, part)) continue;
            add(pages, id("armor_legacy/" + style.id() + "_" + part.id()), 2,
                    (page, world) -> legacyArmor(page, world, style, part));
        }
    }

    private static void addAssembly(List<Reference> pages, ForgeAssembly assembly, String path) {
        add(pages, id(path), 2, (page, world) -> {
            ItemStack result = assembly.preview();
            title(page, station("armor_forge"), result.getHoverName());
            for (int slot = ArmorForgeSlotLayout.ASSEMBLY_MAIN; slot < ArmorForgeSlotLayout.ASSEMBLY_RESULT; slot++) {
                var required = assembly.requirementAt(slot);
                var stacks = required == null ? List.<ItemStack>of()
                        : List.of(new ItemStack(required.part().item(), required.count()));
                forgeSlot(page, world, slot, stacks);
            }
            forgeSlot(page, world, ArmorForgeSlotLayout.ASSEMBLY_RESULT, List.of(result));
            note(page, source(assembly.sourceCost() * 2), 108);
        });
    }

    private static void legacyArmor(CodexHeldPages.Page page, ClientLevel world, ArmorStyle style, ArmorPart part) {
        var output = new ItemStack(ArmorForgeContent.armor(style, part).get());
        title(page, station("armor_forge"), output.getHoverName());
        drawSlot(page, world, List.of(ArmorTemplateItems.stack(style, part)), 10, 53, 11);
        drawSlot(page, world, forgeMaterials(ForbiddenItemTags.MATERIAL_METALS, style.metals()), 24, 53, 11);
        drawSlot(page, world, forgeMaterials(ForbiddenItemTags.MATERIAL_LEATHERS, style.leathers()), 38, 53, 11);
        drawSlot(page, world, forgeMaterials(ForbiddenItemTags.MATERIAL_THREADS, style.threads()), 52, 53, 11);
        drawSlot(page, world, forgeMaterials(ForbiddenItemTags.MATERIAL_SILKS, style.silks()), 66, 53, 11);
        arrow(page, 31, 73);
        drawSlot(page, world, List.of(output), 49, 73, 14);
        note(page, Component.translatable("gui.forbidden_hex.armor_forge.legacy.title"), 85);
        note(page, label("legacy_template", "Consumes an old template", "消耗旧模板"), 94);
        if (style.secondaryMetals() > 0) {
            note(page, label("legacy_secondary", "One metal may be secondary", "一份主金属可用副金属替代"), 103);
        }
        note(page, source(ArmorForgeRules.sourceCost(style, part) * 2), 114);
    }

    private static List<ItemStack> forgeMaterials(TagKey<Item> tag, int count) {
        if (count == 0) return List.of();
        return choices(Ingredient.of(tag)).stream().filter(stack -> ArmorForgeRules.validMaterial(stack, tag, 1))
                .map(stack -> stack.copyWithCount(count)).toList();
    }

    private static void forgeSlot(CodexHeldPages.Page page, ClientLevel world, int slot, List<ItemStack> stacks) {
        drawSlot(page, world, stacks, 6 + ArmorForgeSlotLayout.x(slot) * 0.37f,
                51 + (ArmorForgeSlotLayout.y(slot) - 42) * 0.62f, 11);
    }

    private static void chimera(List<Reference> pages, boolean directed) {
        add(pages, id("chimera/" + (directed ? "directed" : "reroll")), 2, (page, world) -> {
            ItemStack contract = stack("forbidden_hex:familiar_contract");
            title(page, station("chimera_furnace"), directed ? label("directed", "Directed", "定向")
                    : label("reroll", "Reroll", "重掷"));
            drawSlot(page, world, List.of(contract), 18, 62, 12);
            drawSlot(page, world, List.of(stack("forbidden_hex:chimera_core")), 29, 43, 12);
            drawSlot(page, world, directed ? List.of(stack("forbidden_hex:soul_crystal")) : List.of(), 40, 62, 12);
            arrow(page, 50, 58);
            drawSlot(page, world, List.of(contract), 67, 56, 14);
            drawSlot(page, world, List.of(stack(id("biomass"), directed ? ChimeraFurnaceBlockEntity.DIRECTED_BIOMASS
                    : ChimeraFurnaceBlockEntity.REROLL_BIOMASS)), 17, 86, 13);
            note(page, label("from_inventory", "Biomass from your inventory", "生物质由背包扣除"), 97);
            note(page, source(ChimeraFurnaceBlockEntity.SOURCE_ENERGY_HALF_UNITS), 110);
            if (directed) note(page, label("matching_soul", "Match the core form and crystal", "匹配核心外形与结晶"), 120);
        });
    }

    static void add(List<Reference> pages, ResourceLocation id, int stage, Diagram diagram) {
        pages.add(new Reference(new Key(Kind.PROCESS, id), stage, diagram, null));
    }

    static Component station(String id) {
        return Component.translatable("block.forbidden_hex." + id);
    }

    static Component source(long halfUnits) {
        String value = (halfUnits / 2) + (halfUnits % 2 == 0 ? "" : ".5");
        return Component.translatable("gui.forbidden_hex.source_workbench.cost", value);
    }

    static String percent(double chance) {
        return java.math.BigDecimal.valueOf(chance * 100).setScale(2, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString() + "%";
    }
}
