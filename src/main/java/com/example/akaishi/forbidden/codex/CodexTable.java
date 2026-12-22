package com.example.akaishi.forbidden.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.ember.EmberKnowledge;

import net.minecraft.resources.ResourceLocation;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The research entries and their stable save IDs. */
public final class CodexTable {

    private static final List<CodexNode> NODES = CodexTopics.expand(RitualCodexEntries.appendTo(build()));

    private CodexTable() {
    }

    /** Research entries in snapshot order. */
    public static List<CodexNode> all() {
        return NODES;
    }

    /** 按 id 取节点；未注册的 id 返回 null（存档里的未知节点按"原样保留但界面不显示"处理） */
    @Nullable
    public static CodexNode get(@Nullable ResourceLocation id) {
        if (id == null) {
            return null;
        }
        for (CodexNode node : NODES) {
            if (node.id().equals(id)) {
                return node;
            }
        }
        return null;
    }

    /** Entries in one volume, in reading order. */
    public static List<CodexNode> byFamily(String family) {
        return NODES.stream().filter(node -> node.family().equals(family)).toList();
    }

    private static List<CodexNode> build() {
        return List.of(
                node("forbidden_codex", CodexFamily.WORLD, 0, false,
                        List.of(), List.of(id("forbidden_hex_forbidden_codex"))),
                node("sanity", CodexFamily.WORLD, 3, false,
                        List.of(id("forbidden_codex")), List.of()),
                node("shadows", CodexFamily.WORLD, 30, false, List.of(id("sanity")), List.of()),
                node("unnameable", CodexFamily.WORLD, 40, false, List.of(id("sanity")), List.of()),
                node("ember_nether", CodexFamily.WORLD, 6, false, List.of(id("forbidden_codex")), List.of()),
                node("nether_ores", CodexFamily.WORLD, 6, false, List.of(id("forbidden_codex")), List.of()),
                node("withered_beasts", CodexFamily.WORLD, 9, false, List.of(id("ember_nether")), List.of()),
                node("ash_fauna", CodexFamily.WORLD, 9, false, List.of(id("ember_nether")), List.of()),
                node("withered_remnant", CodexFamily.WORLD, 30, false, List.of(id("ember_nether")), List.of()),
                node("incineration", CodexFamily.WORLD, 35, false, List.of(id("ember_nether")), List.of()),
                node("ember_court", CodexFamily.WORLD, 50, false, List.of(id("incineration")), List.of()),
                node("agaitolos", CodexFamily.WORLD, 70, false, List.of(id("ember_court"), id("unnameable")), List.of()),
                node("words", CodexFamily.SPELLCRAFT, 0, false,
                        List.of(id("forbidden_codex")), List.of()),
                node("inscription", CodexFamily.SPELLCRAFT, 6, false,
                        List.of(id("words")), List.of(id("source_forbidden_hex_inscription_table"), id("source_forbidden_hex_magic_brush"))),
                node("wand", CodexFamily.SPELLCRAFT, 6, false,
                        List.of(id("words")), List.of(id("forbidden_hex_wand"))),
                node("inks", CodexFamily.SPELLCRAFT, 9, false,
                        List.of(id("inscription")), List.of(id("forbidden_hex_ink_bottle"), id("source_forbidden_hex_ink_ember"), id("source_forbidden_hex_ink_earth"), id("source_forbidden_hex_ink_gale"), id("source_forbidden_hex_ink_vine"), id("source_forbidden_hex_ink_blight"), id("source_forbidden_hex_ink_order"), id("source_forbidden_hex_ink_chaos"), id("source_forbidden_hex_ink_abyss"), id("source_forbidden_hex_ink_radiance"), id("source_forbidden_hex_ink_gloom"), id("source_forbidden_hex_ink_astral"))),
                node("magic_cores", CodexFamily.SPELLCRAFT, 9, false,
                        List.of(id("inscription")), List.of(id("source_forbidden_hex_magic_core_blank"), id("source_forbidden_hex_magic_core_san"), id("source_forbidden_hex_magic_core_life"), id("source_forbidden_hex_magic_core_dark"), id("source_forbidden_hex_magic_core_white"))),
                node("wand_parts", CodexFamily.SPELLCRAFT, 30, false,
                        List.of(id("wand")), List.of()),
                node("wand_refined", CodexFamily.SPELLCRAFT, 45, false,
                        List.of(id("wand_parts"), id("source_machines")), List.of()),
                node("ancient_spells", CodexFamily.SPELLCRAFT, 40, false, List.of(id("wand")), List.of()),
                node("source_energy", CodexFamily.SOURCE, 0, false,
                        List.of(id("forbidden_codex")), List.of(id("forbidden_hex_source_altar"))),
                node("candles", CodexFamily.SOURCE, 6, false,
                        List.of(id("source_energy")), List.of(id("source_forbidden_hex_candelabrum"), id("source_forbidden_hex_large_candelabrum"))),
                node("altar_implements", CodexFamily.SOURCE, 30, false,
                        List.of(id("source_energy")), List.of(id("source_forbidden_hex_chalice"), id("source_forbidden_hex_filled_chalice"), id("source_forbidden_hex_immortality_chalice"), id("source_forbidden_hex_abyssal_heart"), id("source_forbidden_hex_witch_core"))),
                node("black_goat_mother", CodexFamily.SOURCE, 30, false,
                        List.of(id("source_energy")), List.of(id("source_forbidden_hex_mother_altar"), id("source_forbidden_hex_altar_stone"), id("source_forbidden_hex_essence_block"), id("source_forbidden_hex_offering_pedestal"), id("source_forbidden_hex_sacred_candelabrum"))),
                node("soul_crystal", CodexFamily.SOURCE, 30, false,
                        List.of(id("black_goat_mother")), List.of(id("source_soul_fragment"), id("soul_crystal_tier"))),
                node("crushing", CodexFamily.ALCHEMY, 0, false,
                        List.of(id("forbidden_codex")), List.of(id("alchemy/manual_crusher"))),
                node("distilling", CodexFamily.ALCHEMY, 9, false,
                        List.of(id("crushing")), List.of(id("alchemy/distiller"))),
                node("source_machines", CodexFamily.ALCHEMY, 30, false,
                        List.of(id("distilling"), id("source_energy")), List.of(id("alchemy/source_crusher"), id("alchemy/source_distiller"))),
                node("transmutation", CodexFamily.ALCHEMY, 30, false,
                        List.of(id("source_machines")), List.of(id("source_biomass_converter"),
                                id("source_source_transmutation_furnace"))),
                node("life_fusion", CodexFamily.ALCHEMY, 33, false,
                        List.of(id("transmutation")), List.of(id("source_life_furnace"))),
                node("armor_forge", CodexFamily.ALCHEMY, 30, false,
                        List.of(id("crushing")), List.of(id("armor_forge"))),
                node("familiar", CodexFamily.ALCHEMY, 33, false,
                        List.of(id("transmutation")), List.of(id("source_familiar_workbench"), id("familiar_refitter"), id("source_activation_infuser"))),
                node("chimera", CodexFamily.ALCHEMY, 70, true,
                        List.of(id("familiar"), id("life_fusion"), id("ritual")), List.of(id("source_chimera_furnace"))),
                node("crucible", CodexFamily.WITCHCRAFT, 0, false,
                        List.of(id("forbidden_codex")), List.of(id("forbidden_hex_crucible"))),
                node("oven", CodexFamily.WITCHCRAFT, 3, false,
                        List.of(id("crucible")), List.of(id("forbidden_hex_witch_oven"))),
                node("herbs", CodexFamily.WITCHCRAFT, 6, false,
                        List.of(id("crucible")), List.of()),
                node("fume", CodexFamily.WITCHCRAFT, 30, false,
                        List.of(id("oven"), id("distilling")), List.of()),
                node("brewing", CodexFamily.WITCHCRAFT, 30, false,
                        List.of(id("herbs")), List.of()),
                node("ritual", CodexFamily.WITCHCRAFT, 32, false,
                        List.of(id("fume")), List.of(id("source_forbidden_hex_ritual_core"), id("source_forbidden_hex_ritual_pedestal"), id("source_forbidden_hex_ritual_chalk_overworld"), id("source_forbidden_hex_ritual_chalk_nether"), id("source_forbidden_hex_ritual_chalk_end"), id("source_forbidden_hex_ritual_dagger"))),
                node("white_skip_night", CodexFamily.WITCHCRAFT, 32, false,
                        List.of(id("ritual")), List.of()),
                node("red_summon_lightning", CodexFamily.WITCHCRAFT, 32, false,
                        List.of(id("ritual")), List.of()),
                node("ender_return_to_respawn", CodexFamily.WITCHCRAFT, 32, false,
                        List.of(id("ritual")), List.of()),
                node("summon_chimera", CodexFamily.WITCHCRAFT, 0, false, List.of(id("ritual"), id("familiar")), List.of()),
                node("ender_recall_bound", CodexFamily.WITCHCRAFT, 32, false,
                        List.of(id("ritual")), List.of()),
                node("ender_follow_bond", CodexFamily.WITCHCRAFT, 32, false,
                        List.of(id("ritual")), List.of()),
                node("ender_swap", CodexFamily.WITCHCRAFT, 32, false,
                        List.of(id("ritual")), List.of()),
                node("ender_mutation_feather", CodexFamily.WITCHCRAFT, 32, false,
                        List.of(id("ritual")), List.of()),
                node("ember_gate", CodexFamily.WORLD, 0, false, List.of(), List.of()),
                node("ember_realm", CodexFamily.WORLD, 0, false, List.of(id("ember_gate")), List.of()),
                node("ember_depths", CodexFamily.WORLD, 0, false, List.of(id("ember_gate")), List.of()),
                node("ember_wildlife", CodexFamily.WORLD, 0, false, List.of(id("ember_gate")), List.of()),
                node("ember_harbor", CodexFamily.WORLD, 0, false, List.of(id("ember_gate")), List.of()),
                node("ember_omens", CodexFamily.WORLD, 0, false, List.of(id("ember_gate")), List.of()),
                node("ember_craft", CodexFamily.WORLD, 0, false, List.of(id("ember_gate")), List.of()),
                node("ember_predators", CodexFamily.WORLD, 0, false, List.of(id("ember_gate")), List.of()));
    }

