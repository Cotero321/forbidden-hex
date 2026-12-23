package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import net.minecraft.world.phys.Vec3;

/**
 * 远古法术（Ancient Spell）分层编排器：
 * 按 cue 语义与阶段自动赋予优先级、自然微扰、隐蔽技能克制听距与同位置防抖窗口，统一走 {@link SoundBudgetPlanner}。
 */
public final class AncientSpellAudioComposer {
    /** 与词魔法主基准音量（0.50f）拉齐，消除两套魔法系统实机响度割裂。 */
    public static final float BASE_VOLUME = 0.48f;
    public static final float STEALTH_MAX_DISTANCE = 18.0f;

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
        float maxDistance = isStealthCue(cue) ? STEALTH_MAX_DISTANCE : SoundLayer.DEFAULT_MAX_DISTANCE;
        String coalesceKey = "ancient:" + cue + ":" + ((int) Math.floor(position.x / 2d))
                + ":" + ((int) Math.floor(position.y / 2d))
                + ":" + ((int) Math.floor(position.z / 2d));

        return SoundCuePlan.of(SoundLayer.builder(AncientSpellSoundCatalog.eventId(cue), position)
                .volume(volume)
                .pitch(1.0f)
                .pitchJitter(pitchJitter)
                .volumeJitter(0.03f)
                .priority(priority)
                .maxDistance(maxDistance)
                .coalesce(coalesceKey, coalesceWindow)
                .build());
    }

    public static SoundPriority priorityFor(String cue, AncientSpellFx.Phase phase) {
        if (phase == AncientSpellFx.Phase.RESIST || phase == AncientSpellFx.Phase.FAIL
                || cue.endsWith("_resist") || cue.endsWith("_rejected")
                || cue.endsWith("_detonate") || cue.endsWith("_collapse")
                || cue.endsWith("_fracture") || cue.endsWith("_reflect")
                || cue.endsWith("_impact") || cue.endsWith("_soul_rise")
                || cue.endsWith("_warning") || cue.endsWith("_revive")
                || cue.endsWith("_execution") || cue.endsWith("_last_break")
                || cue.endsWith("_erupt")
                || "counter_sigil_counter_hit".equals(cue)
                || "combat_stance_parry".equals(cue)) {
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

    public static boolean isStealthCue(String cue) {
        if (cue == null) return false;
        return cue.startsWith("wall_crawl_")
                || cue.startsWith("tracking_mark_")
                || cue.startsWith("treasure_sight_")
                || cue.startsWith("echo_scout_")
                || cue.startsWith("saving_sigil_");
    }

    private static float volumeFor(String cue, SoundPriority priority) {
        if (isStealthCue(cue)) return BASE_VOLUME * 0.82f;
        if (priority == SoundPriority.CRITICAL) return BASE_VOLUME * 1.10f;
        if (cue.endsWith("_ember") || cue.endsWith("_aftershock")
                || cue.endsWith("_decay") || cue.endsWith("_scald")) {
            return BASE_VOLUME * 0.85f;
        }
        return BASE_VOLUME;
    }

    private static boolean isHeavyCue(String cue) {
        return cue.endsWith("_impact") || cue.endsWith("_detonate")
                || cue.endsWith("_collapse") || cue.endsWith("_erupt")
                || cue.endsWith("_execution") || cue.endsWith("_revive")
                || cue.endsWith("_last_break");
    }
}
