package com.example.akaishi.forbidden.wand;

import java.util.*;
import static com.example.akaishi.forbidden.wand.WandMod.*;

/** v3.2已接入的资源词条；其余数值在计划消费者切换后接入。 */
final class WandResourceTuning {
    private static final Set<WandMod> RESOURCE = EnumSet.of(EXTRA_POOL, EXTRA_POOL_FLAT, EXTRA_REGEN_INTERVAL, HEAT_DISSIPATION, HEAT_THRESHOLD, MAIN_REGEN, REGEN_EFF);
    private static final Map<String, Map<WandMod, Float>> VALUES = new HashMap<>();
    static {
        row("forbidden_hex_wand_tip_copper");
        row("forbidden_hex_wand_tip_iron");
        row("forbidden_hex_wand_tip_gold");
        row("forbidden_hex_wand_tip_diamond");
        row("forbidden_hex_wand_tip_netherite");
        row("forbidden_hex_wand_tip_amethyst");
        row("forbidden_hex_wand_tip_echo");
        row("forbidden_hex_wand_tip_nether_star");
        row("forbidden_hex_wand_tip_ink_chi");
        row("forbidden_hex_wand_tip_ink_rang");
        row("forbidden_hex_wand_tip_ink_ju");
        row("forbidden_hex_wand_tip_ink_man");
        row("forbidden_hex_wand_tip_ink_shi");
        row("forbidden_hex_wand_tip_ink_xu");
        row("forbidden_hex_wand_tip_ink_hun");
        row("forbidden_hex_wand_tip_ink_yuan");
        row("forbidden_hex_wand_tip_ink_yao");
        row("forbidden_hex_wand_tip_ink_an");
        row("forbidden_hex_wand_tip_ink_xing");
        row("forbidden_hex_wand_tip_source_san");
        row("forbidden_hex_wand_tip_source_life");
        row("forbidden_hex_wand_tip_source_dark");
        row("forbidden_hex_wand_tip_source_white");
        row("forbidden_hex_wand_tip_balance");
        row("forbidden_hex_wand_tip_swift");
        row("forbidden_hex_wand_tip_pool", EXTRA_POOL_FLAT, 750.0f);
        row("forbidden_hex_wand_tip_quiet", HEAT_DISSIPATION, 1.8f, HEAT_THRESHOLD, 1.35f);
        row("forbidden_hex_wand_tip_far");
        row("forbidden_hex_wand_tip_close");
        row("forbidden_hex_wand_tip_wide");
        row("forbidden_hex_wand_tip_sharp");
        row("forbidden_hex_wand_handle_wood", EXTRA_POOL, 1.15f);
        row("forbidden_hex_wand_handle_bone", EXTRA_POOL, 1.28f);
        row("forbidden_hex_wand_handle_iron", EXTRA_POOL, 1.4f);
        row("forbidden_hex_wand_handle_gold", EXTRA_POOL, 1.55f);
        row("forbidden_hex_wand_handle_diamond", EXTRA_POOL, 1.75f);
        row("forbidden_hex_wand_handle_netherite", EXTRA_POOL, 2.0f);
        row("forbidden_hex_wand_handle_san_rough", EXTRA_POOL, 1.4f, REGEN_EFF, 1.15f);
        row("forbidden_hex_wand_handle_san", EXTRA_POOL, 1.75f, REGEN_EFF, 1.3f);
        row("forbidden_hex_wand_handle_san_perfect", EXTRA_POOL, 2.2f, REGEN_EFF, 1.5f);
        row("forbidden_hex_wand_handle_life_rough", EXTRA_POOL, 1.4f, REGEN_EFF, 1.15f);
        row("forbidden_hex_wand_handle_life", EXTRA_POOL, 1.75f, REGEN_EFF, 1.3f);
        row("forbidden_hex_wand_handle_life_perfect", EXTRA_POOL, 2.2f, REGEN_EFF, 1.5f);
        row("forbidden_hex_wand_handle_dark_rough", EXTRA_POOL, 1.4f, REGEN_EFF, 1.15f);
        row("forbidden_hex_wand_handle_dark", EXTRA_POOL, 1.75f, REGEN_EFF, 1.3f);
        row("forbidden_hex_wand_handle_dark_perfect", EXTRA_POOL, 2.2f, REGEN_EFF, 1.5f);
        row("forbidden_hex_wand_handle_white_rough", EXTRA_POOL, 1.4f, REGEN_EFF, 1.15f);
        row("forbidden_hex_wand_handle_white", EXTRA_POOL, 1.75f, REGEN_EFF, 1.3f);
        row("forbidden_hex_wand_handle_white_perfect", EXTRA_POOL, 2.2f, REGEN_EFF, 1.5f);
        row("forbidden_hex_wand_handle_store", EXTRA_POOL, 2.0f);
        row("forbidden_hex_wand_handle_cycle", EXTRA_POOL, 1.8f);
        row("forbidden_hex_wand_core_rate_rough");
        row("forbidden_hex_wand_core_rate");
        row("forbidden_hex_wand_core_rate_perfect");
        row("forbidden_hex_wand_core_convert_rough");
        row("forbidden_hex_wand_core_convert");
        row("forbidden_hex_wand_core_convert_perfect");
        row("forbidden_hex_wand_core_domain_rough");
        row("forbidden_hex_wand_core_domain");
        row("forbidden_hex_wand_core_domain_perfect");
        row("forbidden_hex_wand_core_san", EXTRA_POOL, 0.9f);
        row("forbidden_hex_wand_core_life");
        row("forbidden_hex_wand_core_dark");
        row("forbidden_hex_wand_core_white", REGEN_EFF, 1.0f, EXTRA_POOL, 1.35f);
        row("forbidden_hex_wand_core_perpetual", MAIN_REGEN, 0.75f, EXTRA_POOL, 2.0f);
        row("forbidden_hex_wand_core_tidal", EXTRA_POOL, 0.8f, REGEN_EFF, 1.7f, EXTRA_REGEN_INTERVAL, 2.5f);
        row("forbidden_hex_wand_core_collapse");
        row("forbidden_hex_wand_core_bulwark");
    }
    private WandResourceTuning() {}
    private static void row(String id, Object... pairs) {
        id = com.example.akaishi.forbidden.ForbiddenIds.itemPath(id);
        Map<WandMod, Float> mods = new EnumMap<>(WandMod.class);
        for (int i = 0; i < pairs.length; i += 2) mods.put((WandMod) pairs[i], (Float) pairs[i+1]);
        if (VALUES.putIfAbsent(id, Map.copyOf(mods)) != null) throw new IllegalStateException(id);
    }
    static void apply(String id, Map<WandMod, Float> mods) {
        Map<WandMod, Float> tuned = VALUES.get(id);
        if (tuned == null) return;
        mods.keySet().removeAll(RESOURCE); mods.putAll(tuned);
    }
    static Set<String> ids() { return Collections.unmodifiableSet(VALUES.keySet()); }
}
