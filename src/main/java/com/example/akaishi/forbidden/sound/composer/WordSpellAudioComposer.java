package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.visual.WardVisualEvent;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import net.minecraft.world.phys.Vec3;

/**
 * 词魔法实时混音与分层编排器：
 * 将服务端已结算下发的 {@link ReworkCastFx} + {@link ReworkFxDescriptor} 实时翻译为多层次 {@link SoundCuePlan}
 * 与循环音指令 {@link LoopDirective}。
 * <p>核心原则：
 * <ul>
 *     <li>严守「只听服务端已结算事件、客户端不推断结果」的合同；</li>
 *     <li>100% 复用 {@link WordSoundCatalog} 中已验收的 67 条 CC0/CC-BY 实录拟音；</li>
 *     <li>将 11 种墨（{@link InkAcousticProfile}）、形态词、时序词、修饰词（尤其是「敛」的声光克制）
 *         与主副效果权重实时映射为音高、微扰、错峰延迟与音量曲线。</li>
 * </ul>
 */
public final class WordSpellAudioComposer {
    public static final float WORD_BASE_VOLUME = 0.50f;
    public static final float PHASE_BASE_VOLUME = 0.40f;
    private static final String CHANNEL_LABEL = WordKey.CHANNEL.label();

    public sealed interface LoopDirective permits LoopNone, LoopStart, LoopStop { }
    public record LoopNone() implements LoopDirective { }
    public record LoopStart(String cue, Vec3 position, float pitch, float volumeScale) implements LoopDirective { }
    public record LoopStop() implements LoopDirective { }

    public static final LoopDirective LOOP_NONE = new LoopNone();
    public static final LoopDirective LOOP_STOP = new LoopStop();

    public record ComposedWordAudio(SoundCuePlan plan, LoopDirective loop) {
        public static final ComposedWordAudio SILENT = new ComposedWordAudio(SoundCuePlan.empty(), LOOP_NONE);
    }

    /** 修饰/形态/时序词汇总出的声学塑形参数。 */
    public record AcousticShaping(
            float pitchMul,
            float volumeMul,
            float extraPitchJitter,
            int staggerDeltaTicks,
            boolean restrained,
            boolean hasRamp,
            boolean hasEcho,
            boolean hasBurst,
            boolean hasCharge,
            boolean multiCarrier) {

        public static final AcousticShaping NEUTRAL = new AcousticShaping(
                1f, 1f, 0f, 0, false, false, false, false, false, false);
    }

    private WordSpellAudioComposer() { }

