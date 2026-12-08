package com.example.akaishi.forbidden.magic.table;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * 新词表（{@code forbidden_hex:word_*}）的符文码点表。
 *
 * <p>由 {@code 魔法设计/2026-11-27_符文v3/gen_font_hookup.py} 按 {@code rune_v3_sheet_layout.json} 生成，
 * 与 {@code font/rune_v3.json}、{@code textures/font/rune_v3.png} 一一对应；码点位于私用区 U+E900 起，
 * 顺序即图集格序（与 ReworkWordCatalog 定义顺序一致）。旧词表 51 个码点与 {@code font/rune.json} 不受影响。
 * 不要手改：改字形或增词请改设计稿后重新生成。
 */
public final class ReworkGlyphs {
    private ReworkGlyphs() {}

    /** 新词符文字体 id。 */
    public static final ResourceLocation FONT = new ResourceLocation("forbidden_hex", "rune_v3");
    /** 首个码点。 */
    public static final int BASE = 0xE900;

    private static final Map<String, Integer> CODE_POINTS = Map.ofEntries(
            Map.entry("forbidden_hex:word_strike", 0xE900),
            Map.entry("forbidden_hex:word_blast", 0xE901),
            Map.entry("forbidden_hex:word_erode", 0xE902),
            Map.entry("forbidden_hex:word_bind", 0xE903),
            Map.entry("forbidden_hex:word_press", 0xE904),
            Map.entry("forbidden_hex:word_pull", 0xE905),
            Map.entry("forbidden_hex:word_push", 0xE906),
            Map.entry("forbidden_hex:word_heal", 0xE907),
            Map.entry("forbidden_hex:word_ward", 0xE908),
            Map.entry("forbidden_hex:word_screen", 0xE909),
            Map.entry("forbidden_hex:word_guard_link", 0xE90A),
            Map.entry("forbidden_hex:word_cleanse", 0xE90B),
            Map.entry("forbidden_hex:word_empower", 0xE90C),
            Map.entry("forbidden_hex:word_siphon", 0xE90D),
            Map.entry("forbidden_hex:word_recoil", 0xE90E),
            Map.entry("forbidden_hex:word_weaken", 0xE90F),
            Map.entry("forbidden_hex:word_sever", 0xE910),
            Map.entry("forbidden_hex:word_seal", 0xE911),
            Map.entry("forbidden_hex:word_shift", 0xE912),
            Map.entry("forbidden_hex:word_decoy", 0xE913),
            Map.entry("forbidden_hex:word_mark", 0xE914),
            Map.entry("forbidden_hex:word_sense", 0xE915),
            Map.entry("forbidden_hex:word_conceal", 0xE916),
            Map.entry("forbidden_hex:word_project", 0xE917),
            Map.entry("forbidden_hex:word_channel", 0xE918),
            Map.entry("forbidden_hex:word_attach", 0xE919),
            Map.entry("forbidden_hex:word_place", 0xE91A),
            Map.entry("forbidden_hex:word_sweep", 0xE91B),
            Map.entry("forbidden_hex:word_orbit", 0xE91C),
            Map.entry("forbidden_hex:word_line", 0xE91D),
            Map.entry("forbidden_hex:word_scatter", 0xE91E),
            Map.entry("forbidden_hex:word_curtain", 0xE91F),
            Map.entry("forbidden_hex:word_ring", 0xE920),
            Map.entry("forbidden_hex:word_volume", 0xE921),
            Map.entry("forbidden_hex:word_dome", 0xE922),
            Map.entry("forbidden_hex:word_chain", 0xE923),
            Map.entry("forbidden_hex:word_vortex", 0xE924),
            Map.entry("forbidden_hex:word_wave", 0xE925),
            Map.entry("forbidden_hex:word_fall", 0xE926),
            Map.entry("forbidden_hex:word_rise", 0xE927),
            Map.entry("forbidden_hex:word_rain", 0xE928),
            Map.entry("forbidden_hex:word_delay", 0xE929),
            Map.entry("forbidden_hex:word_sustain", 0xE92A),
            Map.entry("forbidden_hex:word_trigger", 0xE92B),
            Map.entry("forbidden_hex:word_echo", 0xE92C),
            Map.entry("forbidden_hex:word_burst", 0xE92D),
            Map.entry("forbidden_hex:word_ramp", 0xE92E),
            Map.entry("forbidden_hex:word_quick", 0xE92F),
            Map.entry("forbidden_hex:word_pierce", 0xE930),
            Map.entry("forbidden_hex:word_breach", 0xE931),
            Map.entry("forbidden_hex:word_return", 0xE932),
            Map.entry("forbidden_hex:word_bounce", 0xE933),
            Map.entry("forbidden_hex:word_steady", 0xE934),
            Map.entry("forbidden_hex:word_charge", 0xE935),
            Map.entry("forbidden_hex:word_fork", 0xE936),
            Map.entry("forbidden_hex:word_expand", 0xE937),
            Map.entry("forbidden_hex:word_focus", 0xE938),
            Map.entry("forbidden_hex:word_reach", 0xE939),
            Map.entry("forbidden_hex:word_haste", 0xE93A),
            Map.entry("forbidden_hex:word_linger", 0xE93B),
            Map.entry("forbidden_hex:word_weight", 0xE93C),
            Map.entry("forbidden_hex:word_guide", 0xE93D),
            Map.entry("forbidden_hex:word_restrain", 0xE93E),
            Map.entry("forbidden_hex:word_self", 0xE93F),
            Map.entry("forbidden_hex:word_you", 0xE940),
            Map.entry("forbidden_hex:word_other", 0xE941));

    /** 该新词的码点；不是新词返回 0。 */
    public static int codePoint(String wordId) {
        Integer cp = wordId == null ? null : CODE_POINTS.get(wordId);
        return cp == null ? 0 : cp;
    }

    /** 是否为有字形的新词。 */
    public static boolean has(String wordId) { return codePoint(wordId) != 0; }

    /** 字形表大小（测试用）。 */
    public static int size() { return CODE_POINTS.size(); }

    /** 全部条目（测试用，只读）。 */
    public static Map<String, Integer> all() { return CODE_POINTS; }
}
