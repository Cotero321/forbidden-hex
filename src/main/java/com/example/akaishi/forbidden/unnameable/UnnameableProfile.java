package com.example.akaishi.forbidden.unnameable;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * 不可名状来源档案（规格 v2 §2，2026-11-26）：档案只是参数，不是一套新画面。
 * 所有来源共用同一套现象语言，档案只决定不安度上限、起手暴露、极轻的色偏与是否战斗安全。
 *
 * <p>字段在构造时夹取到合法范围，坏值不会传到客户端：
 * <ul>
 *   <li>{@code ceiling}：不安度上限 0~1；非有限值按默认档案 {@link #DEFAULT_CEILING}；</li>
 *   <li>{@code onsetExposureSeconds}：起手暴露秒数 0~{@link #MAX_ONSET_SECONDS}，0 表示没有起手；</li>
 *   <li>{@code tint}：色偏 RGB（0xRRGGBB），0 表示无色偏；只影响客户端基线层；</li>
 *   <li>{@code combatSafe}：战斗安全，客户端压低幅度并排除会干扰判断的异常家族。</li>
 * </ul>
 * 规格中的 {@code voicePool} 与 {@code families} 留到对应异常落地时再加（第 1 步未实现）。
 */
public record UnnameableProfile(ResourceLocation id, float ceiling, int onsetExposureSeconds, int tint,
                                boolean combatSafe) {

    /** 默认档案的不安度上限（规格 v2 §2） */
    public static final float DEFAULT_CEILING = 0.6f;
    /** 起手暴露上限（秒）：再长就等于直接进入饱和，不该由起手表达 */
    public static final int MAX_ONSET_SECONDS = 600;

    public UnnameableProfile {
        Objects.requireNonNull(id, "id");
        ceiling = Float.isFinite(ceiling) ? Math.max(0f, Math.min(1f, ceiling)) : DEFAULT_CEILING;
        onsetExposureSeconds = Math.max(0, Math.min(MAX_ONSET_SECONDS, onsetExposureSeconds));
        tint = tint & 0xFFFFFF;
    }

    public boolean hasTint() {
        return tint != 0;
    }
}