    /**
     * 编排一次词魔法施法/结算事件。注意：调用方需自行先处理 {@code MAX_LATE_TICKS} 过期判断（但 STOP/FAIL 的停循环始终执行）。
     */
    public static ComposedWordAudio composeCast(ReworkCastFx event, ReworkFxDescriptor descriptor) {
        var sound = event.phase() == ReworkCastFx.Phase.SOUND ? ReworkCastFx.Sound.fromReason(event.reason()) : null;
        boolean stopLoop = event.phase() == ReworkCastFx.Phase.STOP
                || event.phase() == ReworkCastFx.Phase.FAIL
                || (event.phase() == ReworkCastFx.Phase.COMMIT && !isChannel(descriptor))
                || sound == ReworkCastFx.Sound.CHANNEL_STOP;

        LoopDirective loop = stopLoop ? LOOP_STOP : LOOP_NONE;
        Vec3 origin = event.a();
        Vec3 contact = event.b();
        AcousticShaping shaping = analyzeShaping(descriptor);
        InkAcousticProfile primaryInk = primaryInkOf(descriptor);
        SoundCuePlan.Builder plan = SoundCuePlan.builder();

        switch (event.phase()) {
            case CHARGE -> {
                float chargePitch = primaryInk.pitchBase() * shaping.pitchMul() * 0.96f;
                if (descriptor != null && descriptor.windupTicks() > 0 && descriptor.windupTicks() <= 4) {
                    chargePitch *= 1.08f;
                }
                plan.add(phaseLayer("windup", origin, primaryInk, shaping, chargePitch, 1.0f, 0,
                        SoundPriority.NORMAL, "word_charge:" + event.session(), 4));
            }
            case COMMIT -> {
                float chargeBoost = shaping.hasCharge() ? (0.94f + 0.22f * event.amountRatio()) : 1.0f;
                float releasePitch = primaryInk.pitchBase() * shaping.pitchMul() * (shaping.hasCharge() ? (0.96f + 0.08f * event.amountRatio()) : 1.0f);
                plan.add(phaseLayer("release", origin, primaryInk, shaping, releasePitch, chargeBoost, 0,
                        SoundPriority.IMPORTANT, null, 0));

                if (descriptor != null) {
                    String deliveryCue = WordSoundCatalog.forLabel(descriptor.delivery());
                    if (deliveryCue != null) {
                        int stagger = Math.max(0, 1 + primaryInk.staggerOffsetTicks() + shaping.staggerDeltaTicks());
                        float deliveryPitch = primaryInk.pitchBase() * shaping.pitchMul();
                        plan.add(wordLayer(deliveryCue, origin, primaryInk, shaping, deliveryPitch, chargeBoost,
                                stagger, SoundPriority.IMPORTANT, null, 0));
                    }
                    if (isChannel(descriptor)) {
                        loop = new LoopStart("channel_loop", origin,
                                clampPitch(primaryInk.loopPitch() * shaping.pitchMul()),
                                shaping.volumeMul() * primaryInk.volumeScale());
                    }
                }
            }
            case PULSE -> {
                if (descriptor != null) {
                    float pulsePitch = primaryInk.pitchBase() * shaping.pitchMul() * rampPitchFactor(shaping, event.amountRatio());
                    float pulseVol = rampVolumeFactor(shaping, event.amountRatio());
                    if (shaping.hasBurst()) {
                        pulsePitch *= 1.0f + 0.03f * (event.revision() % 3);
                    }
                    if (contains(descriptor, WordKey.RAIN)) {
                        // 雨在发射(ratio=0)与落地(ratio=1)各发一次 PULSE，仅发射段播 rain_pass
                        if (event.amountRatio() == 0f) {
                            plan.add(phaseLayer("rain_pass", contact, primaryInk, shaping, pulsePitch, pulseVol, 0,
                                    SoundPriority.NORMAL, "word_pulse:" + event.session() + ":rain_pass", 2));
                        }
                    } else if (contains(descriptor, WordKey.WAVE)) {
                        plan.add(phaseLayer("wave_front", contact, primaryInk, shaping, pulsePitch, pulseVol, 0,
                                SoundPriority.NORMAL, "word_pulse:" + event.session() + ":wave_front", 2));
                    } else if (isChannel(descriptor)) {
                        loop = new LoopStart("channel_loop", origin,
                                clampPitch(primaryInk.loopPitch() * shaping.pitchMul()),
                                shaping.volumeMul() * primaryInk.volumeScale());
                        plan.add(phaseLayer("channel_pulse", contact, primaryInk, shaping, pulsePitch, pulseVol, 0,
                                SoundPriority.NORMAL, "word_pulse:" + event.session() + ":channel_pulse", 2));
                    }
                }
            }
            case HIT, APPLIED -> appendResultLayers(plan, event, descriptor, shaping, contact);
            case SOUND -> {
                if (sound == ReworkCastFx.Sound.HOLD_CHARGE) {
                    loop = new LoopStart(sound.cue(), origin,
                            clampPitch(primaryInk.loopPitch() * shaping.pitchMul()),
                            shaping.volumeMul() * primaryInk.volumeScale());
                } else if (sound == ReworkCastFx.Sound.RESULT) {
                    appendResultLayers(plan, event, descriptor, shaping, contact);
                } else if (sound != null) {
                    SoundPriority prio = priorityForFeedbackSound(sound);
                    float fbPitch = primaryInk.pitchBase() * (sound == ReworkCastFx.Sound.CHAIN_HOP ? 1.06f : 1.0f);
                    plan.add(phaseLayer(sound.cue(), contact, primaryInk, shaping, fbPitch, 1.0f, 0,
                            prio, "word_sound:" + event.session() + ":" + sound.cue(), 2));
                }
            }
            case RESISTED -> {
                boolean waveOccluded = event.reason() == ReworkCastFx.WAVE_OCCLUDED_REASON
                        && descriptor != null && contains(descriptor, WordKey.WAVE);
                String cue = waveOccluded ? "wave_occluded" : "resisted";
                plan.add(phaseLayer(cue, contact, InkAcousticProfile.NEUTRAL, shaping, 1.0f, 1.0f, 0,
                        SoundPriority.CRITICAL, "word_resist:" + event.session() + ":" + cue, 2));
            }
            case FAIL -> {
                String failCue = WordSoundCatalog.forFailure(event.reason());
                plan.add(phaseLayer(failCue, origin, InkAcousticProfile.NEUTRAL, AcousticShaping.NEUTRAL,
                        1.0f, 1.0f, 0, SoundPriority.CRITICAL, "word_fail:" + failCue, 3));
            }
            default -> { }
        }

        return new ComposedWordAudio(plan.build(), loop);
    }

