package com.example.akaishi.forbidden.codex;

import com.example.akaishi.AkaishiMod;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.minecraft.resources.ResourceLocation;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The research entries and their stable save IDs. */
public final class CodexTable {

    private static final List<CodexNode> NODES = build();

    private CodexTable() {
    }

    /** 全部节点（顺序即界面列表顺序；分类过滤由 {@link #byTier} 负责） */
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

    /** 某一级分类下的节点（页签用） */
    public static List<CodexNode> byTier(CodexTier tier) {
        List<CodexNode> found = new ArrayList<>();
        for (CodexNode node : NODES) {
            if (node.tier() == tier) {
                found.add(node);
            }
        }
        return List.copyOf(found);
    }

    /**
     * 把 {@code nodeId} 当前置的<b>后继节点</b>（"读完这页之后能顺着往下读什么"）。
     *
     * <p>关系页（{@link CodexPage.Type#RELATIONS}）要列"前置 + 后继"，
     * 而前置可由节点自带字段直读、后继必须反查——反查只有本表做得到（图是私有的），
     * 故在这里开一个只读入口，免得界面自己遍历全表重建一张图。
     */
    public static List<CodexNode> dependentsOf(@Nullable ResourceLocation nodeId) {
        if (nodeId == null) {
            return List.of();
        }
        List<CodexNode> found = new ArrayList<>();
        for (CodexNode node : NODES) {
            if (node.requiredNodes().contains(nodeId)) {
                found.add(node);
            }
        }
        return List.copyOf(found);
    }

