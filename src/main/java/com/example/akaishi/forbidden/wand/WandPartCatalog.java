package com.example.akaishi.forbidden.wand;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 法杖部件目录（2026-12-06 重做 v2，唯一数据源）。
 *
 * <p>由协作目录 {@code 引导书统筹_20261206/scripts/gen_wand_code.py} 从 {@code wand_parts_spec.json} 生成，
 * 不要手改：改规格后重新生成。部位按材料大类对应：金属→杖端，皮革→杖柄，线/丝绸→杖芯；
 * 每种模组材料出普通与活化两件。数值键与 {@code ReworkPartCatalog.Stat} 同名；
 * {@code SPELL_POWER} 为加算法强点数，与护甲法强相加进入古代魔法的“1 + 法强”项。
 * 颜色 -1 表示取 {@code FamiliarMaterialColors} 的材料色。
 */
public final class WandPartCatalog {
    public enum Kind { TIP, HANDLE, CORE }

    public record Entry(String id, Kind kind, String materialItem, boolean activated, String tier,
                        String sourceId, String inkId, int color, String values) {
        public Map<String, String> valueMap() {
            Map<String, String> map = new LinkedHashMap<>();
            if (values.isEmpty()) return map;
            for (String pair : values.split(";")) {
                String[] kv = pair.split("=", 2);
                map.put(kv[0], kv[1]);
            }
            return map;
        }
    }

    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();

