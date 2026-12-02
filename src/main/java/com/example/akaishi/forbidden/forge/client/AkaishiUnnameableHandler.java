package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.effect.UnnameableClientAmbience;
import net.minecraft.util.RandomSource;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 「不可名状」视野扭曲（仅客户端）：相机滚转倾斜、yaw/pitch 低频抖动与 FOV 脉动，
 * 随效果强度线性放大，营造"视线开始失衡"的眩晕感。强度由
 * {@link UnnameableClientAmbience} 平滑提供，效果消退后视野自动还原。
 * III/IV 级另有间隔随机的短促猛抖（{@link #applyJolt}），II 级及以下没有。
 */
public final class AkaishiUnnameableHandler {

    public static final AkaishiUnnameableHandler INSTANCE = new AkaishiUnnameableHandler();

    /** 满强度时的相机滚转幅度（度） */
    private static final float MAX_ROLL = 5.0f;
    /** 满强度时的 yaw/pitch 抖动幅度（度） */
    private static final float MAX_DRIFT = 1.8f;
    /** 满强度时的 FOV 脉动幅度（度） */
    private static final float MAX_FOV_SWING = 6.0f;

    /** III/IV 猛抖：满附加强度（IV 级）时的滚转 / 俯仰峰值（度） */
    private static final float JOLT_ROLL = 7.0f;
    private static final float JOLT_PITCH = 2.5f;
    /** 一次猛抖的时长（秒）：短促，避免变成持续晃动 */
    private static final double JOLT_SECONDS = 0.35d;
    /**
     * 猛抖间隔（秒）= (基础 − 跨度 × 附加强度) + 随机 [0, 抖动基础 − 抖动跨度 × 附加强度)：
     * III 级（附加 0.5）约 18–27 秒一次，IV 级（附加 1）约 10–16 秒一次。数值待实景调。
     */
    private static final double JOLT_GAP_BASE = 26.0d;
    private static final double JOLT_GAP_SPAN = 16.0d;
    private static final double JOLT_JITTER_BASE = 12.0d;
    private static final double JOLT_JITTER_SPAN = 6.0d;

    private final RandomSource random = RandomSource.create();
    /** 下一次猛抖的时刻（秒）；0 = 未排程 */
    private double nextJoltAt;
    /** 正在进行的猛抖的起点（秒）；负数 = 当前没有 */
    private double joltStartedAt = -1d;
    private float joltRollSign = 1f;
    private float joltPitchSign = 1f;

    private AkaishiUnnameableHandler() {
    }

    @SubscribeEvent
    public void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        double t = elapsedSeconds();
        // 放在强度门之前：附加强度归零时由它复位排程，避免下次进入时立刻补抖
        applyJolt(event, t);
        float level = UnnameableClientAmbience.level();
        if (level <= 0.02f) {
            return;
        }
        // roll 为主通道：双频叠加产生不规则倾斜，比单一正弦更"不安定"
        float roll = (float) (Math.sin(t * 1.10d) + 0.5d * Math.sin(t * 2.70d)) * MAX_ROLL * level;
        event.setRoll(event.getRoll() + roll);
        // yaw/pitch 用不同频率抖动，避免抖动方向固定成可预测的规律
        event.setYaw(event.getYaw() + (float) Math.sin(t * 1.90d) * MAX_DRIFT * level);
        event.setPitch(event.getPitch() + (float) Math.cos(t * 2.30d) * MAX_DRIFT * level);
    }

    @SubscribeEvent
    public void onComputeFov(ViewportEvent.ComputeFov event) {
        // 只改常规 FOV，望远镜/旁观等特殊视角保持原值，避免破坏其手感
        if (!event.usedConfiguredFov()) {
            return;
        }
        float level = UnnameableClientAmbience.level();
        if (level <= 0.02f) {
            return;
        }
        double t = elapsedSeconds();
        double swing = (Math.sin(t * 1.50d) + 0.4d * Math.sin(t * 3.30d)) * MAX_FOV_SWING * level;
        event.setFOV(event.getFOV() + swing);
    }

    /**
     * III/IV 专属的猛抖：间隔随机，等级越高越频繁、越猛；一次持续 {@link #JOLT_SECONDS} 秒，
     * 先猛偏再带少量回弹衰减到 0。附加强度回落到接近 0 时取消排程。
     */
    private void applyJolt(ViewportEvent.ComputeCameraAngles event, double t) {
        float tier = UnnameableClientAmbience.highTier();
        if (tier <= 0.05f) {
            nextJoltAt = 0d;
            joltStartedAt = -1d;
            return;
        }
        if (nextJoltAt <= 0d) {
            nextJoltAt = t + joltGap(tier); // 刚升到 III 级：先等一个间隔，不一进来就抖
        } else if (t >= nextJoltAt) {
            joltStartedAt = t;
            joltRollSign = random.nextBoolean() ? 1f : -1f;
            joltPitchSign = random.nextBoolean() ? 1f : -1f;
            nextJoltAt = t + joltGap(tier);
        }
        if (joltStartedAt < 0d) {
            return;
        }
        double k = (t - joltStartedAt) / JOLT_SECONDS;
        if (k >= 1d) {
            joltStartedAt = -1d;
            return;
        }
        // 平方衰减包络 × 余弦：起点满幅，随后带一次小回弹归零
        float shape = (float) ((1d - k) * (1d - k) * Math.cos(k * 7.0d));
        event.setRoll(event.getRoll() + joltRollSign * JOLT_ROLL * tier * shape);
        event.setPitch(event.getPitch() + joltPitchSign * JOLT_PITCH * tier * shape);
    }

    private double joltGap(float tier) {
        return (JOLT_GAP_BASE - JOLT_GAP_SPAN * tier)
                + random.nextDouble() * (JOLT_JITTER_BASE - JOLT_JITTER_SPAN * tier);
    }

    /** 以秒为单位的连续时间：与帧率解耦，保证不同帧率下抖动节奏一致 */
    private static double elapsedSeconds() {
        return System.nanoTime() / 1.0E9d;
    }
}
