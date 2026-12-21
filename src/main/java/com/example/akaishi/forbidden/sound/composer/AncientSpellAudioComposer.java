package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import net.minecraft.world.phys.Vec3;

/**
 * 远古法术（Ancient Spell）分层编排器：
 * 按 cue 语义与阶段自动赋予优先级、自然微扰与同位置防抖窗口，统一走 {@link SoundBudgetPlanner}。
 */
public final class AncientSpellAudioComposer {
    public static final float BASE_VOLUME = 0.34f;

    private AncientSpellAudioComposer() { }

    public static SoundCuePlan compose(String cue, Vec3 position) {
        return compose(cue, position, null);
    }

    public static SoundCuePlan compose(String cue, Vec3 position, AncientSpellFx.Phase phase) {
        if (cue == null || cue.isEmpty() || position == null) return SoundCuePlan.empty();
        SoundPriority priority = priorityFor(cue, phase);
        float volume = volumeFor(cue, priority);
        float pitchJitter = isHeavyCue(cue) ? 0.020f : 0.035f;
        int coalesceWindow = phase == AncientSpellFx.Phase.PULSE ? 4 : 2;
        String coalesceKey = "ancient:" + cue + ":" + ((int) Math.floor(position.x / 2d))
                + ":" + ((int) Math.floor(position.y / 2d))
                + ":" + ((int) Math.floor(position.z / 2d));

        return SoundCuePlan.of(SoundLayer.builder(AncientSpellSoundCatalog.eventId(cue), position)
                .volume(volume)
                .pitch(1.0f)
                .pitchJitter(pitchJitter)
                .volumeJitter(0.03f)
                .priority(priority)
                .coalesce(coalesceKey, coalesceWindow)
                .build());
    }

    public static SoundPriority priorityFor(String cue, AncientSpellFx.Phase phase) {
        if (phase == AncientSpellFx.Phase.RESIST || phase == AncientSpellFx.Phase.FAIL
                || cue.endsWith("_resist") || cue.endsWith("_rejected")
                || cue.endsWith("_detonate") || cue.endsWith("_collapse")
                || cue.endsWith("_fracture") || cue.endsWith("_reflect")
                || cue.endsWith("_impact") || cue.endsWith("_soul_rise")
                || cue.endsWith("_warning")) {
            return SoundPriority.CRITICAL;
        }
        if (phase == AncientSpellFx.Phase.COMMIT || phase == AncientSpellFx.Phase.BEGIN
                || phase == AncientSpellFx.Phase.HIT
                || cue.endsWith("_release") || cue.endsWith("_launch")
                || cue.endsWith("_entity") || cue.endsWith("_hit")
                || cue.endsWith("_form") || cue.endsWith("_open")) {
            return SoundPriority.IMPORTANT;
        }
        return SoundPriority.NORMAL;
    }

    private static float volumeFor(String cue, SoundPriority priority) {
        if (priority == SoundPriority.CRITICAL) return BASE_VOLUME * 1.12f;
        if (cue.endsWith("_ember") || cue.endsWith("_aftershock")) return BASE_VOLUME * 0.85f;
        return BASE_VOLUME;
    }

    private static boolean isHeavyCue(String cue) {
        return cue.endsWith("_impact") || cue.endsWith("_detonate")
                || cue.endsWith("_collapse") || cue.endsWith("_erupt");
    }
}
