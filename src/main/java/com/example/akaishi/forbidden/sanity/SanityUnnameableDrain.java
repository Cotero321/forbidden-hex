package com.example.akaishi.forbidden.sanity;

import com.example.akaishi.forbidden.api.sanity.SanityChangeSource;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;

/**
 * 不可名状的理智扣减（2026-11-26 用户改写）：<b>只有 III 级及以上</b>才扣，
 * 每累计满 {@link #PERIOD_TICKS}（5 分钟）扣 {@code 1 + 0.5 × 等级} 点 SAN（等级 = 显示等级 = 放大器 + 1）。
 *
 * <p><b>取代的旧口径</b>：①「带效果每 6s −1」的环境规则 {@code unnameable_aura}；
 * ②「每次被施加起手 −10」的施加钩子。两者均已移除；首见条目 {@code suffer_unnameable}（上限 −10 / 认知 +5，只一次）保留。
 *
 * <p><b>计时口径</b>：
 * <ul>
 *   <li>只在 III 级及以上时推进；掉到 III 级以下或效果消失时<b>暂停而不清零</b>，下一次 III+ 暴露接着累计；</li>
 *   <li>进度存在 {@link SanityState}（NBT 键 {@code unnameable_exposure}）里，重登 / 重启不丢、不刷；</li>
 *   <li>扣量按<b>满 5 分钟那一刻</b>身上的等级结算（III = 2.5、IV = 3、V = 3.5 …）。</li>
 * </ul>
 *
 * <p><b>扣减走 {@link SanityServiceImpl#debitInternal}</b>：临时保护优先抵扣、值变化回调、阈值边沿与同步脏标记一处不落。
 * 扣量是用户给定的确数，<b>不乘</b> COG 环境扣除系数，也不经环境否决门
 * （否决门需要一份环境上下文，而本扣减按效果等级驱动、不属于"所处环境"）。
 *
 * <p>由 {@link SanityPenaltySettlement} 每秒调用一次（与其它持续惩罚同一节拍、同一总开关）。
 */
public final class SanityUnnameableDrain {

    /** 开始扣理智的最低放大器：2 = III 级 */
    public static final int MIN_AMPLIFIER = 2;
    /** 累计周期（tick）：6000 = 5 分钟 */
    public static final int PERIOD_TICKS = 6000;
    /** 每周期基础扣量 */
    public static final float BASE_SAN = 1f;
    /** 每级附加扣量（乘显示等级） */
    public static final float PER_LEVEL_SAN = 0.5f;

    private SanityUnnameableDrain() {
    }

    /** 某放大器对应的单周期扣量：{@code 1 + 0.5 × (放大器 + 1)}；III 级以下为 0 */
    public static float amountForAmplifier(int amplifier) {
        if (amplifier < MIN_AMPLIFIER) {
            return 0f;
        }
        return BASE_SAN + PER_LEVEL_SAN * (amplifier + 1);
    }

    /**
     * 推进一次计时并在满周期时扣减。
     *
     * @param elapsedTicks 距上次调用经过的 tick（结算节拍 20）
     * @return 本次实际扣下的原始量（未满周期 / 未达 III 级时为 0）
     */
    public static float settle(Player player, SanityState state, int elapsedTicks) {
        if (player == null || state == null || elapsedTicks <= 0) {
            return 0f;
        }
        MobEffect unnameable = AkaishiForbiddenEffects.UNNAMEABLE == null ? null : AkaishiForbiddenEffects.UNNAMEABLE.get();
        MobEffectInstance instance = unnameable == null ? null : player.getEffect(unnameable);
        if (instance == null || instance.getAmplifier() < MIN_AMPLIFIER) {
            return 0f; // 暂停：进度原样保留
        }
        state.addUnnameableExposure(elapsedTicks);
        if (!state.consumeUnnameableExposure(PERIOD_TICKS)) {
            return 0f;
        }
        float amount = amountForAmplifier(instance.getAmplifier());
        SanityServiceImpl.instance().debitInternal(player, amount, SanityChangeSource.ENVIRONMENT);
        return amount;
    }
}