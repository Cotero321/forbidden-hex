package com.example.akaishi.forbidden.action.core;

import net.minecraft.util.Mth;

import java.util.Objects;

/**
 * 单个正在执行的动作运行时实例。
 *
 * <p>时钟公式与 {@code AgaitolosEntity#getVisualActionAge} 对齐：
 * {@code max(0, gameTime - startGameTime + partialTick) * rate}。
 * 瞬时攻击态不持久化跨读档。
 */
public final class ActionInstance {
    public static final double MIN_RATE = 0.1;
    public static final double MAX_RATE = 4.0;

    private final ActionSpec spec;
    private final long startGameTime;
    private final double rate;
    private final int variant;
    private int resolvedMask;
    private boolean cancelled;

    public ActionInstance(ActionSpec spec, long startGameTime, double rate, int variant) {
        this.spec = Objects.requireNonNull(spec, "spec");
        this.startGameTime = startGameTime;
        this.rate = sanitizeRate(rate);
        this.variant = variant;
    }

    public static double sanitizeRate(double rate) {
        if (!Double.isFinite(rate) || rate <= 0.0) {
            return 1.0;
        }
        return Mth.clamp(rate, MIN_RATE, MAX_RATE);
    }

    public ActionSpec spec() {
        return spec;
    }

    public long startGameTime() {
        return startGameTime;
    }

    public double rate() {
        return rate;
    }

    public int variant() {
        return variant;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    void markCancelled() {
        this.cancelled = true;
    }

    /** 当前经过 rate 缩放后的动作时刻（单位：动作 tick）。 */
    public double age(long gameTime, float partialTick) {
        double raw = (gameTime - startGameTime) + partialTick;
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return 0.0;
        }
        return raw * rate;
    }

    /** 归一化进度 {@code [0, 1]}。 */
    public float progress(long gameTime, float partialTick) {
        double p = age(gameTime, partialTick) / spec.durationTicks();
        return (float) Mth.clamp(p, 0.0, 1.0);
    }

    /** 逻辑判定是否已到达结束时刻（或时钟异常倒流）。 */
    public boolean isExpired(long gameTime) {
        if (cancelled) {
            return true;
        }
        long elapsed = gameTime - startGameTime;
        if (elapsed < 0) {
            return true;
        }
        return elapsed * rate >= spec.durationTicks();
    }

    public boolean inActiveWindow(long gameTime, float partialTick) {
        return !cancelled && spec.activeWindow().contains(age(gameTime, partialTick));
    }

    public boolean inCancelWindow(long gameTime, float partialTick) {
        return !cancelled && spec.cancelWindow().contains(age(gameTime, partialTick));
    }

    /** 尝试消费第 {@code index} 个唯一命中帧；若已触发过则返回 {@code false}。 */
    public boolean tryMarkImpact(int index) {
        if (index < 0 || index >= spec.impactCount()) {
            return false;
        }
        int bit = 1 << index;
        if ((resolvedMask & bit) != 0) {
            return false;
        }
        resolvedMask |= bit;
        return true;
    }

    public boolean isImpactResolved(int index) {
        return index >= 0 && index < spec.impactCount() && (resolvedMask & (1 << index)) != 0;
    }
}
