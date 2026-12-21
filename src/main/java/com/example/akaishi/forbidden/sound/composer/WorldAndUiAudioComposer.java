package com.example.akaishi.forbidden.sound.composer;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * 仪式、工坊设备、母神祭坛与 UI 的统一音效编排器：
 * <ul>
 *     <li>设备循环/加工启动自动带同坐标防抖，防止多台并排设备产生机械共振；</li>
 *     <li>仪式阶段与反噬带高优先级，确保仪式成败反馈清晰可辨；</li>
 *     <li>UI 交互采用相对无衰减播放 + 1 tick 防抖，连点不炸音。</li>
 * </ul>
 */
public final class WorldAndUiAudioComposer {
    private WorldAndUiAudioComposer() { }

    public static SoundCuePlan ritual(SoundEvent event, BlockPos core, boolean backlash) {
        if (event == null || core == null) return SoundCuePlan.empty();
        Vec3 pos = Vec3.atCenterOf(core);
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.BLOCKS, pos)
                .volume(backlash ? 0.75f : 0.65f)
                .pitch(1.0f)
                .pitchJitter(0.025f)
                .volumeJitter(0.03f)
                .duration(50)
                .priority(backlash ? SoundPriority.CRITICAL : SoundPriority.IMPORTANT)
                .maxDistance(28.0f)
                .coalesce("ritual:" + core.asLong() + ":" + event.getLocation().getPath(), 3)
                .build());
    }

    public static SoundCuePlan equipment(SoundEvent event, BlockPos pos, float volume, boolean finish) {
        if (event == null || pos == null) return SoundCuePlan.empty();
        Vec3 at = Vec3.atCenterOf(pos);
        // 设备工作音按 4x4x4 区块网格做轻量聚合防抖，避免并排多台机器同时响成一片噪音
        String key = "equip:" + event.getLocation().getPath() + ":"
                + (pos.getX() >> 2) + ":" + (pos.getY() >> 2) + ":" + (pos.getZ() >> 2);
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.BLOCKS, at)
                .volume(volume)
                .pitch(1.0f)
                .pitchJitter(finish ? 0.03f : 0.045f)
                .volumeJitter(0.04f)
                .duration(finish ? 35 : 24)
                .priority(finish ? SoundPriority.NORMAL : SoundPriority.AMBIENT)
                .maxDistance(18.0f)
                .coalesce(key, finish ? 2 : 5)
                .build());
    }

    public static SoundCuePlan altarWhisper(SoundEvent event, Vec3 pos, float volume, float pitch) {
        if (event == null || pos == null) return SoundCuePlan.empty();
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.BLOCKS, pos)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.04f)
                .volumeJitter(0.04f)
                .duration(35)
                .priority(SoundPriority.IMPORTANT)
                .maxDistance(22.0f)
                .coalesce("altar:whisper:" + ((int) Math.floor(pos.x / 4d)) + ":" + ((int) Math.floor(pos.z / 4d)), 6)
                .build());
    }

    /** 定向发给单个玩家的不可名状低语（如母神祭坛侵蚀/仪式完成爆发），沿用 PLAYERS 通道与高优先级。 */
    public static SoundCuePlan playerWhisper(SoundEvent event, Vec3 pos, float volume, float pitch) {
        if (event == null || pos == null) return SoundCuePlan.empty();
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.PLAYERS, pos)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.06f)
                .volumeJitter(0.04f)
                .duration(35)
                .priority(SoundPriority.CRITICAL)
                .maxDistance(24.0f)
                .coalesce("altar:player_whisper:" + event.getLocation().getPath(), 4)
                .build());
    }

    public static SoundCuePlan ritualCue(SoundEvent event, BlockPos pos, float volume, float pitch, boolean critical) {
        if (event == null || pos == null) return SoundCuePlan.empty();
        Vec3 at = Vec3.atCenterOf(pos);
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.BLOCKS, at)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.02f)
                .volumeJitter(0.03f)
                .duration(45)
                .priority(critical ? SoundPriority.CRITICAL : SoundPriority.IMPORTANT)
                .maxDistance(32.0f)
                .coalesce("ritual:cue:" + pos.asLong() + ":" + event.getLocation().getPath(), 2)
                .build());
    }

    public static SoundCuePlan blockInteraction(SoundEvent event, BlockPos pos, float volume, float pitch) {
        if (event == null || pos == null) return SoundCuePlan.empty();
        Vec3 at = Vec3.atCenterOf(pos);
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.BLOCKS, at)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.03f)
                .volumeJitter(0.03f)
                .duration(24)
                .priority(SoundPriority.NORMAL)
                .maxDistance(18.0f)
                .coalesce("block:" + pos.asLong() + ":" + event.getLocation().getPath(), 2)
                .build());
    }

    public static SoundCuePlan ambientLocal(SoundEvent event, Vec3 pos, float volume, float pitch, String tag) {
        if (event == null || pos == null) return SoundCuePlan.empty();
        String key = "ambient:" + (tag == null || tag.isEmpty() ? event.getLocation().getPath() : tag);
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.AMBIENT, pos)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.02f)
                .volumeJitter(0.03f)
                .duration(40)
                .priority(SoundPriority.AMBIENT)
                .maxDistance(24.0f)
                .coalesce(key, 4)
                .build());
    }

    public static SoundCuePlan weatherLocal(SoundEvent event, Vec3 pos, float volume, float pitch) {
        if (event == null || pos == null) return SoundCuePlan.empty();
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.WEATHER, pos)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.02f)
                .volumeJitter(0.03f)
                .duration(40)
                .priority(SoundPriority.AMBIENT)
                .maxDistance(24.0f)
                .coalesce("weather:" + event.getLocation().getPath(), 6)
                .build());
    }

    public static SoundCuePlan ui(SoundEvent event, boolean reject) {
        return ui(event, 0.8f, reject);
    }

    public static SoundCuePlan ui(SoundEvent event, float volume, boolean reject) {
        if (event == null) return SoundCuePlan.empty();
        return ui(event.getLocation(), volume, reject);
    }

    public static SoundCuePlan ui(ResourceLocation soundId, boolean reject) {
        return ui(soundId, 0.8f, reject);
    }

    public static SoundCuePlan ui(ResourceLocation soundId, float volume, boolean reject) {
        if (soundId == null) return SoundCuePlan.empty();
        return SoundCuePlan.of(SoundLayer.ui(soundId)
                .volume(volume)
                .pitch(1.0f)
                .pitchJitter(reject ? 0.01f : 0.02f)
                .priority(reject ? SoundPriority.CRITICAL : SoundPriority.IMPORTANT)
                .coalesce("ui:" + soundId.getPath(), 1)
                .build());
    }
}
