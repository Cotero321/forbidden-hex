package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.rework.ReworkWandProfile;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure consistency checks for the fixed ancient-spell catalog. */
public final class AncientSpellSelfCheck {
    private static final int EXPECTED_SPELLS = 64;
    private static final int SPELLS_PER_TIER = 16;
    private static final String ID_PATTERN = "[a-z][a-z0-9_]*";

    private AncientSpellSelfCheck() { }

    public static List<String> inspect() {
        List<String> failures = new ArrayList<>();
        AncientSpell[] spells = AncientSpell.values();
        if (spells.length != EXPECTED_SPELLS)
            failures.add("法术总数为 " + spells.length + "，应为 " + EXPECTED_SPELLS);

        Set<String> ids = new HashSet<>();
        int[] tierCounts = new int[5];
        ReworkWandProfile profile = ReworkWandProfile.of(
                "forbidden_hex_wand_tip_copper",
                "forbidden_hex_wand_handle_wood",
                "forbidden_hex_wand_core_rate_rough");

        for (AncientSpell spell : spells) {
            String id = spell.id();
            if (id == null || !id.matches(ID_PATTERN)) {
                failures.add("法术 id 非法：" + id);
            } else {
                if (!ids.add(id)) failures.add("法术 id 重复：" + id);
                if (AncientSpell.byId(id) != spell) failures.add("法术 id 索引不一致：" + id);
            }

            if (spell.tier() < 1 || spell.tier() >= tierCounts.length) {
                failures.add("法术等级越界：「" + id + "」等级 " + spell.tier());
            } else {
                tierCounts[spell.tier()]++;
            }

            if (spell.price() <= 0 || spell.cooldownTicks() <= 0 || spell.minimumCooldownTicks() <= 0
                    || spell.minimumCooldownTicks() > spell.cooldownTicks()) {
                failures.add("法术费用或冷却非法：「" + id + "」");
            }

            if (MagicInkTable.get(spell.ink()) == null) failures.add("法术引用未知墨：「" + id + "」" + spell.ink());
            checkRange(failures, spell, "目标", spell.aimedTargetRange());
            checkRange(failures, spell, "场地", spell.aimedFieldRange());

            try {
                profile.effect(spell.effectProfile(), spell.source().id(), spell.ink(), false);
            } catch (IllegalArgumentException invalidProfile) {
                failures.add("法术配置无法解析：「" + id + "」" + invalidProfile.getMessage());
            }
        }

        for (int tier = 1; tier <= 4; tier++) {
            if (tierCounts[tier] != SPELLS_PER_TIER)
                failures.add("法术等级 " + tier + " 有 " + tierCounts[tier] + " 项，应为 " + SPELLS_PER_TIER);
        }
        return failures;
    }

    private static void checkRange(List<String> failures, AncientSpell spell, String label, double range) {
        if (!Double.isFinite(range) || range < 0)
            failures.add("法术" + label + "距离非法：「" + spell.id() + "」" + range);
    }
}
