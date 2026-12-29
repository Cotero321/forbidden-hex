package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexTopics;
import com.example.akaishi.forbidden.codex.RitualDiagramBindings;
import com.example.akaishi.forbidden.alchemy.AlchemyRecipe;
import com.example.akaishi.forbidden.ForbiddenItemTags;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** One owner for each moved diagram, shared by the reader and legacy links. */
final class CodexTopicReferences {
    private CodexTopicReferences() {}

    static ResourceLocation appendixOwner(ResourceLocation original, String material) {
        String parent = CodexTopics.source(original.getPath());
        return CodexGuideReferences.id(switch (parent) {
            case "transmutation" -> materialTopic(CodexGuideReferences.stack(material));
            case "life_fusion" -> "life_materials";
            case "chimera" -> "chimera_furnace";
            default -> parent;
        });
    }

    static ResourceLocation owner(ResourceLocation original, CodexGuideReferences.Key key) {
        if (key == null) return original;
        if (key.kind() == CodexGuideReferences.Kind.RITUAL) {
            var binding = RitualDiagramBindings.forRitual(key.id());
            return binding == null ? original : binding.chapter();
        }
        String parent = CodexTopics.source(original.getPath());
        for (var child : CodexTopics.children(CodexGuideReferences.id(parent))) {
            if (CodexGuideText.stages(child.id()).stream().flatMap(java.util.List::stream)
                    .anyMatch(paragraph -> key.equals(paragraph.reference()))) return child.id();
        }
        String path = key.id().getPath();
        String target = switch (parent) {
            case "ancient_spells" -> "ancient_core_sources";
            case "wand_parts" -> path.startsWith("wand_parts/tip_") ? "wand_tips"
                    : path.startsWith("wand_parts/handle_") ? "wand_handles"
                    : path.startsWith("wand_parts/core_") ? "wand_cores" : parent;
            case "inks" -> path.startsWith("source_forbidden_hex_ink_")
                    ? "ink_" + path.substring("source_forbidden_hex_ink_".length()) : parent;
            case "fume" -> path.startsWith("alchemy/refine_") ? "fume_refining" : "fume_collection";
            case "ritual" -> path.contains("chalk") || path.contains("ritual_core") || path.contains("ritual_pedestal")
                    ? "ritual_layout" : path.contains("life_pact") || path.contains("waystone")
                    ? "ritual_pacts" : path.contains("dagger") ? "ritual_power" : parent;
            case "crushing" -> path.startsWith("alchemy/combine_") ? "powder_combine" : machineTopic(parent, key);
            case "distilling", "source_machines" -> machineTopic(parent, key);
            case "transmutation" -> path.startsWith("activation_infuser") ? "material_activation"
                    : path.startsWith("transmutation/sage_") || path.equals("transmutation/raw_gold") ? "stone_uses"
                    : path.equals("transmutation/forbidden_hex_philosophers_stone") ? "philosophers_stone"
                    : path.startsWith("transmutation/") ? materialTopic(CodexGuideReferences.stack(
                            key.id().getNamespace() + ":" + path.substring("transmutation/".length())))
                    : path.startsWith("materials/") || path.equals("source_resilient_vine_core") ? materialRecipeTopic(key) : parent;
            case "life_fusion" -> path.startsWith("life_furnace/") ? "life_furnace_area"
                    : path.startsWith("biomass_converter/") ? "biomass_compression"
                    : path.startsWith("materials/") ? "life_materials" : parent;
            case "armor_forge" -> path.startsWith("armor_part_template_") || path.startsWith("armor_parts/")
                    || path.startsWith("weapon_part_template_") || path.startsWith("weapon_parts/") ? "armor_parts"
                    : path.startsWith("armor_assembly/") || path.startsWith("armor_legacy/") || path.startsWith("weapon_assembly/") ? "armor_assembly"
                    : path.equals("forging_hammer") ? "forge_setup" : parent;
            case "familiar" -> path.contains("skill") || path.startsWith("familiar_book/") ? "familiar_skills"
                    : path.startsWith("activation_infuser") ? "familiar_materials"
                    : path.startsWith("familiar_part_template") || path.startsWith("familiar_parts/") ? "familiar_parts"
                    : path.startsWith("familiar_template_") || path.startsWith("familiar_form") ? "familiar_templates"
                    : path.equals("familiar/workbench") ? "familiar_contract"
                    : path.equals("familiar/refit") ? "familiar_refit" : parent;
            case "chimera" -> path.equals("chimera/reroll") ? "chimera_reroll"
                    : path.equals("chimera/directed") ? "chimera_directed"
                    : key.kind() == CodexGuideReferences.Kind.DROP ? "chimera_loot" : parent;
            default -> parent;
        };
        return CodexGuideReferences.id(target);
    }

    private static String materialRecipeTopic(CodexGuideReferences.Key key) {
        var level = Minecraft.getInstance().level;
        var recipe = level == null ? null : level.getRecipeManager().byKey(key.id()).orElse(null);
        return recipe == null ? "material_processing" : materialTopic(recipe.getResultItem(level.registryAccess()));
    }

    private static String materialTopic(net.minecraft.world.item.ItemStack stack) {
        if (stack.is(ForbiddenItemTags.MATERIAL_METALS)) return "material_metals";
        if (stack.is(ForbiddenItemTags.MATERIAL_LEATHERS)) return "material_hides";
        if (stack.is(ForbiddenItemTags.MATERIAL_THREADS)) return "material_threads";
        if (stack.is(ForbiddenItemTags.MATERIAL_SILKS)) return "material_silks";
        return "material_processing";
    }

    private static String machineTopic(String parent, CodexGuideReferences.Key key) {
        if (key.kind() != CodexGuideReferences.Kind.PROCESS) return parent;
        var level = Minecraft.getInstance().level;
        var recipe = level == null ? null : level.getRecipeManager().byKey(key.id()).orElse(null);
        if (!(recipe instanceof AlchemyRecipe alchemy)) return parent;
        return switch (parent) {
            case "crushing" -> alchemy.mode() == 0 ? "crushing_coarse" : "crushing_fine";
            case "distilling" -> !alchemy.process().equals("refining") ? "distilling_operation"
                    : key.id().getPath().equals("alchemy/refine_deflagration") ? "distilling_first_refining" : "distilling_refining";
            case "source_machines" -> alchemy.process().equals("crushing") ? "source_crushing" : "source_distilling";
            default -> parent;
        };
    }
}
