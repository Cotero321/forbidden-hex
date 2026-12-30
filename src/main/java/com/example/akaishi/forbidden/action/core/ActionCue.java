package com.example.akaishi.forbidden.action.core;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * 声明式动作表现提示轨（Common 双端安全，零客户端类型引用）。
 *
 * <p>将单个 {@link ActionSpec} 的时间轴与四类客户端表现统一编排：
 * <ul>
 *   <li>{@link Kind#VISUAL_EFFECT}：触发 {@code assets/forbidden_hex/visual_effects/*.json} 声明式特效；</li>
 *   <li>{@link Kind#GPU_PARTICLE}：触发 GL 4.3 零回读 GPU 粒子爆发/旋涡/喷泉（及可选瞬态力场）；</li>
 *   <li>{@link Kind#SOUND}：在动作精确帧播放已注册音效事件；</li>
 *   <li>{@link Kind#CAMERA_IMPULSE}：距离衰减的有界微幅镜头冲击反馈；</li>
 *   <li>{@link Kind#HITSTOP}：纯视觉微顿帧包络（仅影响本地姿态/节奏手感，绝不改变服务端判定）。</li>
 * </ul>
 */
public record ActionCue(
        int tick,
        Kind kind,
        Anchor anchor,
        @Nullable ResourceLocation targetId,
        float forwardOffset,
        float yOffset,
        float scale,
        float intensity,
        int colorRgb,
        int accentRgb,
        int durationTicks,
        int count,
        @Nullable ParticlePreset particlePreset
) {
    public static final int MAX_DURATION_TICKS = 200;
    public static final int MAX_PARTICLE_COUNT = 2048;

    public enum Kind {
        VISUAL_EFFECT,
        GPU_PARTICLE,
        SOUND,
        CAMERA_IMPULSE,
        HITSTOP
    }

    public enum Anchor {
        /** 实体身体中心。 */
        ORIGIN,
        /** 实体面朝方向前伸 {@code forwardOffset} 格。 */
        FORWARD,
        /** 实体脚下地面（可叠 {@code forwardOffset} 格前移）。 */
        FEET,
        /** 优先读取 {@code ActionAnchorSnapshot} 武器尖端快照，缺失时回退 {@link #FORWARD}。 */
        WEAPON_TIP
    }

    public enum ParticlePreset {
        BURST,
        VORTEX,
        FOUNTAIN
    }

    public ActionCue {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(anchor, "anchor");
        if (tick < 0 || tick > ActionSpec.MAX_DURATION_TICKS) {
            throw new IllegalArgumentException("ActionCue tick out of range [0, " + ActionSpec.MAX_DURATION_TICKS + "]: " + tick);
        }
        if ((kind == Kind.VISUAL_EFFECT || kind == Kind.SOUND) && targetId == null) {
            throw new IllegalArgumentException("ActionCue " + kind + " requires non-null targetId");
        }
        if (kind == Kind.GPU_PARTICLE && particlePreset == null) {
            particlePreset = ParticlePreset.BURST;
        }
        forwardOffset = finiteClamp(forwardOffset, -16f, 32f, 0f);
        yOffset = finiteClamp(yOffset, -16f, 32f, 0f);
        scale = finiteClamp(scale, 0.05f, 8f, 1f);
        intensity = finiteClamp(intensity, 0f, 32f, 1f);
        colorRgb = colorRgb >= 0 ? (colorRgb & 0xFFFFFF) : -1;
        accentRgb = accentRgb >= 0 ? (accentRgb & 0xFFFFFF) : -1;
        durationTicks = Math.max(0, Math.min(MAX_DURATION_TICKS, durationTicks));
        count = Math.max(0, Math.min(MAX_PARTICLE_COUNT, count));
    }

    /** 在指定动作帧触发声明式视觉特效资产（支持颜色覆盖、泛光帧数与光学强度）。 */
    public static ActionCue visualEffect(int tick, ResourceLocation effectId, Anchor anchor,
                                         float forwardOffset, float yOffset, float scale,
                                         int colorRgb, int accentRgb, int bloomTicks, float opticsStrength) {
        return new ActionCue(tick, Kind.VISUAL_EFFECT, anchor, effectId,
                forwardOffset, yOffset, scale, finiteClamp(opticsStrength, 0f, 1f, 0f),
                colorRgb, accentRgb, Math.min(60, Math.max(0, bloomTicks)), 0, null);
    }

    /** 在指定动作帧向 GL 4.3 GPU 粒子引擎提交一次粒子爆发/旋涡/喷泉（带对应初速度与寿命）。 */
    public static ActionCue gpuParticles(int tick, ParticlePreset preset, Anchor anchor,
                                         float forwardOffset, float yOffset,
                                         int count, float speed, float radius,
                                         int colorRgb, int accentRgb, int lifeTicks) {
        return new ActionCue(tick, Kind.GPU_PARTICLE, anchor, null,
                forwardOffset, yOffset, finiteClamp(radius, 0.05f, 8f, 0.45f),
                finiteClamp(speed, 0.1f, 24f, 4.5f),
                colorRgb, accentRgb, Math.max(4, Math.min(MAX_DURATION_TICKS, lifeTicks)),
                Math.max(1, Math.min(MAX_PARTICLE_COUNT, count)), preset);
    }

    /** 在指定动作帧本地播放已注册音效（{@code intensity}=音量，{@code scale}=音高）。 */
    public static ActionCue sound(int tick, ResourceLocation soundId, float volume, float pitch) {
        return new ActionCue(tick, Kind.SOUND, Anchor.ORIGIN, soundId,
                0f, 0f, finiteClamp(pitch, 0.25f, 2.5f, 1f),
                finiteClamp(volume, 0f, 2f, 0.85f),
                -1, -1, 0, 0, null);
    }

    /** 在指定动作帧施加距离衰减的微幅镜头冲击（{@code intensity}=峰值角冲量度，{@code scale}=有效半径比例×12格）。 */
    public static ActionCue cameraImpulse(int tick, float strengthDegrees, float maxDistanceBlocks) {
        float safeRadiusScale = finiteClamp(maxDistanceBlocks / 12f, 0.25f, 4f, 1f);
        return new ActionCue(tick, Kind.CAMERA_IMPULSE, Anchor.ORIGIN, null,
                0f, 0f, safeRadiusScale, finiteClamp(strengthDegrees, 0.02f, 0.45f, 0.18f),
                -1, -1, 5, 0, null);
    }

    /** 在指定动作帧触发纯视觉微顿帧（{@code durationTicks}=1..6 帧，{@code intensity}=动作时钟慢放倍率 0.05..0.5）。 */
    public static ActionCue hitstop(int tick, int durationTicks, float slowFactor) {
        return new ActionCue(tick, Kind.HITSTOP, Anchor.ORIGIN, null,
                0f, 0f, 1f, finiteClamp(slowFactor, 0.05f, 0.5f, 0.15f),
                -1, -1, Math.max(1, Math.min(6, durationTicks)), 0, null);
    }

    private static float finiteClamp(float value, float min, float max, float fallback) {
        if (!Float.isFinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }
}
