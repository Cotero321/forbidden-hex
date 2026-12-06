package com.example.akaishi.forbidden.forge.client.codex;

import java.util.Random;

/**
 * 未知字迹：看着是手写、却读不出来的字。同一种子每帧写出同一串字，不闪。
 *
 * <ul>
 * <li><b>楷书字迹</b>（本帧有矢量字时）：从笔画繁密的字里按种子取字，正立书写，只带极轻的歪斜、大小与上下错落；
 * 在着色器里按字模糊（盒滤波，半径按浓淡给），笔画糊成墨团，看得出是一行手写楷书，认不出是哪个字。
 * 与正文同一套楷书字形，叠在光影最终画面之上，浓淡不受光影影响。</li>
 * </ul>
 *
 * <p>用户 2026-11-27 定：未解锁篇写成模糊未知字迹，隐藏篇只留少许淡淡的字迹（见 {@link CodexHeldIndex}）；
 * 22:12 要求把未知字迹再加工（换文楷后符文像素字与楷书正文不协调）。2026-11-28：侧卧、倒置、错叠的写法
 * “变成了奇怪的样子”，改为正立楷书 + 着色器模糊。
 */
final class CodexHeldInk {

    /** 楷书字迹的取字池：笔画繁密、模糊后只剩墨团的字；图集里缺的字跳过，不画 */
    private static final int[] POOL = "灵魂骨髓蚀渊魔禁咒秘典祭灰潮汐领悟读懂墨痕篇册卷解锁隐藏线索幽冥雾霜燃烬噬瘴醒梦魇蛊覆藏翼魄譬"
            .codePoints().toArray();

    /**
     * 浓淡。楷书字迹：不透明度（0–255）与模糊半径（em；笔画约 0.08 em 宽，半径过半后笔画糊在一起）。
     */
    enum Depth {
        /** 隐藏篇：几笔淡痕 */
        FAINT(0.45f, 0x70, 0.090f),
        /** 未解锁 / 领悟不足之后的正文 */
        BLUR(0.85f, 0xB8, 0.070f),
        /** 将要解锁：墨色更深、略清楚 */
        DARK(0.95f, 0xE0, 0.055f);

        final float fill;
        final int kai;
        final float blur;

        Depth(float fill, int kai, float blur) {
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
        return p.vector() == null ? 0 : kai(p, seed, x, y, width, scale, rgb, depth);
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
        if (written >= 2 * cell) {
            int scratches = depth == Depth.FAINT ? 1 : 2 + random.nextInt(2);
            for (int i = 0; i < scratches; i++) {
                float at = (i + random.nextFloat()) / scratches * (written - cell);
                float tilt = (random.nextFloat() - 0.5f) * 0.8f;
                p.glyph('/', x + at, y, cell, scale, tilt, 0.64f, argb(depth.kai / 2, rgb), 0);
            }
        }
        return written;
    }

    private static int argb(int alpha, int rgb) {
        // 原版字体与矢量字都把高 6 位全 0 的颜色当成不透明，这里下限 0x10
        return Math.max(0x10, Math.min(0xFF, alpha)) << 24 | rgb & 0xFFFFFF;
    }
}
