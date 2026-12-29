package com.example.akaishi.forbidden.sanity;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;

import java.util.ArrayList;
import java.util.List;

/**
 * COG（认知值）两张系数表的<b>唯一查询口径</b>（纯函数、无状态、线程安全，从 {@code data/forbidden_hex/engine/sanity_cog_curve.json} 加载）。
 *
 * <p><b>表一（档位表）</b>：四列同档位切换，档位由 COG 阈值决定，<b>无插值</b>。
 * <p><b>表二（精神减免）</b>：低于 {@code min_cog} 无减免；{@code min_cog -> max_cog} 线性插值；高于 {@code max_cog} 封顶。
 */
public final class SanityCogCurve {
    private static final int EXPECTED_ENTRIES = 6;

    private enum RowKind { TIER, PSYCHIC_REDUCTION }

    private record CurveRow(RowKind kind, float minCog, float maxCog, float envDeduction, float sancEfficiency,
                            float foodEfficiency, float naturalRegen, float reductionAtMin, float reductionMax) {}

    private record Curve(int entryCount, float[] tierMinCog, float[] envDeduction, float[] sancEfficiency,
                         float[] foodEfficiency, float[] naturalRegen, float psychicMinCog, float psychicMaxCog,
                         float psychicReductionAtMin, float psychicReductionMax) {}

    private static final ReloadableEngineTable<Curve> TABLE = ReloadableEngineRegistry.register(
            "sanity_cog_curve", "sanity_cog_curve.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, true,
            (bytes, strict) -> buildCurve(StartupTable.parse("sanity_cog_curve.json", bytes,
                    strict ? EXPECTED_ENTRIES : StartupTable.OPEN_COUNT, SanityCogCurve::decode)),
            Curve::entryCount, null);

    private SanityCogCurve() {
    }

    private static Curve buildCurve(List<CurveRow> rows) {
        List<CurveRow> tiers = new ArrayList<>();
        CurveRow psychic = null;
        for (CurveRow row : rows) {
            if (row.kind() == RowKind.TIER) {
                tiers.add(row);
            } else {
                if (psychic != null) throw new IllegalStateException("Duplicate PSYCHIC_REDUCTION in sanity_cog_curve.json");
                psychic = row;
            }
        }
        if (tiers.isEmpty() || psychic == null) {
            throw new IllegalStateException("sanity_cog_curve.json must contain TIER rows and one PSYCHIC_REDUCTION row");
        }
        if (tiers.get(0).minCog() != 0f) {
            throw new IllegalStateException("First TIER in sanity_cog_curve.json must start at min_cog 0");
        }
        int n = tiers.size();
        float[] minCog = new float[n - 1];
        float[] env = new float[n];
        float[] sanc = new float[n];
        float[] food = new float[n];
        float[] regen = new float[n];
        for (int i = 0; i < n; i++) {
            CurveRow t = tiers.get(i);
            if (i > 0) {
                if (!(t.minCog() > tiers.get(i - 1).minCog())) {
                    throw new IllegalStateException("TIER min_cog must be strictly ascending in sanity_cog_curve.json");
                }
                minCog[i - 1] = t.minCog();
            }
            env[i] = t.envDeduction();
            sanc[i] = t.sancEfficiency();
            food[i] = t.foodEfficiency();
            regen[i] = t.naturalRegen();
        }
        return new Curve(rows.size(), minCog, env, sanc, food, regen,
                psychic.minCog(), psychic.maxCog(), psychic.reductionAtMin(), psychic.reductionMax());
    }

    private static CurveRow decode(StartupTable.Row row) {
        RowKind kind = row.choice("kind", RowKind.class);
        if (kind == RowKind.TIER) {
            float minCog = row.nonNegative("min_cog");
            float env = row.nonNegative("env_deduction");
            float sanc = row.nonNegative("sanc_efficiency");
            float food = row.nonNegative("food_efficiency");
            float regen = row.positive("natural_regen");
            if (env > 1f || sanc > 1f || food > 1f) {
                throw row.invalid("env_deduction", "efficiency/deduction factors must be <= 1.0");
            }
            return new CurveRow(kind, minCog, 0f, env, sanc, food, regen, 0f, 0f);
        }
        float minCog = row.nonNegative("min_cog");
        float maxCog = row.positive("max_cog");
        if (!(maxCog > minCog)) throw row.invalid("max_cog", "must exceed min_cog");
        float atMin = row.nonNegative("reduction_at_min");
        float max = row.nonNegative("reduction_max");
        if (atMin > max || max > 1f) {
            throw row.invalid("reduction_max", "expected 0 <= reduction_at_min <= reduction_max <= 1");
        }
        return new CurveRow(kind, minCog, maxCog, 0f, 0f, 0f, 0f, atMin, max);
    }

    public static int tierCount() {
        return TABLE.get().envDeduction().length;
    }

    /** 环境扣除系数：规则原始扣量 × 本系数 = 实际扣量 */
    public static float envDeductionFactor(float cog) {
        Curve curve = TABLE.get();
        return curve.envDeduction()[tierOf(curve, cog)];
    }

    /** SANC 效力：理智上限类增减的施加比例 */
    public static float sancEfficiency(float cog) {
        Curve curve = TABLE.get();
        return curve.sancEfficiency()[tierOf(curve, cog)];
    }

    /** 食补效力：食补档位补量的施加比例 */
    public static float foodEfficiency(float cog) {
        Curve curve = TABLE.get();
        return curve.foodEfficiency()[tierOf(curve, cog)];
    }

    /** 自然恢复倍率：理智自然回复速率的倍率 */
    public static float naturalRegenMultiplier(float cog) {
        Curve curve = TABLE.get();
        return curve.naturalRegen()[tierOf(curve, cog)];
    }

    /**
     * 精神伤害减免比例（0~0.5）：对 {@code forbidden_hex:psychic} 伤害按此比例减伤。
     *
     * <p>COG &lt; 100 直接返回 0（不做插值，避免"低认知也有微量减免"这种读不出来的效果）。
     */
    public static float psychicDamageReduction(float cog) {
        Curve curve = TABLE.get();
        if (!(cog >= curve.psychicMinCog())) {
            // NaN 也走这条：NaN 比较恒假，故用反向判断兜底
            return 0f;
        }
        if (cog >= curve.psychicMaxCog()) {
            return curve.psychicReductionMax();
        }
        float progress = (cog - curve.psychicMinCog()) / (curve.psychicMaxCog() - curve.psychicMinCog());
        return curve.psychicReductionAtMin() + progress * (curve.psychicReductionMax() - curve.psychicReductionAtMin());
    }

    /** COG → 档位下标；NaN / 负值一律归入档位 0（不做惩罚性外推） */
    private static int tierOf(Curve curve, float cog) {
        int tier = 0;
        for (float threshold : curve.tierMinCog()) {
            if (cog >= threshold) {
                tier++;
            } else {
                break;
            }
        }
        return tier;
    }
}
