package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.sanity.ClientSanityData;
import com.example.akaishi.forbidden.unnameable.UnnameableResolved;
import com.example.akaishi.forbidden.unnameable.UnnameableSync;
import com.example.akaishi.forbidden.unnameable.UnnameableUneaseModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * 不可名状客户端暴露 E 与不安度 D（规格 v2 §3，2026-11-26 第 1 步；仅客户端）。
 *
 * <p>由 UmbralLib 后处理调度器的 tick 钩子每客户端 tick 推进一次（暂停时钩子不运行，E 不累积也不衰减）；
 * 会话重置钩子在登出、换维度、换玩家实体（死亡重生）时清零。来源档案参数从理智同步包附加载荷读取。
 *
 * <p>第 1 步只计算、不驱动画面：现有画面仍由 {@code UnnameableClientAmbience} 的临时 I–IV 档位驱动，
 * 第 2 步样稿起改读本类。
 */
public final class UnnameableClientExposure {

    private static final float TICK_SECONDS = 1f / 20f;
    /** 与 UnnameableClientAmbience 相同的逐 tick 趋近比例 */
    private static final float LERP = 0.27f;

    private static float exposure;
    private static float unease;
    private static UnnameableResolved resolved = UnnameableResolved.NONE;
    /** 已处理的起手序号；-1 表示会话刚重置，首帧只采纳当前序号、不补起手 */
    private static int seenOnsetSeq = -1;

    private UnnameableClientExposure() {
    }

    public static void update() {
        resolved = UnnameableSync.decode(ClientSanityData.attached());
        LocalPlayer player = Minecraft.getInstance().player;
        MobEffectInstance instance = player == null || AkaishiForbiddenEffects.UNNAMEABLE == null
                ? null : player.getEffect(AkaishiForbiddenEffects.UNNAMEABLE.get());
        boolean affected = instance != null;
        int amplifier = affected ? Math.max(0, instance.getAmplifier()) : 0;

        int seq = resolved.onsetSeq();
        if (seenOnsetSeq < 0) {
            seenOnsetSeq = seq;
        } else if (seq != seenOnsetSeq) {
            seenOnsetSeq = seq;
            if (affected && resolved.onsetExposureSeconds() > 0) {
                exposure = Math.max(exposure, resolved.onsetExposureSeconds());
            }
        }

        exposure = UnnameableUneaseModel.step(exposure, affected, amplifier, TICK_SECONDS);
        float target = UnnameableUneaseModel.unease(exposure, resolved.ceiling());
        float diff = target - unease;
        unease = diff * diff < 1e-6f ? target : unease + diff * LERP;
    }

    public static void reset() {
        exposure = 0f;
        unease = 0f;
        resolved = UnnameableResolved.NONE;
        seenOnsetSeq = -1;
    }

    /** 暴露 E（秒） */
    public static float exposure() {
        return exposure;
    }

    /** 平滑后的不安度 D（0~上限） */
    public static float unease() {
        return unease;
    }

    public static UnnameableUneaseModel.Stage stage() {
        return UnnameableUneaseModel.stageOf(exposure);
    }

    /** 最近一次同步的来源解析结果（永不为 null） */
    public static UnnameableResolved resolved() {
        return resolved;
    }
}