    static {
        add("forbidden_hex_wand_tip_copper", Kind.TIP, "minecraft:copper_ingot", false, "vanilla_low", "", "", 0xE07B53, "SPELL_POWER=0.016;COST=0.968");
        add("forbidden_hex_wand_tip_iron", Kind.TIP, "minecraft:iron_ingot", false, "vanilla_low", "", "", 0xD8D8D8, "SPELL_POWER=0.036;CAST_TIME=1.016");
        add("forbidden_hex_wand_tip_gold", Kind.TIP, "minecraft:gold_ingot", false, "vanilla", "", "", 0xFAD64A, "SPELL_POWER=0.02;CAST_TIME=0.96;COOLDOWN=0.985");
        add("forbidden_hex_wand_tip_amethyst", Kind.TIP, "minecraft:amethyst_block", false, "vanilla", "", "", 0xA77BD8, "SPELL_POWER=0.02;COOLDOWN=0.96");
        add("forbidden_hex_wand_tip_diamond", Kind.TIP, "minecraft:diamond", false, "intermediate", "", "", 0x5DECD5, "SPELL_POWER=0.075");
        add("forbidden_hex_wand_tip_echo", Kind.TIP, "minecraft:echo_shard", false, "advanced", "san", "", 0x1D6670, "SPELL_POWER=0.04;COOLDOWN=0.92;SOURCE_COST=0.92;SOURCE_COOLDOWN=0.95");
        add("forbidden_hex_wand_tip_netherite", Kind.TIP, "minecraft:netherite_ingot", false, "advanced", "", "", 0x5A5458, "SPELL_POWER=0.1;ATTACK_COOLDOWN=0.92;ATTACK_COST=0.94;DEFENSE_COST=1.03");
        add("forbidden_hex_wand_tip_nether_star", Kind.TIP, "minecraft:nether_star", false, "ultimate", "", "", 0xF2F2D0, "SPELL_POWER=0.13;COOLDOWN=0.896");
        add("forbidden_hex_wand_tip_starfallen_iron", Kind.TIP, "forbidden_hex:starfallen_iron", false, "basic", "", "", -1, "SPELL_POWER=0.075;CAST_TIME=1.02");
        add("forbidden_hex_wand_tip_starfallen_iron_active", Kind.TIP, "forbidden_hex:starfallen_iron", true, "basic", "", "", -1, "SPELL_POWER=0.094;CAST_TIME=1.025");
        add("forbidden_hex_wand_tip_molten_steel", Kind.TIP, "forbidden_hex:molten_steel", false, "basic", "", "chi", -1, "SPELL_POWER=0.02;ATTACK_COOLDOWN=0.96;ATTACK_COST=0.97;DEFENSE_COST=1.015;INK_COST=0.95");
        add("forbidden_hex_wand_tip_molten_steel_active", Kind.TIP, "forbidden_hex:molten_steel", true, "basic", "", "chi", -1, "SPELL_POWER=0.025;ATTACK_COOLDOWN=0.95;ATTACK_COST=0.963;DEFENSE_COST=1.019;INK_COST=0.938");
        add("forbidden_hex_wand_tip_shadow_iron", Kind.TIP, "forbidden_hex:shadow_iron", false, "basic", "dark", "", -1, "SPELL_POWER=0.02;SOURCE_COST=0.96;SOURCE_COOLDOWN=0.975;EXTRA_POOL=1.08;EXTRA_POOL_FLAT=60");
        add("forbidden_hex_wand_tip_shadow_iron_active", Kind.TIP, "forbidden_hex:shadow_iron", true, "basic", "dark", "", -1, "SPELL_POWER=0.025;SOURCE_COST=0.95;SOURCE_COOLDOWN=0.969;EXTRA_POOL=1.1;EXTRA_POOL_FLAT=75");
        add("forbidden_hex_wand_tip_flawless_silver", Kind.TIP, "forbidden_hex:flawless_silver", false, "basic", "white", "", -1, "SPELL_POWER=0.05;SOURCE_COST=0.96;SOURCE_COOLDOWN=0.975");
        add("forbidden_hex_wand_tip_flawless_silver_active", Kind.TIP, "forbidden_hex:flawless_silver", true, "basic", "white", "", -1, "SPELL_POWER=0.062;SOURCE_COST=0.95;SOURCE_COOLDOWN=0.969");
        add("forbidden_hex_wand_tip_polar_silver", Kind.TIP, "forbidden_hex:polar_silver", false, "intermediate", "", "", -1, "SPELL_POWER=0.03;COOLDOWN=0.94;DEFENSE_COOLDOWN=0.94;DEFENSE_COST=0.955;ATTACK_COST=1.022");
        add("forbidden_hex_wand_tip_polar_silver_active", Kind.TIP, "forbidden_hex:polar_silver", true, "intermediate", "", "", -1, "SPELL_POWER=0.037;COOLDOWN=0.925;DEFENSE_COOLDOWN=0.925;DEFENSE_COST=0.944;ATTACK_COST=1.028");
        add("forbidden_hex_wand_tip_moonshadow_silver", Kind.TIP, "forbidden_hex:moonshadow_silver", false, "intermediate", "san", "", -1, "SPELL_POWER=0.03;SOURCE_COST=0.94;SOURCE_COOLDOWN=0.963;EXTRA_POOL=1.12;EXTRA_POOL_FLAT=90");
        add("forbidden_hex_wand_tip_moonshadow_silver_active", Kind.TIP, "forbidden_hex:moonshadow_silver", true, "intermediate", "san", "", -1, "SPELL_POWER=0.037;SOURCE_COST=0.925;SOURCE_COOLDOWN=0.953;EXTRA_POOL=1.15;EXTRA_POOL_FLAT=112");
        add("forbidden_hex_wand_tip_storm_copper", Kind.TIP, "forbidden_hex:storm_copper", false, "intermediate", "", "ju", -1, "SPELL_POWER=0.03;CAST_TIME=0.94;COOLDOWN=0.978;INK_COST=0.925");
        add("forbidden_hex_wand_tip_storm_copper_active", Kind.TIP, "forbidden_hex:storm_copper", true, "intermediate", "", "ju", -1, "SPELL_POWER=0.037;CAST_TIME=0.925;COOLDOWN=0.972;INK_COST=0.906");
        add("forbidden_hex_wand_tip_corroded_copper", Kind.TIP, "forbidden_hex:corroded_copper", false, "intermediate", "", "shi", -1, "SPELL_POWER=0.03;COST=0.94;INK_COST=0.925");
        add("forbidden_hex_wand_tip_corroded_copper_active", Kind.TIP, "forbidden_hex:corroded_copper", true, "intermediate", "", "shi", -1, "SPELL_POWER=0.037;COST=0.925;INK_COST=0.906");
        add("forbidden_hex_wand_tip_aurum", Kind.TIP, "forbidden_hex:aurum", false, "advanced", "", "yao", -1, "SPELL_POWER=0.1;INK_COST=0.9");
        add("forbidden_hex_wand_tip_aurum_active", Kind.TIP, "forbidden_hex:aurum", true, "advanced", "", "yao", -1, "SPELL_POWER=0.125;INK_COST=0.875");
        add("forbidden_hex_wand_tip_sinking_lead", Kind.TIP, "forbidden_hex:sinking_lead", false, "advanced", "", "rang", -1, "SPELL_POWER=0.09;CAST_TIME=1.04;DEFENSE_COOLDOWN=0.92;DEFENSE_COST=0.94;ATTACK_COST=1.03;INK_COST=0.9");
        add("forbidden_hex_wand_tip_sinking_lead_active", Kind.TIP, "forbidden_hex:sinking_lead", true, "advanced", "", "rang", -1, "SPELL_POWER=0.113;CAST_TIME=1.05;DEFENSE_COOLDOWN=0.9;DEFENSE_COST=0.925;ATTACK_COST=1.038;INK_COST=0.875");
        add("forbidden_hex_wand_tip_fool_gold_block", Kind.TIP, "forbidden_hex:fool_gold_block", false, "advanced", "", "hun", -1, "SPELL_POWER=0.04;REGEN_EFF=1.16;INK_COST=0.9");
        add("forbidden_hex_wand_tip_fool_gold_block_active", Kind.TIP, "forbidden_hex:fool_gold_block", true, "advanced", "", "hun", -1, "SPELL_POWER=0.05;REGEN_EFF=1.2;INK_COST=0.875");
        add("forbidden_hex_wand_tip_blood_iron", Kind.TIP, "forbidden_hex:blood_iron", false, "advanced", "life", "", -1, "SPELL_POWER=0.04;SOURCE_COST=0.92;SOURCE_COOLDOWN=0.95;ATTACK_COOLDOWN=0.92;ATTACK_COST=0.94;DEFENSE_COST=1.03");
        add("forbidden_hex_wand_tip_blood_iron_active", Kind.TIP, "forbidden_hex:blood_iron", true, "advanced", "life", "", -1, "SPELL_POWER=0.05;SOURCE_COST=0.9;SOURCE_COOLDOWN=0.938;ATTACK_COOLDOWN=0.9;ATTACK_COST=0.925;DEFENSE_COST=1.038");
        add("forbidden_hex_wand_tip_star_mithril", Kind.TIP, "forbidden_hex:star_mithril", false, "ultimate", "", "xing", -1, "SPELL_POWER=0.13;EXTRA_POOL=1.208;EXTRA_POOL_FLAT=156;INK_COST=0.87");
        add("forbidden_hex_wand_tip_star_mithril_active", Kind.TIP, "forbidden_hex:star_mithril", true, "ultimate", "", "xing", -1, "SPELL_POWER=0.163;EXTRA_POOL=1.26;EXTRA_POOL_FLAT=195;INK_COST=0.838");
        add("forbidden_hex_wand_tip_conductive_alloy", Kind.TIP, "forbidden_hex:conductive_alloy", false, "ultimate", "", "", -1, "SPELL_POWER=0.052;CAST_TIME=0.896;COOLDOWN=0.857");
        add("forbidden_hex_wand_tip_conductive_alloy_active", Kind.TIP, "forbidden_hex:conductive_alloy", true, "ultimate", "", "", -1, "SPELL_POWER=0.065;CAST_TIME=0.87;COOLDOWN=0.821");
        add("forbidden_hex_wand_tip_source_superconducting_gold", Kind.TIP, "forbidden_hex:source_superconducting_gold", false, "ultimate", "", "", -1, "SPELL_POWER=0.052;COOLDOWN=0.896;COST=0.896");
        add("forbidden_hex_wand_tip_source_superconducting_gold_active", Kind.TIP, "forbidden_hex:source_superconducting_gold", true, "ultimate", "", "", -1, "SPELL_POWER=0.065;COOLDOWN=0.87;COST=0.87");
        add("forbidden_hex_wand_tip_sage_alloy", Kind.TIP, "forbidden_hex:sage_alloy", false, "apex", "", "", -1, "SPELL_POWER=0.16;COST=0.872;COOLDOWN=0.872");
        add("forbidden_hex_wand_tip_sage_alloy_active", Kind.TIP, "forbidden_hex:sage_alloy", true, "apex", "", "", -1, "SPELL_POWER=0.2;COST=0.84;COOLDOWN=0.84");
        add("forbidden_hex_wand_handle_wood", Kind.HANDLE, "minecraft:oak_log", false, "vanilla_low", "", "", 0x9C7A4A, "EXTRA_POOL=1.08");
        add("forbidden_hex_wand_handle_bone", Kind.HANDLE, "minecraft:bone_block", false, "vanilla", "", "", 0xE6E0C8, "EXTRA_POOL=1.1;DEFENSE_COOLDOWN=0.96;DEFENSE_COST=0.97;ATTACK_COST=1.015");
        add("forbidden_hex_wand_handle_hardened_leather", Kind.HANDLE, "forbidden_hex:hardened_leather", false, "basic", "", "", -1, "EXTRA_POOL=1.1;DEFENSE_COOLDOWN=0.96;DEFENSE_COST=0.97;ATTACK_COST=1.015");
        add("forbidden_hex_wand_handle_hardened_leather_active", Kind.HANDLE, "forbidden_hex:hardened_leather", true, "basic", "", "", -1, "EXTRA_POOL=1.125;DEFENSE_COOLDOWN=0.95;DEFENSE_COST=0.963;ATTACK_COST=1.019");
        add("forbidden_hex_wand_handle_carbonized_flesh", Kind.HANDLE, "forbidden_hex:carbonized_flesh", false, "basic", "", "chi", -1, "EXTRA_POOL=1.1;ATTACK_COOLDOWN=0.96;ATTACK_COST=0.97;DEFENSE_COST=1.015;INK_COST=0.95");
        add("forbidden_hex_wand_handle_carbonized_flesh_active", Kind.HANDLE, "forbidden_hex:carbonized_flesh", true, "basic", "", "chi", -1, "EXTRA_POOL=1.125;ATTACK_COOLDOWN=0.95;ATTACK_COST=0.963;DEFENSE_COST=1.019;INK_COST=0.938");
        add("forbidden_hex_wand_handle_active_protoplasm", Kind.HANDLE, "forbidden_hex:active_protoplasm", false, "basic", "life", "", -1, "EXTRA_POOL=1.1;SOURCE_COST=0.96;SOURCE_COOLDOWN=0.975;REGEN_EFF=1.08");
        add("forbidden_hex_wand_handle_active_protoplasm_active", Kind.HANDLE, "forbidden_hex:active_protoplasm", true, "basic", "life", "", -1, "EXTRA_POOL=1.125;SOURCE_COST=0.95;SOURCE_COOLDOWN=0.969;REGEN_EFF=1.1");
        add("forbidden_hex_wand_handle_abyssal_slime", Kind.HANDLE, "forbidden_hex:abyssal_slime", false, "basic", "", "yuan", -1, "EXTRA_POOL=1.18;EXTRA_POOL_FLAT=60;INK_COST=0.95");
        add("forbidden_hex_wand_handle_abyssal_slime_active", Kind.HANDLE, "forbidden_hex:abyssal_slime", true, "basic", "", "yuan", -1, "EXTRA_POOL=1.225;EXTRA_POOL_FLAT=75;INK_COST=0.938");
        add("forbidden_hex_wand_handle_ice_frost_hide", Kind.HANDLE, "forbidden_hex:ice_frost_hide", false, "intermediate", "", "", -1, "EXTRA_POOL=1.15;COOLDOWN=0.94");
        add("forbidden_hex_wand_handle_ice_frost_hide_active", Kind.HANDLE, "forbidden_hex:ice_frost_hide", true, "intermediate", "", "", -1, "EXTRA_POOL=1.188;COOLDOWN=0.925");
        add("forbidden_hex_wand_handle_abyssal_soft_hide", Kind.HANDLE, "forbidden_hex:abyssal_soft_hide", false, "intermediate", "", "", -1, "EXTRA_POOL=1.27;EXTRA_POOL_FLAT=90;DEFENSE_COOLDOWN=0.94;DEFENSE_COST=0.955;ATTACK_COST=1.022");
        add("forbidden_hex_wand_handle_abyssal_soft_hide_active", Kind.HANDLE, "forbidden_hex:abyssal_soft_hide", true, "intermediate", "", "", -1, "EXTRA_POOL=1.337;EXTRA_POOL_FLAT=112;DEFENSE_COOLDOWN=0.925;DEFENSE_COST=0.944;ATTACK_COST=1.028");
        add("forbidden_hex_wand_handle_shriveled_eyeball", Kind.HANDLE, "forbidden_hex:shriveled_eyeball", false, "intermediate", "san", "", -1, "EXTRA_POOL=1.15;SOURCE_COST=0.94;SOURCE_COOLDOWN=0.963");
        add("forbidden_hex_wand_handle_shriveled_eyeball_active", Kind.HANDLE, "forbidden_hex:shriveled_eyeball", true, "intermediate", "san", "", -1, "EXTRA_POOL=1.188;SOURCE_COST=0.925;SOURCE_COOLDOWN=0.953");
        add("forbidden_hex_wand_handle_shadow_beast_hide", Kind.HANDLE, "forbidden_hex:shadow_beast_hide", false, "intermediate", "dark", "", -1, "EXTRA_POOL=1.15;SOURCE_COST=0.94;SOURCE_COOLDOWN=0.963;ATTACK_COOLDOWN=0.94;ATTACK_COST=0.955;DEFENSE_COST=1.022");
        add("forbidden_hex_wand_handle_shadow_beast_hide_active", Kind.HANDLE, "forbidden_hex:shadow_beast_hide", true, "intermediate", "dark", "", -1, "EXTRA_POOL=1.188;SOURCE_COST=0.925;SOURCE_COOLDOWN=0.953;ATTACK_COOLDOWN=0.925;ATTACK_COST=0.944;DEFENSE_COST=1.028");
        add("forbidden_hex_wand_handle_glow_hide", Kind.HANDLE, "forbidden_hex:glow_hide", false, "advanced", "white", "yao", -1, "EXTRA_POOL=1.2;SOURCE_COST=0.92;SOURCE_COOLDOWN=0.95;INK_COST=0.9");
        add("forbidden_hex_wand_handle_glow_hide_active", Kind.HANDLE, "forbidden_hex:glow_hide", true, "advanced", "white", "yao", -1, "EXTRA_POOL=1.25;SOURCE_COST=0.9;SOURCE_COOLDOWN=0.938;INK_COST=0.875");
        add("forbidden_hex_wand_handle_bone_leather", Kind.HANDLE, "forbidden_hex:bone_leather", false, "advanced", "", "rang", -1, "EXTRA_POOL=1.2;DEFENSE_COOLDOWN=0.92;DEFENSE_COST=0.94;ATTACK_COST=1.03;REGEN_EFF=1.16;INK_COST=0.9");
        add("forbidden_hex_wand_handle_bone_leather_active", Kind.HANDLE, "forbidden_hex:bone_leather", true, "advanced", "", "rang", -1, "EXTRA_POOL=1.25;DEFENSE_COOLDOWN=0.9;DEFENSE_COST=0.925;ATTACK_COST=1.038;REGEN_EFF=1.2;INK_COST=0.875");
        add("forbidden_hex_wand_handle_thunder_beast_hide", Kind.HANDLE, "forbidden_hex:thunder_beast_hide", false, "advanced", "", "ju", -1, "EXTRA_POOL=1.2;CAST_TIME=0.92;COOLDOWN=0.97;INK_COST=0.9");
        add("forbidden_hex_wand_handle_thunder_beast_hide_active", Kind.HANDLE, "forbidden_hex:thunder_beast_hide", true, "advanced", "", "ju", -1, "EXTRA_POOL=1.25;CAST_TIME=0.9;COOLDOWN=0.963;INK_COST=0.875");
        add("forbidden_hex_wand_handle_pure_dragon_hide", Kind.HANDLE, "forbidden_hex:pure_dragon_hide", false, "advanced", "", "", -1, "EXTRA_POOL=1.36;SPELL_POWER=0.06;EXTRA_POOL_FLAT=120");
        add("forbidden_hex_wand_handle_pure_dragon_hide_active", Kind.HANDLE, "forbidden_hex:pure_dragon_hide", true, "advanced", "", "", -1, "EXTRA_POOL=1.45;SPELL_POWER=0.075;EXTRA_POOL_FLAT=150");
        add("forbidden_hex_wand_handle_dream_skin", Kind.HANDLE, "forbidden_hex:dream_skin", false, "ultimate", "san", "xu", -1, "EXTRA_POOL=1.26;SOURCE_COST=0.896;SOURCE_COOLDOWN=0.935;REGEN_EFF=1.208;INK_COST=0.87");
        add("forbidden_hex_wand_handle_dream_skin_active", Kind.HANDLE, "forbidden_hex:dream_skin", true, "ultimate", "san", "xu", -1, "EXTRA_POOL=1.325;SOURCE_COST=0.87;SOURCE_COOLDOWN=0.919;REGEN_EFF=1.26;INK_COST=0.838");
        add("forbidden_hex_wand_handle_strong_acid_soft_hide", Kind.HANDLE, "forbidden_hex:strong_acid_soft_hide", false, "ultimate", "", "shi", -1, "EXTRA_POOL=1.26;ATTACK_COOLDOWN=0.896;ATTACK_COST=0.922;DEFENSE_COST=1.039;INK_COST=0.87");
        add("forbidden_hex_wand_handle_strong_acid_soft_hide_active", Kind.HANDLE, "forbidden_hex:strong_acid_soft_hide", true, "ultimate", "", "shi", -1, "EXTRA_POOL=1.325;ATTACK_COOLDOWN=0.87;ATTACK_COST=0.902;DEFENSE_COST=1.049;INK_COST=0.838");
        add("forbidden_hex_wand_handle_star_dragon_hide", Kind.HANDLE, "forbidden_hex:star_dragon_hide", false, "ultimate", "", "xing", -1, "EXTRA_POOL=1.26;SPELL_POWER=0.078;REGEN_EFF=1.208;INK_COST=0.87");
        add("forbidden_hex_wand_handle_star_dragon_hide_active", Kind.HANDLE, "forbidden_hex:star_dragon_hide", true, "ultimate", "", "xing", -1, "EXTRA_POOL=1.325;SPELL_POWER=0.098;REGEN_EFF=1.26;INK_COST=0.838");
        add("forbidden_hex_wand_handle_chimera_stitched_hide", Kind.HANDLE, "forbidden_hex:chimera_stitched_hide", false, "ultimate", "life", "hun", -1, "EXTRA_POOL=1.468;SOURCE_COST=0.896;SOURCE_COOLDOWN=0.935;EXTRA_POOL_FLAT=156;INK_COST=0.87");
        add("forbidden_hex_wand_handle_chimera_stitched_hide_active", Kind.HANDLE, "forbidden_hex:chimera_stitched_hide", true, "ultimate", "life", "hun", -1, "EXTRA_POOL=1.585;SOURCE_COST=0.87;SOURCE_COOLDOWN=0.919;EXTRA_POOL_FLAT=195;INK_COST=0.838");
        add("forbidden_hex_wand_handle_sage_hide", Kind.HANDLE, "forbidden_hex:sage_hide", false, "apex", "", "", -1, "EXTRA_POOL=1.576;EXTRA_POOL_FLAT=192;REGEN_EFF=1.256;COST=0.872");
        add("forbidden_hex_wand_handle_sage_hide_active", Kind.HANDLE, "forbidden_hex:sage_hide", true, "apex", "", "", -1, "EXTRA_POOL=1.72;EXTRA_POOL_FLAT=240;REGEN_EFF=1.32;COST=0.84");
        add("forbidden_hex_wand_core_string", Kind.CORE, "minecraft:string", false, "vanilla_low", "", "", 0xF0F0F0, "SPELL_POWER=0.04");
        add("forbidden_hex_wand_core_phantom", Kind.CORE, "minecraft:phantom_membrane", false, "vanilla", "", "", 0x9DB0A8, "SPELL_POWER=0.05;CAST_TIME=0.96;COOLDOWN=0.985");
        add("forbidden_hex_wand_core_ender", Kind.CORE, "minecraft:ender_pearl", false, "vanilla", "", "", 0x258474, "SPELL_POWER=0.05;COOLDOWN=0.96");
        add("forbidden_hex_wand_core_windwhisper_thread", Kind.CORE, "forbidden_hex:windwhisper_thread", false, "basic", "", "ju", -1, "SPELL_POWER=0.05;CAST_TIME=0.96;COOLDOWN=0.985;INK_COST=0.95");
        add("forbidden_hex_wand_core_windwhisper_thread_active", Kind.CORE, "forbidden_hex:windwhisper_thread", true, "basic", "", "ju", -1, "SPELL_POWER=0.062;CAST_TIME=0.95;COOLDOWN=0.981;INK_COST=0.938");
        add("forbidden_hex_wand_core_shadow_spider_silk", Kind.CORE, "forbidden_hex:shadow_spider_silk", false, "basic", "dark", "", -1, "SPELL_POWER=0.05;SOURCE_COST=0.96;SOURCE_COOLDOWN=0.975");
        add("forbidden_hex_wand_core_shadow_spider_silk_active", Kind.CORE, "forbidden_hex:shadow_spider_silk", true, "basic", "dark", "", -1, "SPELL_POWER=0.062;SOURCE_COST=0.95;SOURCE_COOLDOWN=0.969");
        add("forbidden_hex_wand_core_thorn_fiber", Kind.CORE, "forbidden_hex:thorn_fiber", false, "basic", "", "man", -1, "SPELL_POWER=0.05;ATTACK_COOLDOWN=0.96;ATTACK_COST=0.97;DEFENSE_COST=1.015;INK_COST=0.95");
        add("forbidden_hex_wand_core_thorn_fiber_active", Kind.CORE, "forbidden_hex:thorn_fiber", true, "basic", "", "man", -1, "SPELL_POWER=0.062;ATTACK_COOLDOWN=0.95;ATTACK_COST=0.963;DEFENSE_COST=1.019;INK_COST=0.938");
        add("forbidden_hex_wand_core_phantom_fluff", Kind.CORE, "forbidden_hex:phantom_fluff", false, "intermediate", "san", "", -1, "SPELL_POWER=0.075;SOURCE_COST=0.94;SOURCE_COOLDOWN=0.963");
        add("forbidden_hex_wand_core_phantom_fluff_active", Kind.CORE, "forbidden_hex:phantom_fluff", true, "intermediate", "san", "", -1, "SPELL_POWER=0.094;SOURCE_COST=0.925;SOURCE_COOLDOWN=0.953");
        add("forbidden_hex_wand_core_holy_light_thread", Kind.CORE, "forbidden_hex:holy_light_thread", false, "intermediate", "white", "yao", -1, "SPELL_POWER=0.075;SOURCE_COST=0.94;SOURCE_COOLDOWN=0.963;INK_COST=0.925");
        add("forbidden_hex_wand_core_holy_light_thread_active", Kind.CORE, "forbidden_hex:holy_light_thread", true, "intermediate", "white", "yao", -1, "SPELL_POWER=0.094;SOURCE_COST=0.925;SOURCE_COOLDOWN=0.953;INK_COST=0.906");
        add("forbidden_hex_wand_core_extreme_cold_fiber", Kind.CORE, "forbidden_hex:extreme_cold_fiber", false, "intermediate", "", "", -1, "SPELL_POWER=0.075;COOLDOWN=0.94;DEFENSE_COOLDOWN=0.94;DEFENSE_COST=0.955;ATTACK_COST=1.022");
        add("forbidden_hex_wand_core_extreme_cold_fiber_active", Kind.CORE, "forbidden_hex:extreme_cold_fiber", true, "intermediate", "", "", -1, "SPELL_POWER=0.094;COOLDOWN=0.925;DEFENSE_COOLDOWN=0.925;DEFENSE_COST=0.944;ATTACK_COST=1.028");
        add("forbidden_hex_wand_core_thunder_thread", Kind.CORE, "forbidden_hex:thunder_thread", false, "intermediate", "", "", -1, "SPELL_POWER=0.075;CAST_TIME=0.94;COOLDOWN=0.978;ATTACK_COOLDOWN=0.94;ATTACK_COST=0.955;DEFENSE_COST=1.022");
        add("forbidden_hex_wand_core_thunder_thread_active", Kind.CORE, "forbidden_hex:thunder_thread", true, "intermediate", "", "", -1, "SPELL_POWER=0.094;CAST_TIME=0.925;COOLDOWN=0.972;ATTACK_COOLDOWN=0.925;ATTACK_COST=0.944;DEFENSE_COST=1.028");
        add("forbidden_hex_wand_core_corrupted_thread", Kind.CORE, "forbidden_hex:corrupted_thread", false, "advanced", "dark", "shi", -1, "SPELL_POWER=0.1;SOURCE_COST=0.92;SOURCE_COOLDOWN=0.95;INK_COST=0.9");
        add("forbidden_hex_wand_core_corrupted_thread_active", Kind.CORE, "forbidden_hex:corrupted_thread", true, "advanced", "dark", "shi", -1, "SPELL_POWER=0.125;SOURCE_COST=0.9;SOURCE_COOLDOWN=0.938;INK_COST=0.875");
        add("forbidden_hex_wand_core_abyssal_soft_thread", Kind.CORE, "forbidden_hex:abyssal_soft_thread", false, "advanced", "", "yuan", -1, "SPELL_POWER=0.1;EXTRA_POOL=1.16;EXTRA_POOL_FLAT=120;INK_COST=0.9");
        add("forbidden_hex_wand_core_abyssal_soft_thread_active", Kind.CORE, "forbidden_hex:abyssal_soft_thread", true, "advanced", "", "yuan", -1, "SPELL_POWER=0.125;EXTRA_POOL=1.2;EXTRA_POOL_FLAT=150;INK_COST=0.875");
        add("forbidden_hex_wand_core_molten_fiber", Kind.CORE, "forbidden_hex:molten_fiber", false, "advanced", "", "chi", -1, "SPELL_POWER=0.1;ATTACK_COOLDOWN=0.92;ATTACK_COST=0.94;DEFENSE_COST=1.03;INK_COST=0.9");
        add("forbidden_hex_wand_core_molten_fiber_active", Kind.CORE, "forbidden_hex:molten_fiber", true, "advanced", "", "chi", -1, "SPELL_POWER=0.125;ATTACK_COOLDOWN=0.9;ATTACK_COST=0.925;DEFENSE_COST=1.038;INK_COST=0.875");
        add("forbidden_hex_wand_core_source_energy_fiber", Kind.CORE, "forbidden_hex:source_energy_fiber", false, "advanced", "", "", -1, "SPELL_POWER=0.1;COST=0.92;COOLDOWN=0.92");
        add("forbidden_hex_wand_core_source_energy_fiber_active", Kind.CORE, "forbidden_hex:source_energy_fiber", true, "advanced", "", "", -1, "SPELL_POWER=0.125;COST=0.9;COOLDOWN=0.9");
        add("forbidden_hex_wand_core_moonlight_brocade", Kind.CORE, "forbidden_hex:moonlight_brocade", false, "basic", "", "", -1, "SPELL_POWER=0.08;EXTRA_POOL=1.08;EXTRA_POOL_FLAT=60");
        add("forbidden_hex_wand_core_moonlight_brocade_active", Kind.CORE, "forbidden_hex:moonlight_brocade", true, "basic", "", "", -1, "SPELL_POWER=0.1;EXTRA_POOL=1.1;EXTRA_POOL_FLAT=75");
        add("forbidden_hex_wand_core_scorching_sun_brocade", Kind.CORE, "forbidden_hex:scorching_sun_brocade", false, "basic", "", "yao", -1, "SPELL_POWER=0.05;ATTACK_COOLDOWN=0.96;ATTACK_COST=0.97;DEFENSE_COST=1.015;INK_COST=0.95");
        add("forbidden_hex_wand_core_scorching_sun_brocade_active", Kind.CORE, "forbidden_hex:scorching_sun_brocade", true, "basic", "", "yao", -1, "SPELL_POWER=0.062;ATTACK_COOLDOWN=0.95;ATTACK_COST=0.963;DEFENSE_COST=1.019;INK_COST=0.938");
        add("forbidden_hex_wand_core_underworld_soul_silk", Kind.CORE, "forbidden_hex:underworld_soul_silk", false, "basic", "san", "an", -1, "SPELL_POWER=0.05;SOURCE_COST=0.96;SOURCE_COOLDOWN=0.975;INK_COST=0.95");
        add("forbidden_hex_wand_core_underworld_soul_silk_active", Kind.CORE, "forbidden_hex:underworld_soul_silk", true, "basic", "san", "an", -1, "SPELL_POWER=0.062;SOURCE_COST=0.95;SOURCE_COOLDOWN=0.969;INK_COST=0.938");
        add("forbidden_hex_wand_core_antimagic_silk", Kind.CORE, "forbidden_hex:antimagic_silk", false, "basic", "", "", -1, "SPELL_POWER=0.05;DEFENSE_COOLDOWN=0.96;DEFENSE_COST=0.97;ATTACK_COST=1.015");
        add("forbidden_hex_wand_core_antimagic_silk_active", Kind.CORE, "forbidden_hex:antimagic_silk", true, "basic", "", "", -1, "SPELL_POWER=0.062;DEFENSE_COOLDOWN=0.95;DEFENSE_COST=0.963;ATTACK_COST=1.019");
        add("forbidden_hex_wand_core_flourishing_brocade", Kind.CORE, "forbidden_hex:flourishing_brocade", false, "intermediate", "life", "man", -1, "SPELL_POWER=0.075;SOURCE_COST=0.94;SOURCE_COOLDOWN=0.963;INK_COST=0.925");
        add("forbidden_hex_wand_core_flourishing_brocade_active", Kind.CORE, "forbidden_hex:flourishing_brocade", true, "intermediate", "life", "man", -1, "SPELL_POWER=0.094;SOURCE_COST=0.925;SOURCE_COOLDOWN=0.953;INK_COST=0.906");
        add("forbidden_hex_wand_core_thunderlight_luo_silk", Kind.CORE, "forbidden_hex:thunderlight_luo_silk", false, "intermediate", "", "", -1, "SPELL_POWER=0.12;CAST_TIME=0.94;COOLDOWN=0.978");
        add("forbidden_hex_wand_core_thunderlight_luo_silk_active", Kind.CORE, "forbidden_hex:thunderlight_luo_silk", true, "intermediate", "", "", -1, "SPELL_POWER=0.15;CAST_TIME=0.925;COOLDOWN=0.972");
        add("forbidden_hex_wand_core_soul_binding_band", Kind.CORE, "forbidden_hex:soul_binding_band", false, "intermediate", "san", "", -1, "SPELL_POWER=0.075;SOURCE_COST=0.94;SOURCE_COOLDOWN=0.963;DEFENSE_COOLDOWN=0.94;DEFENSE_COST=0.955;ATTACK_COST=1.022");
        add("forbidden_hex_wand_core_soul_binding_band_active", Kind.CORE, "forbidden_hex:soul_binding_band", true, "intermediate", "san", "", -1, "SPELL_POWER=0.094;SOURCE_COST=0.925;SOURCE_COOLDOWN=0.953;DEFENSE_COOLDOWN=0.925;DEFENSE_COST=0.944;ATTACK_COST=1.028");
        add("forbidden_hex_wand_core_void_fine_silk", Kind.CORE, "forbidden_hex:void_fine_silk", false, "intermediate", "dark", "yuan", -1, "SPELL_POWER=0.075;SOURCE_COST=0.94;SOURCE_COOLDOWN=0.963;INK_COST=0.925");
        add("forbidden_hex_wand_core_void_fine_silk_active", Kind.CORE, "forbidden_hex:void_fine_silk", true, "intermediate", "dark", "yuan", -1, "SPELL_POWER=0.094;SOURCE_COST=0.925;SOURCE_COOLDOWN=0.953;INK_COST=0.906");
        add("forbidden_hex_wand_core_dream_gauze", Kind.CORE, "forbidden_hex:dream_gauze", false, "advanced", "san", "xu", -1, "SPELL_POWER=0.1;SOURCE_COST=0.92;SOURCE_COOLDOWN=0.95;INK_COST=0.9");
        add("forbidden_hex_wand_core_dream_gauze_active", Kind.CORE, "forbidden_hex:dream_gauze", true, "advanced", "san", "xu", -1, "SPELL_POWER=0.125;SOURCE_COST=0.9;SOURCE_COOLDOWN=0.938;INK_COST=0.875");
        add("forbidden_hex_wand_core_frost_spun_silk", Kind.CORE, "forbidden_hex:frost_spun_silk", false, "advanced", "", "", -1, "SPELL_POWER=0.1;COOLDOWN=0.92;DEFENSE_COOLDOWN=0.92;DEFENSE_COST=0.94;ATTACK_COST=1.03");
        add("forbidden_hex_wand_core_frost_spun_silk_active", Kind.CORE, "forbidden_hex:frost_spun_silk", true, "advanced", "", "", -1, "SPELL_POWER=0.125;COOLDOWN=0.9;DEFENSE_COOLDOWN=0.9;DEFENSE_COST=0.925;ATTACK_COST=1.038");
        add("forbidden_hex_wand_core_source_silk", Kind.CORE, "forbidden_hex:source_silk", false, "advanced", "", "", -1, "SPELL_POWER=0.1;COST=0.92");
        add("forbidden_hex_wand_core_source_silk_active", Kind.CORE, "forbidden_hex:source_silk", true, "advanced", "", "", -1, "SPELL_POWER=0.125;COST=0.9");
        add("forbidden_hex_wand_core_source_superconducting_fabric", Kind.CORE, "forbidden_hex:source_superconducting_fabric", false, "ultimate", "", "", -1, "SPELL_POWER=0.13;COOLDOWN=0.896;EXTRA_POOL=1.208;EXTRA_POOL_FLAT=156");
        add("forbidden_hex_wand_core_source_superconducting_fabric_active", Kind.CORE, "forbidden_hex:source_superconducting_fabric", true, "ultimate", "", "", -1, "SPELL_POWER=0.163;COOLDOWN=0.87;EXTRA_POOL=1.26;EXTRA_POOL_FLAT=195");
        add("forbidden_hex_wand_core_source_weave", Kind.CORE, "forbidden_hex:source_weave", false, "ultimate", "", "", -1, "SPELL_POWER=0.208;COST=0.896");
        add("forbidden_hex_wand_core_source_weave_active", Kind.CORE, "forbidden_hex:source_weave", true, "ultimate", "", "", -1, "SPELL_POWER=0.25;COST=0.87");
        add("forbidden_hex_wand_core_sage_brocade", Kind.CORE, "forbidden_hex:sage_brocade", false, "apex", "", "", -1, "SPELL_POWER=0.25;COOLDOWN=0.872;COST=0.872");
        add("forbidden_hex_wand_core_sage_brocade_active", Kind.CORE, "forbidden_hex:sage_brocade", true, "apex", "", "", -1, "SPELL_POWER=0.25;COOLDOWN=0.84;COST=0.84");
    }

    private WandPartCatalog() { }

    private static void add(String id, Kind kind, String materialItem, boolean activated, String tier,
                            String sourceId, String inkId, int color, String values) {
        if (ENTRIES.putIfAbsent(id, new Entry(id, kind, materialItem, activated, tier, sourceId, inkId, color, values)) != null)
            throw new IllegalStateException("Duplicate wand part " + id);
    }

    public static Map<String, Entry> all() { return Collections.unmodifiableMap(ENTRIES); }

    public static List<Entry> of(Kind kind) {
        return ENTRIES.values().stream().filter(e -> e.kind() == kind).toList();
    }

    public static Entry get(String id) { return ENTRIES.get(id); }
}
