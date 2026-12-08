package com.example.akaishi.forbidden.forge.magic.core;

import com.example.akaishi.forbidden.magic.table.MagicGlyphs;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * 核心八刻槽里的词符。
 *
 * <p>符文唯一来源是 {@link MagicGlyphs}（词表符号本身 + 模组符文字体），这里直接把该字符
 * 刻进凹槽，与 GUI 词表网格、核心圆环用的是同一个字形，不再自造笔画。
 */
final class CoreRuneGeometry {

    private CoreRuneGeometry() {}

    /**
     * 凹槽为半宽 0.033 的方块。rune_v2 字形墨迹最宽 12px、纵向占第 1–11 行（ascent 10，第 10–11 行为下伸），
     * 0.0045 时凹槽半宽约 7.3px，可容纳 12×11 墨迹并留约 1px 边。
     */
    private static final float SCALE = 0.0045f;
    /**
     * 位图字形顶边位于绘制 y 下方 (7 − ascent) = −3px；墨迹第 1–11 行即 y−2…y+9，中心 y+3.5。
     * 以 −3.5 绘制使墨迹中心对齐凹槽中心。
     */
    private static final float CELL_CENTER_Y = 3.5f;

    /** {@code wordId} 可为旧词或新词表 id；字形与字体由 {@link MagicGlyphs} 决定，未知词不画。 */
    static void draw(PoseStack pose, MultiBufferSource buffers, float x, float y,
                     String wordId, String inkId, int light) {
        Component rune = MagicGlyphs.component(wordId);
        if (rune.getString().isEmpty()) return;
        int ink = MagicInkTable.get(inkId) == null ? 0x8F929D : MagicInkTable.get(inkId).rgb();
        Font font = Minecraft.getInstance().font;
        FormattedCharSequence sequence = rune.getVisualOrderText();
        pose.pushPose();
        pose.translate(x, y, 0.048f);
        pose.scale(SCALE, -SCALE, SCALE);      // Y 取负：字体坐标向下为正
        font.drawInBatch(sequence, -font.width(sequence) / 2f, -CELL_CENTER_Y, 0xFF000000 | ink, false,
                pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        pose.popPose();
    }
}
