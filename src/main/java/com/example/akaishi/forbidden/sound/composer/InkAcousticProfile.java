package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 11 种墨（{@link MagicInkTable}）的声学档案：
 * 不引入任何电子合成器波形，只通过音高基准、受控随机微扰、音量权重、错峰节奏与循环音高偏移，
 * 让同一套 CC0/CC-BY 实录拟音在不同墨色下呈现鲜明可辨的听感气质。
 */
public record InkAcousticProfile(
        String inkId,
        String label,
        float pitchBase,
        float pitchJitter,
        float volumeScale,
        int staggerOffsetTicks,
        float loopPitch,
        String characterNote) {

    public static final InkAcousticProfile NEUTRAL = new InkAcousticProfile(
            "neutral", "中性", 1.00f, 0.035f, 1.00f, 0, 1.00f, "标准平衡");

    private static final Map<String, InkAcousticProfile> BY_ID = buildProfiles();

    private static Map<String, InkAcousticProfile> buildProfiles() {
        Map<String, InkAcousticProfile> map = new LinkedHashMap<>();
        // Lv1
        reg(map, MagicIds.Ink.CHI,  "炽", 1.06f, 0.050f, 1.06f, 0, 1.05f, "爆燃干脆、起手偏亮");
        reg(map, MagicIds.Ink.RANG, "壤", 0.84f, 0.025f, 1.04f, 1, 0.85f, "沉稳厚重、低频扎实");
        reg(map, MagicIds.Ink.JU,   "飓", 1.14f, 0.045f, 0.96f, 0, 1.12f, "轻快锐利、气流动量");
        // Lv2
        reg(map, MagicIds.Ink.MAN,  "蔓", 0.94f, 0.040f, 0.95f, 1, 0.94f, "柔韧铺展、自然温润");
        reg(map, MagicIds.Ink.SHI,  "蚀", 0.90f, 0.060f, 0.96f, 0, 0.90f, "涩哑侵蚀、颗粒微扰");
        // Lv3
        reg(map, MagicIds.Ink.XU,   "序", 1.08f, 0.010f, 1.00f, 0, 1.06f, "精准克制、极低随机");
        reg(map, MagicIds.Ink.HUN,  "混", 1.00f, 0.140f, 1.02f, 0, 1.02f, "不稳定跃动、高微扰");
        // Lv4
        reg(map, MagicIds.Ink.YUAN, "渊", 0.76f, 0.030f, 1.08f, 1, 0.78f, "深渊沉压、低频下潜");
        // Lv5
        reg(map, MagicIds.Ink.YAO,  "耀", 1.16f, 0.020f, 1.02f, 0, 1.14f, "澄澈清亮、神圣通透");
        reg(map, MagicIds.Ink.AN,   "黯", 0.82f, 0.040f, 0.94f, 0, 0.82f, "幽暗收束、低沉内敛");
        // Lv6
        reg(map, MagicIds.Ink.XING, "星", 1.22f, 0.025f, 1.04f, 1, 1.18f, "晶莹高远、星界共鸣");
        return Collections.unmodifiableMap(map);
    }

    private static void reg(Map<String, InkAcousticProfile> map, String id, String label,
                            float pitchBase, float pitchJitter, float volumeScale,
                            int staggerOffsetTicks, float loopPitch, String note) {
        map.put(id, new InkAcousticProfile(id, label, pitchBase, pitchJitter, volumeScale,
                staggerOffsetTicks, loopPitch, note));
    }

    static Map<String, InkAcousticProfile> defaultProfiles() {
        return BY_ID;
    }

    public static InkAcousticProfile of(String inkId) {
        return WordAudioMixConfig.current().ink(inkId);
    }

    public static Map<String, InkAcousticProfile> all() {
        return WordAudioMixConfig.current().inks();
    }

    /** 自检：确保 MagicInkTable 中全部 11 种墨均有独立声学档案。 */
    public static List<String> inspect() {
        Map<String, InkAcousticProfile> active = all();
        List<String> failures = new ArrayList<>();
        for (String id : MagicInkTable.order()) {
            if (!active.containsKey(id)) failures.add("Missing ink acoustic profile: " + id);
        }
        if (active.size() != MagicInkTable.size()) {
            failures.add("Ink acoustic profile count " + active.size() + " != " + MagicInkTable.size());
        }
        return failures;
    }
}