    /** 编排护盾受击/破碎/自然消散事件。 */
    public static SoundCuePlan composeWard(WardVisualEvent event, Vec3 at) {
        return switch (event.kind()) {
            case HIT -> {
                boolean active = event.active();
                String cue = active ? "ward_absorb" : "ward_break";
                SoundPriority prio = active ? SoundPriority.IMPORTANT : SoundPriority.CRITICAL;
                yield SoundCuePlan.of(SoundLayer.builder(WordSoundCatalog.event(cue), at)
                        .volume(active ? PHASE_BASE_VOLUME : WORD_BASE_VOLUME)
                        .pitch(active ? 1.02f : 0.94f)
                        .pitchJitter(0.03f)
                        .priority(prio)
                        .coalesce("ward:" + event.identity() + ":" + cue, 2)
                        .build());
            }
            case EXPIRED -> SoundCuePlan.of(SoundLayer.builder(WordSoundCatalog.event("ward_fade"), at)
                    .volume(PHASE_BASE_VOLUME)
                    .pitch(0.96f)
                    .pitchJitter(0.02f)
                    .priority(SoundPriority.NORMAL)
                    .coalesce("ward:" + event.identity() + ":ward_fade", 4)
                    .build());
            default -> SoundCuePlan.empty();
        };
    }

    /** 汇总一个法术描述符中全部形态/时序/修饰词对声学的塑形参数。 */
    public static AcousticShaping analyzeShaping(ReworkFxDescriptor descriptor) {
        if (descriptor == null) return AcousticShaping.NEUTRAL;
        float pitchMul = 1.0f;
        float volumeMul = 1.0f;
        float extraJitter = 0.0f;
        int staggerDelta = 0;
        boolean restrained = false;
        boolean hasRamp = false;
        boolean hasEcho = false;
        boolean hasBurst = false;
        boolean hasCharge = false;
        boolean multiCarrier = false;

        for (ReworkFxDescriptor.WordCue wc : descriptor.words()) {
            ReworkWordCatalog.Word word = ReworkWordCatalog.byId(wc.id());
            if (word == null || word.key() == null) continue;
            switch (word.key()) {
                case RESTRAIN -> {
                    restrained = true;
                    volumeMul *= 0.65f;
                    pitchMul *= 0.98f;
                }
                case WEIGHT -> {
                    pitchMul *= 0.86f;
                    volumeMul *= 1.10f;
                    staggerDelta += 1;
                }
                case EXPAND, VOLUME, DOME -> {
                    pitchMul *= 0.91f;
                    volumeMul *= 1.05f;
                }
                case FOCUS -> {
                    pitchMul *= 1.07f;
                    volumeMul *= 1.04f;
                }
                case HASTE, QUICK -> {
                    pitchMul *= 1.11f;
                    staggerDelta -= 1;
                }
                case LINGER, SUSTAIN -> pitchMul *= 0.92f;
                case FORK, SCATTER -> {
                    multiCarrier = true;
                    extraJitter += 0.03f;
                }
                case RAMP -> hasRamp = true;
                case ECHO -> hasEcho = true;
                case BURST -> hasBurst = true;
                case CHARGE -> hasCharge = true;
                default -> { }
            }
        }
        pitchMul = Math.max(0.68f, Math.min(1.45f, pitchMul));
        volumeMul = Math.max(0.45f, Math.min(1.25f, volumeMul));
        return new AcousticShaping(pitchMul, volumeMul, extraJitter, staggerDelta,
                restrained, hasRamp, hasEcho, hasBurst, hasCharge, multiCarrier);
    }

