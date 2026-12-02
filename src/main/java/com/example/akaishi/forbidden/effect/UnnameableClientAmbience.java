package com.example.akaishi.forbidden.effect;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * 「不可名状」客户端表现强度（仅客户端调用）。
 * <p>
 * 每客户端 tick 读取效果等级并按 {@link #TIER_LEVELS} 换算为目标强度
 * （I 0.3 / II 0.5 / III 0.75 / IV 及以上 1.0；2026-11-26 重排，原为 I 0.6、II 起封顶，III/IV 无法区分），
 * 再按指数衰减趋近目标，使画面表现随效果生效/消退平滑过渡，而非瞬间开关。
 */
public final class UnnameableClientAmbience {

    /** 每 tick 向目标趋近比例，近似原先 60 FPS 下的过渡速度。 */
    private static final float LERP = 0.27f;
    /**
     * 各显示等级（放大器 0、1、2、3+）对应的目标强度，数值待实景调手感。
     * II 级是低理智常驻档，刻意压在一半，留出 III/IV 的上升空间。
     */
    private static final float[] TIER_LEVELS = {0.3f, 0.5f, 0.75f, 1.0f};

    private static float target;
    private static float current;

    private UnnameableClientAmbience() {
    }

    /** 由后处理调度器每 tick 更新一次，所有表现层只读取结果。 */
    public static void update() {
        target = resolveTarget();
        float diff = target - current;
        if (diff * diff < 1e-6f) {
            current = target;
        } else {
            current += diff * LERP;
        }
    }

    public static float level() {
        return current;
    }

    public static void reset() {
        target = 0f;
        current = 0f;
    }

    /**
     * 高等级附加强度 0~1：II 级及以下为 0，III 级约 0.5，IV 级及以上为 1。
     * 由平滑后的强度推出，随等级升降同样平滑过渡；只供 III/IV 专属表现（呓语加密、镜头猛抖）读取。
     */
    public static float highTier() {
        float floor = TIER_LEVELS[1];
        return Math.max(0f, Math.min(1f, (current - floor) / (1f - floor)));
    }

    /** 只读取当前强度、不推进过渡：供同一帧内的其他表现层复用，避免重复推进 */
    public static float peek() {
        return current;
    }

    /** 读取本地玩家「不可名状」的等级并换算为 0~1 强度（无效果返回 0） */
    private static float resolveTarget() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return 0f;
        }
        MobEffectInstance instance = player.getEffect(AkaishiForbiddenEffects.UNNAMEABLE.get());
        if (instance == null) {
            return 0f;
        }
        int amplifier = Math.max(0, instance.getAmplifier());
        return TIER_LEVELS[Math.min(amplifier, TIER_LEVELS.length - 1)];
    }
}
