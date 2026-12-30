package com.example.akaishi.forbidden.action.client.cue;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.client.UnnameableClientExposure;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ViewportEvent;

/**
 * 动作编排的客户端纯视觉镜头冲量与微顿帧包络控制器。
 *
 * <p>纯表现状态，绝不修改服务端时钟、实体速度或伤害判定：
 * <ul>
 *   <li>{@link ImpulseChannel}：有界角冲量（上限 {@value #MAX_IMPULSE_DEGREES}°、带冷却与距离衰减），
 *       复用于实时动作打击感与 {@code /fh_vfx_preview action} 排练；</li>
 *   <li>{@link HitstopChannel}：短寿命视觉微顿帧包络（1–6 帧），供动作姿态层与相机打击反馈平滑采样。</li>
 * </ul>
 */
public final class ActionCueFeedback {
    public static final float MAX_IMPULSE_DEGREES = 0.45f;
    public static final int IMPULSE_DURATION_TICKS = 6;
    public static final int IMPULSE_COOLDOWN_TICKS = 5;
    public static final int MAX_HITSTOP_TICKS = 6;

    /** 纯 Java、零 Minecraft 依赖的镜头冲量通道，供离线门禁自检。 */
    public static final class ImpulseChannel {
        private long startTick = Long.MIN_VALUE;
        private float strength;
        private int duration = IMPULSE_DURATION_TICKS;

        public boolean trigger(long gameTime, float rawStrength, int durationTicks) {
            if (!Float.isFinite(rawStrength) || rawStrength <= 0.005f) return false;
            float clamped = Math.min(rawStrength, MAX_IMPULSE_DEGREES);
            if (startTick != Long.MIN_VALUE && gameTime >= startTick
                    && gameTime - startTick < IMPULSE_COOLDOWN_TICKS && clamped <= strength) {
                return false;
            }
            startTick = gameTime;
            strength = clamped;
            duration = Math.max(2, Math.min(12, durationTicks));
            return true;
        }

        public float sample(double continuousTick) {
            if (startTick == Long.MIN_VALUE || !Double.isFinite(continuousTick)) return 0f;
            double age = continuousTick - startTick;
            if (age < 0d || age >= duration) return 0f;
            double fade = 1d - age / duration;
            return (float) (Math.sin(age * Math.PI * 0.85d) * fade * fade) * strength;
        }

        public void clear() {
            startTick = Long.MIN_VALUE;
            strength = 0f;
            duration = IMPULSE_DURATION_TICKS;
        }
    }

    /** 纯 Java、零 Minecraft 依赖的视觉微顿帧包络通道，供离线门禁自检。 */
    public static final class HitstopChannel {
        private long startTick = Long.MIN_VALUE;
        private int duration;
        private float slowFactor = 1f;

        public boolean trigger(long gameTime, int durationTicks, float factor) {
            if (durationTicks < 1 || !Float.isFinite(factor)) return false;
            startTick = gameTime;
            duration = Math.min(MAX_HITSTOP_TICKS, durationTicks);
            slowFactor = Math.max(0.05f, Math.min(0.85f, factor));
            return true;
        }

        /** 返回当前帧的视觉时间倍率（非顿帧期恒为 {@code 1.0f}）。 */
        public float timeScale(double continuousTick) {
            if (startTick == Long.MIN_VALUE || !Double.isFinite(continuousTick)) return 1f;
            double age = continuousTick - startTick;
            if (age < 0d || age >= duration) return 1f;
            double t = age / duration;
            float ease = (float) (t * t);
            return slowFactor + (1f - slowFactor) * ease;
        }

        public boolean active(double continuousTick) {
            return timeScale(continuousTick) < 0.999f;
        }

        public void clear() {
            startTick = Long.MIN_VALUE;
            duration = 0;
            slowFactor = 1f;
        }
    }

    private static final ImpulseChannel IMPULSE = new ImpulseChannel();
    private static final HitstopChannel HITSTOP = new HitstopChannel();
    private static ClientLevel world;

    private ActionCueFeedback() {
    }

    public static float distanceAttenuatedStrength(float peakDegrees, double distanceSq, double maxDistance) {
        if (!Float.isFinite(peakDegrees) || peakDegrees <= 0f
                || !Double.isFinite(distanceSq) || distanceSq < 0d || maxDistance <= 0.1d) {
            return 0f;
        }
        double maxSq = maxDistance * maxDistance;
        if (distanceSq >= maxSq) return 0f;
        float falloff = 1f - (float) (Math.sqrt(distanceSq) / maxDistance);
        return Math.min(MAX_IMPULSE_DEGREES, peakDegrees * falloff * falloff);
    }

    public static void triggerCameraImpulse(ClientLevel level, Vec3 origin, float peakDegrees, float maxDistance) {
        Minecraft mc = Minecraft.getInstance();
        syncWorld(level);
        if (!available(mc) || origin == null) return;
        double distSq = mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(origin);
        float attenuated = distanceAttenuatedStrength(peakDegrees, distSq, maxDistance);
        if (attenuated > 0.005f) {
            IMPULSE.trigger(level.getGameTime(), attenuated, IMPULSE_DURATION_TICKS);
        }
    }

    public static void triggerHitstop(ClientLevel level, Vec3 origin, int durationTicks, float slowFactor) {
        Minecraft mc = Minecraft.getInstance();
        syncWorld(level);
        if (!available(mc) || origin == null) return;
        if (mc.player.position().distanceToSqr(origin) > 100.0) return;
        HITSTOP.trigger(level.getGameTime(), durationTicks, slowFactor);
        IMPULSE.trigger(level.getGameTime(), 0.12f, Math.max(3, durationTicks + 1));
    }

    /** 当前客户端动作视觉时间倍率（非顿帧时为 1.0）。 */
    public static float currentVisualTimeScale(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (world == null || mc.level != world || mc.isPaused()) return 1f;
        return HITSTOP.timeScale(world.getGameTime() + partialTick);
    }

    /** 由 {@code ActionPoseEvents} 统一转发，不另建独立事件总线订阅。 */
    public static void applyCamera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        syncWorld(mc.level);
        if (!available(mc)) {
            IMPULSE.clear();
            HITSTOP.clear();
            return;
        }
        float offset = IMPULSE.sample(world.getGameTime() + event.getPartialTick());
        if (Math.abs(offset) > 1e-4f) {
            event.setPitch(event.getPitch() + offset);
            event.setRoll(event.getRoll() + offset * 0.55f);
        }
    }

    public static void clear() {
        world = null;
        IMPULSE.clear();
        HITSTOP.clear();
    }

    private static boolean available(Minecraft mc) {
        return world != null && mc.player != null && mc.getCameraEntity() == mc.player
                && mc.screen == null && mc.getOverlay() == null && !mc.isPaused()
                && ForbiddenVisualConfig.SPELL_CAMERA_FEEDBACK.get()
                && UnnameableClientExposure.amplifier(mc.player) < 0;
    }

    private static void syncWorld(ClientLevel next) {
        if (world == next) return;
        IMPULSE.clear();
        HITSTOP.clear();
        world = next;
    }
}