    private static List<CodexNode> build() {
        return List.of(
                node("forbidden_codex", CodexTier.SIMPLE, CodexFamily.WORLD, -320, -85, 0, Items.BOOK,
                        List.of(), List.of(id("forbidden_hex_forbidden_codex"), id("knowledge_fragment"))),
                node("sanity", CodexTier.SIMPLE, CodexFamily.WORLD, -248, -85, 3, Items.SPIDER_EYE,
                        List.of(id("forbidden_codex")), List.of()),
                node("words", CodexTier.SIMPLE, CodexFamily.SPELLCRAFT, -140, -85, 0, Items.PAPER,
                        List.of(id("forbidden_codex")), List.of(id("knowledge_fragment"))),
                node("inscription", CodexTier.SIMPLE, CodexFamily.SPELLCRAFT, -68, -85, 6, Items.WRITABLE_BOOK,
                        List.of(id("words")), List.of(id("source_forbidden_hex_inscription_table"), id("source_forbidden_hex_magic_brush"))),
                node("wand", CodexTier.SIMPLE, CodexFamily.SPELLCRAFT, -140, -29, 6, Items.STICK,
                        List.of(id("words")), List.of(id("forbidden_hex_wand"))),
                node("source_energy", CodexTier.SIMPLE, CodexFamily.SOURCE, 40, -85, 0, Items.AMETHYST_SHARD,
                        List.of(id("forbidden_codex")), List.of(id("source_workbench"), id("forbidden_hex_source_altar"))),
                node("candles", CodexTier.SIMPLE, CodexFamily.SOURCE, 112, -85, 6, Items.CANDLE,
                        List.of(id("source_energy")), List.of(id("source_forbidden_hex_candelabrum"), id("source_forbidden_hex_large_candelabrum"))),
                node("black_goat_mother", CodexTier.MAD, CodexFamily.SOURCE, 40, -29, 30, Items.CRYING_OBSIDIAN,
                        List.of(id("source_energy")), List.of(id("source_forbidden_hex_mother_altar"), id("source_forbidden_hex_altar_stone"), id("source_forbidden_hex_offering_pedestal"), id("source_forbidden_hex_sacred_candelabrum"))),
                node("soul_crystal", CodexTier.MAD, CodexFamily.SOURCE, 112, -29, 30, Items.SOUL_LANTERN,
                        List.of(id("black_goat_mother")), List.of(id("source_soul_fragment"), id("soul_crystal_tier"))),
                node("crushing", CodexTier.SIMPLE, CodexFamily.ALCHEMY, -214, 117, 0, Items.FLINT,
                        List.of(id("forbidden_codex")), List.of(id("alchemy/manual_crusher"))),
                node("distilling", CodexTier.SIMPLE, CodexFamily.ALCHEMY, -142, 117, 9, Items.GLASS_BOTTLE,
                        List.of(id("crushing")), List.of(id("alchemy/distiller"))),
                node("source_machines", CodexTier.MAD, CodexFamily.ALCHEMY, -214, 173, 30, Items.COPPER_INGOT,
                        List.of(id("distilling"), id("source_energy")), List.of(id("alchemy/source_crusher"), id("alchemy/source_distiller"))),
                node("transmutation", CodexTier.MAD, CodexFamily.ALCHEMY, -142, 173, 30, Items.BLAZE_POWDER,
                        List.of(id("source_machines")), List.of(id("source_biomass_converter"),
                                id("source_source_transmutation_furnace"),
                                id("materials/abyssal_slime"),
                                id("materials/abyssal_soft_hide"),
                                id("materials/alchemical_white_salt"),
                                id("materials/antimagic_crystal"),
                                id("materials/ash_crystal"),
                                id("materials/aurum"),
                                id("materials/blood_iron"),
                                id("materials/conductive_alloy"),
                                id("materials/corroded_copper"),
                                id("materials/dream_crystal"),
                                id("materials/flawless_silver"),
                                id("materials/fool_gold_block"),
                                id("materials/ice_frost_hide"),
                                id("materials/molten_fiber"),
                                id("materials/molten_steel"),
                                id("materials/moonshadow_silver"),
                                id("materials/polar_silver"),
                                id("materials/shadow_iron"),
                                id("materials/sinking_lead"),
                                id("materials/soul_bone_block"),
                                id("materials/source_energy_crystal"),
                                id("materials/source_energy_fiber"),
                                id("materials/source_silk"),
                                id("materials/source_superconducting_fabric"),
                                id("materials/source_superconducting_gold"),
                                id("materials/star_dragon_hide"),
                                id("materials/star_mithril"),
                                id("materials/starlight_stone"),
                                id("materials/storm_copper"),
                                id("materials/transmutation_core"),
                                id("materials/void_obsidian"))),
                node("life_fusion", CodexTier.MAD, CodexFamily.ALCHEMY, -214, 229, 33, Items.GOLDEN_APPLE,
                        List.of(id("transmutation")), List.of(id("source_life_furnace"),
                                id("materials/active_protoplasm"),
                                id("materials/red_material"))),
                node("armor_forge", CodexTier.MAD, CodexFamily.ALCHEMY, -142, 229, 30, Items.ANVIL,
                        List.of(id("crushing")), List.of(id("armor_forge"))),
                node("familiar", CodexTier.MAD, CodexFamily.ALCHEMY, -214, 285, 33, Items.BONE,
                        List.of(id("transmutation")), List.of(id("source_familiar_workbench"), id("familiar_refitter"), id("source_activation_infuser"))),
                node("chimera", CodexTier.FORBIDDEN, CodexFamily.ALCHEMY, -142, 285, 70, Items.NETHER_STAR,
                        List.of(id("familiar"), id("life_fusion"), id("ritual")), List.of(id("source_chimera_furnace"),
                                id("materials/chimera_stitched_hide"))),
                node("crucible", CodexTier.SIMPLE, CodexFamily.WITCHCRAFT, 100, 117, 0, Items.CAULDRON,
                        List.of(id("forbidden_codex")), List.of(id("forbidden_hex_crucible"))),
                node("oven", CodexTier.SIMPLE, CodexFamily.WITCHCRAFT, 172, 117, 3, Items.CHARCOAL,
                        List.of(id("crucible")), List.of(id("forbidden_hex_witch_oven"))),
                node("herbs", CodexTier.SIMPLE, CodexFamily.WITCHCRAFT, 100, 173, 6, Items.WHEAT_SEEDS,
                        List.of(id("crucible")), List.of()),
                node("fume", CodexTier.MAD, CodexFamily.WITCHCRAFT, 172, 173, 30, Items.DRAGON_BREATH,
                        List.of(id("oven"), id("distilling")), List.of()),
                node("brewing", CodexTier.MAD, CodexFamily.WITCHCRAFT, 100, 229, 30, Items.POTION,
                        List.of(id("herbs")), List.of()),
                node("ritual", CodexTier.MAD, CodexFamily.WITCHCRAFT, 172, 229, 32, Items.AMETHYST_CLUSTER,
                        List.of(id("fume")), List.of(id("source_forbidden_hex_ritual_core"), id("source_forbidden_hex_ritual_pedestal"), id("source_forbidden_hex_ritual_chalk_overworld"), id("source_forbidden_hex_ritual_chalk_nether"), id("source_forbidden_hex_ritual_chalk_end"), id("source_forbidden_hex_ritual_dagger"))),
                node("white_skip_night", CodexTier.MAD, CodexFamily.WITCHCRAFT, 100, 285, 32, Items.BELL,
                        List.of(id("ritual")), List.of()),
                node("red_summon_lightning", CodexTier.MAD, CodexFamily.WITCHCRAFT, 172, 285, 32, Items.LIGHTNING_ROD,
                        List.of(id("ritual")), List.of()),
                node("ender_return_to_respawn", CodexTier.MAD, CodexFamily.WITCHCRAFT, 100, 341, 32, Items.ENDER_PEARL,
                        List.of(id("ritual")), List.of()));
    }

    private static CodexNode node(String name, CodexTier tier, String family, int x, int y, float cog, Item icon,
                                  List<ResourceLocation> prerequisites, List<ResourceLocation> recipes) {
        return new CodexNode(id(name), tier, family, x, y, tier == CodexTier.FORBIDDEN, () -> new ItemStack(icon),
                cog, name.equals("words") ? List.of(CodexDiscovery.FIRST_WORD) : List.of(),
                prerequisites, List.of(CodexStage.of()),
                List.of(CodexPage.text(0, "stage1", "hint"), CodexPage.conditions(), CodexPage.rewards(),
                        CodexPage.relations(), CodexPage.recipes()),
                recipes, CodexReward.unlock(id("codex/" + name)), "");
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
