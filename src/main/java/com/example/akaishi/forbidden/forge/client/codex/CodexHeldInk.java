package com.example.akaishi.forbidden.forge.client.codex;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.Random;

/**
 * 未知字迹：看着是手写、却读不出来的字。同一种子每帧写出同一串字，不闪。
 *
 * <ul>
 * <li><b>楷书字迹</b>（本帧有矢量字时）：从笔画繁密的字里按种子取字，正立书写，只带极轻的歪斜、大小与上下错落；
 * 在着色器里按字模糊（盒滤波，半径按浓淡给），笔画糊成墨团，看得出是一行手写楷书，认不出是哪个字。
 * 与正文同一套楷书字形，叠在光影最终画面之上，浓淡不受光影影响。</li>
 * <li><b>符文字迹</b>（回退：矢量字不可用、强制原版、光影状态未知）：原版附魔台字体（{@code minecraft:alt}）一串符文，错位叠两层淡墨。</li>
 * </ul>
 *
 * <p>用户 2026-11-27 定：未解锁篇写成模糊未知字迹，隐藏篇只留少许淡淡的字迹（见 {@link CodexHeldIndex}）；
 * 22:12 要求把未知字迹再加工（换文楷后符文像素字与楷书正文不协调）。2026-11-28：侧卧、倒置、错叠的写法
 * “变成了奇怪的样子”，改为正立楷书 + 着色器模糊。
 */
final class CodexHeldInk {

    private static final Style RUNE = Style.EMPTY.withFont(Minecraft.ALT_FONT);
    private static final String LETTERS = "abcdefghijklmnopqrstuvwxyz";

    /** 楷书字迹的取字池：笔画繁密、模糊后只剩墨团的字；图集里缺的字跳过，不画 */
    private static final int[] POOL = "灵魂骨髓蚀渊魔禁咒秘典祭灰潮汐领悟读懂墨痕篇册卷解锁隐藏线索幽冥雾霜燃烬噬瘴醒梦魇蛊覆藏翼魄譬"
            .codePoints().toArray();

    /**
     * 浓淡。楷书字迹：不透明度（0–255）与模糊半径（em；笔画约 0.08 em 宽，半径过半后笔画糊在一起）。
     * 符文回退：主笔与错位墨的不透明度。两种写法共用一行写满的比例（其余是词间留白）
     */
    enum Depth {
        /** 隐藏篇：几笔淡痕 */
        FAINT(0x38, 0x18, 0.45f, 0x70, 0.090f),
        /** 未解锁 / 领悟不足之后的正文 */
        BLUR(0x78, 0x30, 0.85f, 0xB8, 0.070f),
        /** 将要解锁：墨色更深、略清楚 */
        DARK(0xA8, 0x48, 0.95f, 0xE0, 0.055f);

        final int main;
        final int ghost;
        final float fill;
        final int kai;
        final float blur;

        Depth(int main, int ghost, float fill, int kai, float blur) {
            this.main = main;
            this.ghost = ghost;
            this.fill = fill;
            this.kai = kai;
            this.blur = blur;
        }
    }

    private CodexHeldInk() {
    }

    /**
     * 写一行未知字迹，宽约 {@code width}（画布单位），返回实际写出的宽度。
     *
     * @param rgb 墨色（0xRRGGBB，透明度由 {@code depth} 给）
     */
    static float line(CodexHeldPages.Page p, long seed, float x, float y, float width, float scale, int rgb,
            Depth depth) {
        return p.vector() != null ? kai(p, seed, x, y, width, scale, rgb, depth)
                : runes(p, seed, x, y, width, scale, rgb, depth);
    }

