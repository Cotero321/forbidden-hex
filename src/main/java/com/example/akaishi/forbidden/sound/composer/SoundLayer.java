package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.AkaishiMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/**
 * 单条可调度音效层。支持任意已注册 {@link ResourceLocation}、3D 空间播放与 2D 相对 UI 播放、
 * 自定义声源类别、最大听距、以及是否受法术音量配置约束。
 * 所有数值均在构造时做安全钳位，保证 OpenAL 播放不会出现非法音高/音量或负延迟。
 */
public record SoundLayer(
        ResourceLocation soundId,
        SoundSource source,
        Vec3 position,
        float volume,
        float pitch,
        float pitchJitter,
        float volumeJitter,
        int delayTicks,
        int durationTicks,
        SoundPriority priority,
        String coalesceKey,
        int coalesceWindowTicks,
        float maxDistance,
        boolean respectSpellVolume) {

    public static final float MIN_PITCH = 0.50f;
    public static final float MAX_PITCH = 2.00f;
    public static final float MAX_VOLUME = 2.00f;
    public static final int DEFAULT_DURATION_TICKS = 35;
    public static final int DEFAULT_COALESCE_WINDOW = 2;
    public static final float DEFAULT_MAX_DISTANCE = 28.0f;

    public SoundLayer {
        Objects.requireNonNull(soundId, "soundId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(priority, "priority");
        volume = clamp(volume, 0f, MAX_VOLUME);
        pitch = clamp(pitch, MIN_PITCH, MAX_PITCH);
        pitchJitter = clamp(pitchJitter, 0f, 0.25f);
        volumeJitter = clamp(volumeJitter, 0f, 0.20f);
        delayTicks = clampInt(delayTicks, 0, 40);
        durationTicks = clampInt(durationTicks, 4, 120);
        coalesceWindowTicks = clampInt(coalesceWindowTicks, 0, 10);
        maxDistance = clamp(maxDistance, 0f, 128f);
        if (coalesceKey != null && coalesceKey.isEmpty()) coalesceKey = null;
    }

    /** 解析事件字符串：包含命名空间则直接解析，否则默认补全为 {@code forbidden_hex:}。 */
    public static ResourceLocation parseId(String eventId) {
        Objects.requireNonNull(eventId, "eventId");
        if (eventId.isEmpty()) throw new IllegalArgumentException("eventId must not be empty");
        ResourceLocation id = eventId.indexOf(':') >= 0
                ? ResourceLocation.tryParse(eventId)
                : new ResourceLocation(AkaishiMod.MOD_ID, eventId);
        if (id == null) throw new IllegalArgumentException("Invalid sound id: " + eventId);
        return id;
    }

    /** 面向词魔法/远古法术的默认构建器（SoundSource.PLAYERS，受法术音量配置约束）。 */
    public static Builder builder(String eventId, Vec3 position) {
        return new Builder(parseId(eventId), SoundSource.PLAYERS, position, DEFAULT_MAX_DISTANCE, true);
    }

    /** 面向全模组通用空间音效的构建器（BOSS、仪式、设备、环境等，不受法术音量配置约束）。 */
    public static Builder of(SoundEvent event, SoundSource source, Vec3 position) {
        Objects.requireNonNull(event, "event");
        return of(event.getLocation(), source, position);
    }

    public static Builder of(ResourceLocation soundId, SoundSource source, Vec3 position) {
        return new Builder(soundId, source, position, DEFAULT_MAX_DISTANCE, false);
    }

    /** 面向 UI 交互的 2D 无衰减相对音效构建器。 */
    public static Builder ui(ResourceLocation soundId) {
        return new Builder(soundId, SoundSource.MASTER, Vec3.ZERO, 0f, false)
                .pitchJitter(0f)
                .volumeJitter(0f);
    }

    public static SoundLayer simple(String eventId, Vec3 position, float volume, float pitch, SoundPriority priority) {
        return new SoundLayer(parseId(eventId), SoundSource.PLAYERS, position, volume, pitch, 0f, 0f, 0,
                DEFAULT_DURATION_TICKS, priority, null, 0, DEFAULT_MAX_DISTANCE, true);
    }

    public String eventId() {
        return soundId.getPath();
    }

    public boolean isRelativeUi() {
        return maxDistance <= 0f;
    }

    /** 基于 [-1, 1] 对称随机采样计算实际播放音高。 */
    public float resolvePitch(float signedUnitRandom) {
        if (pitchJitter <= 0f) return pitch;
        return clamp(pitch + signedUnitRandom * pitchJitter, MIN_PITCH, MAX_PITCH);
    }

    /** 基于 [-1, 1] 对称随机采样计算实际播放音量（未乘全局配置倍率）。 */
    public float resolveVolume(float signedUnitRandom) {
        if (volumeJitter <= 0f) return volume;
        return clamp(volume * (1f + signedUnitRandom * volumeJitter), 0f, MAX_VOLUME);
    }

    public SoundLayer withDelay(int extraDelayTicks) {
        return new SoundLayer(soundId, source, position, volume, pitch, pitchJitter, volumeJitter,
                delayTicks + extraDelayTicks, durationTicks, priority, coalesceKey, coalesceWindowTicks,
                maxDistance, respectSpellVolume);
    }

    /** 返回按比例缩放音量与音高后的不可变副本（用于多目标阶梯压限与关键音 Ducking）。 */
    public SoundLayer withMixScale(float volumeMul, float pitchMul) {
        if (Math.abs(volumeMul - 1f) < 1e-4f && Math.abs(pitchMul - 1f) < 1e-4f) return this;
        return new SoundLayer(soundId, source, position, volume * volumeMul, pitch * pitchMul,
                pitchJitter, volumeJitter, delayTicks, durationTicks, priority,
                coalesceKey, coalesceWindowTicks, maxDistance, respectSpellVolume);
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static final class Builder {
        private final ResourceLocation soundId;
        private SoundSource source;
        private final Vec3 position;
        private float volume = 0.5f;
        private float pitch = 1.0f;
        private float pitchJitter = 0.03f;
        private float volumeJitter = 0.04f;
        private int delayTicks = 0;
        private int durationTicks = DEFAULT_DURATION_TICKS;
        private SoundPriority priority = SoundPriority.NORMAL;
        private String coalesceKey;
        private int coalesceWindowTicks = DEFAULT_COALESCE_WINDOW;
        private float maxDistance;
        private boolean respectSpellVolume;

        private Builder(ResourceLocation soundId, SoundSource source, Vec3 position,
                        float maxDistance, boolean respectSpellVolume) {
            this.soundId = Objects.requireNonNull(soundId, "soundId");
            this.source = Objects.requireNonNull(source, "source");
            this.position = Objects.requireNonNull(position, "position");
            this.maxDistance = maxDistance;
            this.respectSpellVolume = respectSpellVolume;
        }

        public Builder source(SoundSource source) { this.source = source; return this; }
        public Builder volume(float volume) { this.volume = volume; return this; }
        public Builder pitch(float pitch) { this.pitch = pitch; return this; }
        public Builder pitchJitter(float pitchJitter) { this.pitchJitter = pitchJitter; return this; }
        public Builder volumeJitter(float volumeJitter) { this.volumeJitter = volumeJitter; return this; }
        public Builder delay(int delayTicks) { this.delayTicks = delayTicks; return this; }
        public Builder duration(int durationTicks) { this.durationTicks = durationTicks; return this; }
        public Builder priority(SoundPriority priority) { this.priority = priority; return this; }
        public Builder maxDistance(float maxDistance) { this.maxDistance = maxDistance; return this; }
        public Builder respectSpellVolume(boolean respectSpellVolume) {
            this.respectSpellVolume = respectSpellVolume;
            return this;
        }
        public Builder coalesce(String key, int windowTicks) {
            this.coalesceKey = key;
            this.coalesceWindowTicks = windowTicks;
            return this;
        }

        public SoundLayer build() {
            return new SoundLayer(soundId, source, position, volume, pitch, pitchJitter, volumeJitter,
                    delayTicks, durationTicks, priority, coalesceKey, coalesceWindowTicks,
                    maxDistance, respectSpellVolume);
        }
    }
}