    private static void appendResultLayers(SoundCuePlan.Builder plan, ReworkCastFx event,
                                           ReworkFxDescriptor descriptor, AcousticShaping shaping, Vec3 at) {
        if (descriptor == null || event.effectIndex() < 0 || event.effectIndex() >= descriptor.effects().size()) return;
        ReworkFxDescriptor.Effect effect = descriptor.effects().get(event.effectIndex());
        String cue = WordSoundCatalog.forWordId(effect.word());
        if (cue == null) return;

        InkAcousticProfile ink = InkAcousticProfile.of(effect.ink());
        boolean secondary = event.effectIndex() > 0;
        float volMul = (secondary ? 0.78f : 1.0f) * rampVolumeFactor(shaping, event.amountRatio());
        float pitch = ink.pitchBase() * shaping.pitchMul() * rampPitchFactor(shaping, event.amountRatio());
        if (secondary) pitch *= 1.04f;
        int delay = secondary ? 1 : 0;
        SoundPriority prio = secondary ? SoundPriority.NORMAL : SoundPriority.IMPORTANT;
        int coalesceWindow = shaping.multiCarrier() ? 3 : 2;

        plan.add(wordLayer(cue, at, ink, shaping, pitch, volMul, delay, prio,
                "word_hit:" + event.session() + ":" + cue, coalesceWindow));

        // 含「回」词时，给主效果补一层轻量延迟余韵，拉出回响层次
        if (shaping.hasEcho() && !secondary) {
            plan.add(wordLayer(cue, at, ink, shaping, pitch * 1.07f, volMul * 0.42f, delay + 3,
                    SoundPriority.AMBIENT, "word_echo:" + event.session() + ":" + cue, 4));
        }
    }

    private static SoundLayer wordLayer(String cue, Vec3 at, InkAcousticProfile ink, AcousticShaping shaping,
                                        float pitch, float volumeMul, int delayTicks, SoundPriority priority,
                                        String coalesceKey, int coalesceWindow) {
        return SoundLayer.builder(WordSoundCatalog.event(cue), at)
                .volume(WORD_BASE_VOLUME * ink.volumeScale() * shaping.volumeMul() * volumeMul)
                .pitch(pitch)
                .pitchJitter(ink.pitchJitter() + shaping.extraPitchJitter())
                .volumeJitter(0.04f)
                .delay(delayTicks)
                .priority(priority)
                .coalesce(coalesceKey, coalesceWindow)
                .build();
    }

    private static SoundLayer phaseLayer(String cue, Vec3 at, InkAcousticProfile ink, AcousticShaping shaping,
                                         float pitch, float volumeMul, int delayTicks, SoundPriority priority,
                                         String coalesceKey, int coalesceWindow) {
        return SoundLayer.builder(WordSoundCatalog.event(cue), at)
                .volume(PHASE_BASE_VOLUME * ink.volumeScale() * shaping.volumeMul() * volumeMul)
                .pitch(pitch)
                .pitchJitter(ink.pitchJitter() * 0.75f + shaping.extraPitchJitter())
                .volumeJitter(0.03f)
                .delay(delayTicks)
                .priority(priority)
                .coalesce(coalesceKey, coalesceWindow)
                .build();
    }

    private static SoundPriority priorityForFeedbackSound(ReworkCastFx.Sound sound) {
        return switch (sound) {
            case CHARGE_READY, MARK_TRIGGER, SCREEN_EXHAUSTED, GUARD_DISCONNECT,
                 CONCEAL_EXPOSED, SHIFT_BLOCKED, RECOIL_RETALIATE -> SoundPriority.CRITICAL;
            case SCREEN_INTERCEPT, DECOY_HIT, EMPOWER_SPENT, SENSE_FOUND,
                 CHAIN_HOP, TRIGGER_ARM, SIPHON_RESTORE, SHIFT_DEPART -> SoundPriority.IMPORTANT;
            default -> SoundPriority.NORMAL;
        };
    }

    private static InkAcousticProfile primaryInkOf(ReworkFxDescriptor descriptor) {
        if (descriptor == null || descriptor.effects().isEmpty()) return InkAcousticProfile.NEUTRAL;
        return InkAcousticProfile.of(descriptor.effects().get(0).ink());
    }

    private static float rampPitchFactor(AcousticShaping shaping, float amountRatio) {
        if (!shaping.hasRamp()) return 1.0f;
        return 0.90f + 0.28f * Math.max(0f, Math.min(1f, amountRatio));
    }

    private static float rampVolumeFactor(AcousticShaping shaping, float amountRatio) {
        if (!shaping.hasRamp()) return 1.0f;
        return 0.88f + 0.24f * Math.max(0f, Math.min(1f, amountRatio));
    }

    private static float clampPitch(float pitch) {
        return Math.max(SoundLayer.MIN_PITCH, Math.min(SoundLayer.MAX_PITCH, pitch));
    }

    private static boolean isChannel(ReworkFxDescriptor descriptor) {
        return descriptor != null && CHANNEL_LABEL.equals(descriptor.delivery());
    }

    private static boolean contains(ReworkFxDescriptor descriptor, WordKey key) {
        String id = key.word().id();
        for (ReworkFxDescriptor.WordCue wc : descriptor.words()) {
            if (id.equals(wc.id())) return true;
        }
        return false;
    }
}