    /**
     * 写一段 {@code lines} 行的未知字迹（最后一行短一些），返回下一行的 y
     */
    static float block(CodexHeldPages.Page p, long seed, float x, float y, float width, int lines, float scale,
            float step, int rgb, Depth depth) {
        for (int i = 0; i < lines; i++) {
            float w = i == lines - 1 && lines > 1 ? width * 0.55f : width;
            line(p, seed + i * 31L, x, y, w, scale, rgb, depth);
            y += step;
        }
        return y;
    }

    // ===== 楷书字迹 =====

    private static float kai(CodexHeldPages.Page p, long seed, float x, float y, float width, float scale, int rgb,
            Depth depth) {
        Random random = new Random(seed * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
        // 字格宽取原版汉字字宽，与正文同一节奏
        float cell = p.font().width("字") * scale;
        float cursor = 0;
        float written = 0;
        // 逐词写：词长 2–5 个字，词间留半格到一格；按 fill 决定这个词写不写
        while (cursor < width) {
            int length = 2 + random.nextInt(4);
            float wordW = length * cell * 0.92f;
            if (cursor + wordW > width) {
                break;
            }
            boolean write = random.nextFloat() < depth.fill;
            float gx = x + cursor;
            for (int i = 0; i < length; i++) {
                // 每个字都取满随机数，写不写只决定画不画，保证同一种子每帧同一串
                int cp = POOL[random.nextInt(POOL.length)];
                float tilt = (random.nextFloat() - 0.5f) * 0.12f;
                float size = 0.92f + random.nextFloat() * 0.12f;
                float dy = (random.nextFloat() - 0.5f) * 0.6f * scale;
                float blur = depth.blur * (0.85f + random.nextFloat() * 0.3f);
                if (write) {
                    p.glyph(cp, gx, y + dy, cell, scale * size, tilt, 1f, argb(depth.kai, rgb), blur);
                }
                gx += cell * 0.92f;
            }
            if (write) {
                written = cursor + wordW;
            }
            cursor += wordW + cell * (0.5f + random.nextFloat() * 0.5f);
        }
        return written;
    }

    // ===== 符文字迹（回退） =====

    private static float runes(CodexHeldPages.Page p, long seed, float x, float y, float width, float scale, int rgb,
            Depth depth) {
        Random random = new Random(seed * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
        float room = width / scale;
        float cursor = 0;
        float written = 0;
        // 逐词写：词长 2–6 个符文，词间按 fill 留白；淡痕只写零散几个词
        while (cursor < room) {
            int length = 2 + random.nextInt(5);
            StringBuilder word = new StringBuilder(length);
            for (int i = 0; i < length; i++) {
                word.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
            }
            FormattedCharSequence seq = FormattedCharSequence.forward(word.toString(), RUNE);
            float w = p.font().width(seq);
            if (cursor + w > room) {
                break;
            }
            if (random.nextFloat() < depth.fill) {
                stroke(p, seq, x + cursor * scale, y, scale, rgb, depth, random);
                written = cursor + w;
            }
            cursor += w + 2 + random.nextInt(3);
        }
        return written * scale;
    }

    /** 一个词：主笔 + 两层错位的淡墨（偏移按种子固定，半个到一个字体像素） */
    private static void stroke(CodexHeldPages.Page p, FormattedCharSequence seq, float x, float y, float scale,
            int rgb, Depth depth, Random random) {
        float dx = (random.nextBoolean() ? 0.5f : -0.5f) * scale;
        float dy = (0.5f + random.nextInt(2) * 0.5f) * scale;
        p.line(seq, x + dx, y + dy, scale, argb(depth.ghost, rgb));
        p.line(seq, x - dx * 0.5f, y - dy * 0.5f, scale, argb(depth.ghost, rgb));
        p.line(seq, x, y, scale, argb(depth.main, rgb));
    }

    private static int argb(int alpha, int rgb) {
        // 原版字体与矢量字都把高 6 位全 0 的颜色当成不透明，这里下限 0x10
        return Math.max(0x10, Math.min(0xFF, alpha)) << 24 | rgb & 0xFFFFFF;
    }
}
