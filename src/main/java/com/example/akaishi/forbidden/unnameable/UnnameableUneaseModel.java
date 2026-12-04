package com.example.akaishi.forbidden.unnameable;

/**
 * 不可名状强度模型（规格 v1 §4、v2 §3）：暴露 E（秒）→ 不安度 D（0~1）。纯函数，客户端与 GameTest 共用。
 *
 * <ul>
 *   <li>带效果时 E 按 {@link #rate} 增长；不带效果时按半衰期 {@link #HALF_LIFE_SECONDS} 衰减；</li>
 *   <li>D 由 E 的四段曲线得出（潜伏 0–15 s：0→0.20；渗入 15–60：→0.55；侵蚀 60–180：→0.90；
 *       饱和 &gt;180：渐近 1.0），再乘来源上限，结果永不超过上限。</li>
 * </ul>
 * 环境倍率、SAN 倍率与印记（规格 v2 §15）尚未接入。所有数值是初始建议，待实景调整。
 */
public final class UnnameableUneaseModel {

    public enum Stage { LATENT, SEEPING, ERODING, SATURATED }

    public static final float LATENT_END = 15f;
    public static final float SEEPING_END = 60f;
    public static final float ERODING_END = 180f;
    public static final float HALF_LIFE_SECONDS = 20f;
    /** 饱和段趋近 1.0 的时间常数（秒） */
    public static final float SATURATION_TAU_SECONDS = 120f;
    /** E 的上限（秒）：足够深入饱和，又不会让长时间挂效果后衰减很久才回落 */
    public static final float MAX_EXPOSURE_SECONDS = 3600f;
    /** 衰减到此以下直接归零 */
    private static final float ZERO_EPSILON = 0.01f;

    private static final float D_LATENT = 0.20f;
    private static final float D_SEEPING = 0.55f;
    private static final float D_ERODING = 0.90f;

    private UnnameableUneaseModel() {
    }

    /**
     * E 的增长速率（暴露秒/实际秒）= 1 + 0.5 × 放大器：I 级按实际时间，IV 级 2.5 倍。
     * <p>规格写“1 + 0.5 × 等级”；这里取放大器，使 I 级与阶段表的秒数一致（待调）。
     */
    public static float rate(int amplifier) {
        return 1f + 0.5f * Math.max(0, amplifier);
    }

    /** 推进一步：dt 秒；非法 E 按 0，非法或非正 dt 原样返回 */
    public static float step(float exposure, boolean affected, int amplifier, float dtSeconds) {
        float e = sanitize(exposure);
        if (!Float.isFinite(dtSeconds) || dtSeconds <= 0f) {
            return e;
        }
        if (affected) {
            return Math.min(MAX_EXPOSURE_SECONDS, e + dtSeconds * rate(amplifier));
        }
        float next = decay(e, dtSeconds);
        return next < ZERO_EPSILON ? 0f : next;
    }

    /** 半衰期衰减 */
    public static float decay(float exposure, float dtSeconds) {
        float e = sanitize(exposure);
        if (!Float.isFinite(dtSeconds) || dtSeconds <= 0f) {
            return e;
        }
        return (float) (e * Math.pow(0.5d, dtSeconds / HALF_LIFE_SECONDS));
    }

    /** 不安度 D = 曲线(E) × 上限；上限非法时按默认档案 */
    public static float unease(float exposure, float ceiling) {
        float e = sanitize(exposure);
        float d;
        if (e <= LATENT_END) {
            d = lerp(0f, D_LATENT, e / LATENT_END);
        } else if (e <= SEEPING_END) {
            d = lerp(D_LATENT, D_SEEPING, (e - LATENT_END) / (SEEPING_END - LATENT_END));
        } else if (e <= ERODING_END) {
            d = lerp(D_SEEPING, D_ERODING, (e - SEEPING_END) / (ERODING_END - SEEPING_END));
        } else {
            d = D_ERODING + (1f - D_ERODING) * (float) (1d - Math.exp(-(e - ERODING_END) / SATURATION_TAU_SECONDS));
        }
        float c = Float.isFinite(ceiling) ? Math.max(0f, Math.min(1f, ceiling)) : UnnameableProfile.DEFAULT_CEILING;
        return Math.min(c, d * c);
    }

    public static Stage stageOf(float exposure) {
        float e = sanitize(exposure);
        if (e < LATENT_END) {
            return Stage.LATENT;
        }
        if (e < SEEPING_END) {
            return Stage.SEEPING;
        }
        if (e < ERODING_END) {
            return Stage.ERODING;
        }
        return Stage.SATURATED;
    }

    private static float sanitize(float exposure) {
        if (!Float.isFinite(exposure) || exposure <= 0f) {
            return 0f;
        }
        return Math.min(MAX_EXPOSURE_SECONDS, exposure);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * Math.max(0f, Math.min(1f, t));
    }
}