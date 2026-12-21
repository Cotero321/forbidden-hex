package com.example.akaishi.forbidden.sound.composer;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * 实体战斗、使魔技能、影怪与锻造武器的统一音效编排器：
 * <ul>
 *     <li>所有实体的技能/预警/受击反馈统一走 {@link SoundBudgetPlanner}，避免群怪或连击时声部爆炸；</li>
 *     <li>预警、重击与防御类音赋予 {@link SoundPriority#IMPORTANT}，普通攻击为 {@link SoundPriority#NORMAL}；</li>
 *     <li>按空间网格轻量防抖，确保多人混战或群怪齐攻时保留打击感而不炸耳。</li>
 * </ul>
 */
public final class EntityCombatAudioComposer {
    private EntityCombatAudioComposer() { }

    public static SoundCuePlan mobSkill(SoundEvent event, SoundSource source, Vec3 position,
                                        float volume, float pitch, boolean highPriority) {
        if (event == null || source == null || position == null) return SoundCuePlan.empty();
        float range = Math.max(18.0f, Math.min(36.0f, Math.max(volume * 16.0f, 22.0f)));
        String key = "combat:" + event.getLocation().getPath()
                + ":" + ((int) Math.floor(position.x / 3d))
                + ":" + ((int) Math.floor(position.z / 3d));
        return SoundCuePlan.of(SoundLayer.of(event, source, position)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.035f)
                .volumeJitter(0.04f)
                .duration(35)
                .priority(highPriority ? SoundPriority.IMPORTANT : SoundPriority.NORMAL)
                .maxDistance(range)
                .coalesce(key, 2)
                .build());
    }

    public static SoundCuePlan mobAttack(SoundEvent event, SoundSource source, Vec3 position,
                                         float volume, float pitch) {
        return mobSkill(event, source, position, volume, pitch, false);
    }

    public static SoundCuePlan hostileSkill(SoundEvent event, Vec3 position,
                                            float volume, float pitch, boolean highPriority) {
        return mobSkill(event, SoundSource.HOSTILE, position, volume, pitch, highPriority);
    }

    public static SoundCuePlan hostileAttack(SoundEvent event, Vec3 position, float volume, float pitch) {
        return hostileSkill(event, position, volume, pitch, false);
    }

    public static SoundCuePlan hostileWarn(SoundEvent event, Vec3 position, float volume, float pitch) {
        return hostileSkill(event, position, volume, pitch, true);
    }

    public static SoundCuePlan familiarAction(SoundEvent event, Vec3 position, float volume, float pitch) {
        return familiarSkill(event, position, volume, pitch, false);
    }

    public static SoundCuePlan familiarSkill(SoundEvent event, Vec3 position,
                                             float volume, float pitch, boolean protective) {
        if (event == null || position == null) return SoundCuePlan.empty();
        String key = "familiar:" + event.getLocation().getPath()
                + ":" + ((int) Math.floor(position.x / 3d))
                + ":" + ((int) Math.floor(position.z / 3d));
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.NEUTRAL, position)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.03f)
                .volumeJitter(0.04f)
                .duration(32)
                .priority(protective ? SoundPriority.IMPORTANT : SoundPriority.NORMAL)
                .maxDistance(24.0f)
                .coalesce(key, 2)
                .build());
    }

    public static SoundCuePlan weaponImpact(SoundEvent event, Vec3 position, float volume, float pitch) {
        return playerWeaponImpact(event, position, volume, pitch, true);
    }

    public static SoundCuePlan playerWeaponImpact(SoundEvent event, Vec3 position,
                                                  float volume, float pitch, boolean heavy) {
        if (event == null || position == null) return SoundCuePlan.empty();
        String key = "weapon:" + event.getLocation().getPath()
                + ":" + ((int) Math.floor(position.x / 2d))
                + ":" + ((int) Math.floor(position.z / 2d));
        return SoundCuePlan.of(SoundLayer.of(event, SoundSource.PLAYERS, position)
                .volume(volume)
                .pitch(pitch)
                .pitchJitter(0.025f)
                .volumeJitter(0.03f)
                .duration(30)
                .priority(heavy ? SoundPriority.IMPORTANT : SoundPriority.NORMAL)
                .maxDistance(24.0f)
                .coalesce(key, 1)
                .build());
    }
}