    private static CodexNode node(String name, String family, float cog, boolean forbidden,
                                  List<ResourceLocation> prerequisites, List<ResourceLocation> recipes) {
        List<ResourceLocation> discoveries = switch (name) {
            case "words" -> List.of(CodexDiscovery.FIRST_WORD);
            case "ember_gate" -> List.of(new ResourceLocation(EmberKnowledge.CORE), new ResourceLocation(EmberKnowledge.SAMPLE));
            default -> List.of();
        };
        return new CodexNode(id(name), family, forbidden, cog, discoveries,
                prerequisites, List.of(CodexStage.of()),
                pages(name),
                recipes, CodexReward.unlock(id("codex/" + name)));
    }


    private static List<CodexPage> pages(String name) {
        List<String> sections = switch (name) {
            case "sanity" -> List.of(
                    "stage1",
                    "chapter.brewing_stand");
            case "inscription" -> List.of(
                    "chapter.inscription_table",
                    "chapter.magic_brush");
            case "wand" -> List.of(
                    "chapter.assembly");
            case "source_energy" -> List.of(
                    "chapter.source_workbench");
            case "candles" -> List.of(
                    "chapter.candelabra");
            case "black_goat_mother" -> List.of(
                    "chapter.mother_altar",
                    "chapter.altar_stone",
                    "chapter.offering_pedestal");
            case "soul_crystal" -> List.of(
                    "chapter.soul_crystal");
            case "crushing" -> List.of(
                    "chapter.manual_crusher");
            case "distilling" -> List.of(
                    "chapter.distiller");
            case "source_machines" -> List.of(
                    "chapter.source_crusher",
                    "chapter.source_distiller");
            case "transmutation" -> List.of(
                    "chapter.biomass_converter",
                    "chapter.source_transmutation_furnace",
                    "appendix.moonlight_brocade",
                    "appendix.abyssal_slime",
                    "appendix.abyssal_soft_hide",
                    "appendix.alchemical_white_salt",
                    "appendix.antimagic_crystal",
                    "appendix.ash_crystal",
                    "appendix.aurum",
                    "appendix.blood_iron",
                    "appendix.conductive_alloy",
                    "appendix.corroded_copper",
                    "appendix.dream_crystal",
                    "appendix.flawless_silver",
                    "appendix.fool_gold_block",
                    "appendix.ice_frost_hide",
                    "appendix.molten_fiber",
                    "appendix.molten_steel",
                    "appendix.moonshadow_silver",
                    "appendix.polar_silver",
                    "appendix.shadow_iron",
                    "appendix.sinking_lead",
                    "appendix.soul_bone_block",
                    "appendix.source_energy_crystal",
                    "appendix.source_energy_fiber",
                    "appendix.source_silk",
                    "appendix.source_superconducting_fabric",
                    "appendix.source_superconducting_gold",
                    "appendix.star_dragon_hide",
                    "appendix.star_mithril",
                    "appendix.starlight_stone",
                    "appendix.storm_copper",
                    "appendix.transmutation_core",
                    "appendix.void_obsidian",
                    "appendix.windwhisper_thread",
                    "appendix.carbonized_flesh",
                    "appendix.moon_salt",
                    "appendix.philosophers_stone",
                    "appendix.sage_alloy",
                    "appendix.sage_brocade",
                    "appendix.sage_hide",
                    "appendix.bone_leather",
                    "appendix.strong_acid_soft_hide",
                    "appendix.soul_binding_band",
                    "appendix.void_fine_silk",
                    "appendix.source_weave",
                    "appendix.sulfurous_acid",
                    "appendix.shadow_beast_hide",
                    "appendix.thunder_beast_hide",
                    "appendix.pure_dragon_hide",
                    "appendix.glow_hide",
                    "appendix.dream_skin",
                    "appendix.holy_light_thread",
                    "appendix.extreme_cold_fiber",
                    "appendix.thunder_thread",
                    "appendix.corrupted_thread",
                    "appendix.active_vine_silk",
                    "appendix.abyssal_soft_thread",
                    "appendix.scorching_sun_brocade",
                    "appendix.underworld_soul_silk",
                    "appendix.antimagic_silk",
                    "appendix.flourishing_brocade",
                    "appendix.thunderlight_luo_silk",
                    "appendix.dream_gauze",
                    "appendix.frost_spun_silk");
            case "life_fusion" -> List.of(
                    "chapter.life_furnace",
                    "appendix.active_protoplasm",
                    "appendix.red_material",
                    "appendix.biomass",
                    "appendix.compressed_biomass",
                    "appendix.ultimate_biomass");
            case "armor_forge" -> List.of(
                    "chapter.armor_forge");
            case "familiar" -> List.of(
                    "chapter.familiar_workbench",
                    "chapter.familiar_refitter",
                    "chapter.activation_infuser");
            case "chimera" -> List.of(
                    "chapter.chimera_furnace",
                    "appendix.chimera_stitched_hide",
                    "appendix.chimera_hide",
                    "appendix.chimera_core");
            case "crucible" -> List.of(
                    "chapter.crucible",
                    "appendix.slaked_lime_bottle");
            case "oven" -> List.of(
                    "chapter.witch_oven",
                    "appendix.wood_ash",
                    "appendix.grass_ash",
                    "appendix.quicklime");
            case "herbs" -> List.of(
                    "chapter.conversion",
                    "appendix.transmutation_dust");
            case "fume" -> List.of(
                    "chapter.collection");
            case "brewing" -> List.of(
                    "chapter.crucible_brewing");
            case "ritual" -> List.of(
                    "chapter.core",
                    "chapter.pedestal",
                    "chapter.stabilizers");
            default -> List.of("stage1");
        };
        return sections.stream().map(section -> new CodexPage(0, section)).toList();
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
