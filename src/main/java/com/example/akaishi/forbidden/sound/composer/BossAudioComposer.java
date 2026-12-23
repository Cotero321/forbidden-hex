package com.example.akaishi.forbidden.sound.composer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * BOSS（阿盖托洛丝 / 奇美拉）音效编排器：
 * 预警、转阶段、破印、头部瘫痪与倒地强制 {@link SoundPriority#CRITICAL}，
 * 确保关键 BOSS 交互信号绝不会被玩家的连发词魔法淹没。
 */
public final class BossAudioComposer {
    public static final float DEFAULT_BOSS_VOLUME = 1.35f;
    public static final float DEFAULT_BOSS_RANGE = 36.0f;

    private BossAudioComposer() { }

    public static SoundCuePlan compose(SoundEvent event, Vec3 position, float volume, float pitch) {
        if (event == null || position == null) return SoundCuePlan.empty();
        return compose(event.getLocation(), position, volume, pitch);
    }

    public static SoundCuePlan compose(ResourceLocation soundId, Vec3 position, float volume, float pitch) {
        if (soundId == null || position == null) return SoundCuePlan.empty();
        String path = soundId.getPath();
        SoundPriority priority = priorityFor(path);
        float range = Math.max(24.0f, Math.min(48.0f, Math.max(volume * 16.0f, DEFAULT_BOSS_RANGE)));
        float pitchJitter = isStrictPitchCue(path) ? 0.012f : 0.030f;
        int duration = priority == SoundPriority.CRITICAL ? 60 : 45;
        String coalesceKey = "boss:" + path;
        int coalesceWindow = isStrictPitchCue(path) ? 1 : 2;

        return SoundCuePlan.of(SoundLayer.of(soundId, SoundSource.HOSTILE, position)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(pitchJitter)
                .volumeJitter(0.03f)
                .duration(duration)
                .priority(priority)
                .maxDistance(range)
                .coalesce(coalesceKey, coalesceWindow)
                .build());
    }

    public static SoundPriority priorityFor(String path) {
        if (path.contains("warn") || path.contains("phase_") || path.contains("sign_")
                || path.contains("defeat") || path.contains("collapse")
                || path.contains("head_disabled") || path.contains("entrance_")
                || path.contains("cinematic_") || path.contains("unnameable_whisper")
                || path.contains("bombard_impact") || path.contains("grab_smash")
                || path.contains("orb_impact")
                || path.contains("growl") || path.contains("roar")) {
            return SoundPriority.CRITICAL;
        }
        return SoundPriority.IMPORTANT;
    }

    private static boolean isStrictPitchCue(String path) {
        return path.contains("phase_") || path.contains("entrance_")
                || path.contains("cinematic_") || path.contains("wither_shoot")
                || path.contains("triple_throw");
    }
}
