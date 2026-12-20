package com.example.akaishi.forbidden.forge.magic.core;

import com.example.akaishi.forbidden.magic.table.MagicGlyphs;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.forge.magic.visual.SpellRuneAtlas;
import com.mojang.blaze3d.vertex.PoseStack;

/**
 * 核心八刻槽里的词符。
 *
 * <p>符文唯一来源是 {@link MagicGlyphs}（词表符号本身 + 模组符文字体），这里直接把该字符
 * 刻进凹槽，与 GUI 词表网格、核心圆环用的是同一个字形，不再自造笔画。
 */
final class CoreRuneGeometry {

    private CoreRuneGeometry() {}

    /** Rune cell pitch within the inset slot. */
    private static final float SCALE = 0.0045f;

    /** {@code wordId} 可为旧词或新词表 id；字形与字体由 {@link MagicGlyphs} 决定，未知词不画。 */
    static void draw(SpellRuneAtlas.SurfaceBatch glyphs, PoseStack pose, float x, float y,
                     String wordId, String inkId) {
        if (MagicGlyphs.of(wordId).isEmpty()) return;
        int ink = MagicInkTable.get(inkId) == null ? 0x8F929D : MagicInkTable.get(inkId).rgb();
        pose.pushPose();
        pose.translate(x, y, 0.048f);
        pose.scale(SCALE, -SCALE, SCALE);
        glyphs.add(pose.last().pose(), wordId, 12f, 1f, ink);
        pose.popPose();
    }
}
