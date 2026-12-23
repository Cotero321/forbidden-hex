package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.visual.WardVisualEvent;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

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
    public record LoopStart(String cue, Vec3 position, float pitch, float targetPitch, int rampTicks,
                            float volumeScale, float maxDistance) implements LoopDirective {
        public LoopStart(String cue, Vec3 position, float pitch, float volumeScale) {
            this(cue, position, pitch, pitch, 0, volumeScale, SoundLayer.DEFAULT_MAX_DISTANCE);
        }
    }
    public record LoopStop() implements LoopDirective { }

    public static final LoopDirective LOOP_NONE = new LoopNone();
    public static final LoopDirective LOOP_STOP = new LoopStop();

    public record ComposedWordAudio(SoundCuePlan plan, LoopDirective loop) {
        public static final ComposedWordAudio SILENT = new ComposedWordAudio(SoundCuePlan.empty(), LOOP_NONE);
    }

    /** 修饰/形态/时序/四源汇总出的声学塑形参数。 */
    public record AcousticShaping(
            float pitchMul,
            float volumeMul,
            float extraPitchJitter,
            float jitterScale,
            int staggerDeltaTicks,
            float maxDistance,
            boolean restrained,
            boolean hasRamp,
            boolean hasEcho,
            boolean hasBurst,
            boolean hasCharge,
            boolean multiCarrier,
            boolean hasBreach,
            boolean hasPierce,
            boolean hasFall,
            boolean hasRise,
            boolean hasVortex,
            boolean hasGuide,
            boolean hasArea,
            boolean hasDome,
            boolean hasLine,
            boolean hasWave) {

        public static final AcousticShaping NEUTRAL = new AcousticShaping(
                1f, 1f, 0f, 1f, 0, SoundLayer.DEFAULT_MAX_DISTANCE,
                false, false, false, false, false, false,
                false, false, false, false, false, false,
                false, false, false, false);
    }

    private WordSpellAudioComposer() { }

    /**
     * 编排一次词魔法施法/结算事件。注意：调用方需自行先处理 {@code MAX_LATE_TICKS} 过期判断（但 STOP/FAIL 的停循环始终执行）。
     */
    public static ComposedWordAudio composeCast(ReworkCastFx event, ReworkFxDescriptor descriptor) {
        return composeCast(event, descriptor, false);
    }

    /**
     * 编排一次词魔法施法/结算事件，支持对本地施法者自身贴脸声层做温和柔化衰减（不削弱 FAIL/RESISTED 等关键反馈）。
     */
    public static ComposedWordAudio composeCast(ReworkCastFx event, ReworkFxDescriptor descriptor, boolean localCaster) {
        var sound = event.phase() == ReworkCastFx.Phase.SOUND ? ReworkCastFx.Sound.fromReason(event.reason()) : null;
        boolean stopLoop = event.phase() == ReworkCastFx.Phase.STOP
                || event.phase() == ReworkCastFx.Phase.FAIL
                || (event.phase() == ReworkCastFx.Phase.COMMIT && !isChannel(descriptor))
                || sound == ReworkCastFx.Sound.CHANNEL_STOP;

        WordAudioMixConfig.Snapshot mix = WordAudioMixConfig.current();
        LoopDirective loop = stopLoop ? LOOP_STOP : LOOP_NONE;
        Vec3 origin = event.a();
        Vec3 contact = event.b();
        AcousticShaping shaping = analyzeShaping(descriptor);
        InkAcousticProfile primaryInk = primaryInkOf(descriptor);
        float tipPitchMul = tipPitchFactor(descriptor);
        float selfMul = localCaster ? mix.selfCastVolumeScale() : 1.0f;
        SoundCuePlan.Builder plan = SoundCuePlan.builder();

        switch (event.phase()) {
            case CHARGE -> {
                float chargePitch = primaryInk.pitchBase() * shaping.pitchMul() * tipPitchMul * 0.96f;
                if (descriptor != null && descriptor.windupTicks() > 0 && descriptor.windupTicks() <= 4) {
                    chargePitch *= 1.08f;
                }
                plan.add(phaseLayer(mix, "windup", origin, primaryInk, shaping, chargePitch, selfMul, 0,
                        SoundPriority.NORMAL, "word_charge:" + event.session(), 4));
            }
            case COMMIT -> {
                float chargeBoost = shaping.hasCharge() ? (0.94f + 0.22f * event.amountRatio()) : 1.0f;
                float releasePitch = primaryInk.pitchBase() * shaping.pitchMul() * tipPitchMul
                        * (shaping.hasCharge() ? (0.96f + 0.08f * event.amountRatio()) : 1.0f);
                float releaseVol = chargeBoost * selfMul;
                if (shaping.hasFall()) releasePitch *= 1.06f;
                else if (shaping.hasDome()) releasePitch *= 0.94f;
                else if (shaping.hasLine()) releasePitch *= 1.04f;
                if (shaping.hasWave()) releaseVol *= 1.04f;

                // 投送族（自身 / 前方定向 / 自身脉冲）无独立投送词，通过 release 音色区分收束与扩散感
                MainDelivery deliveryFamily = descriptor != null ? MainDelivery.of(descriptor.delivery()) : null;
                if (deliveryFamily == MainDelivery.SELF) {
                    releasePitch *= 0.95f;
                    releaseVol *= 0.85f;
                } else if (deliveryFamily == MainDelivery.FRONT) {
                    releasePitch *= 1.04f;
                    releaseVol *= 1.02f;
                } else if (deliveryFamily == MainDelivery.SELF_PULSE) {
                    releasePitch *= 0.90f;
                    releaseVol *= 1.08f;
                }

                plan.add(phaseLayer(mix, "release", origin, primaryInk, shaping, releasePitch, releaseVol, 0,
                        SoundPriority.IMPORTANT, null, 0));

                if (descriptor != null) {
                    String deliveryCue = WordSoundCatalog.forLabel(descriptor.delivery());
                    if (deliveryCue != null) {
                        int stagger = Math.max(0, 1 + primaryInk.staggerOffsetTicks() + shaping.staggerDeltaTicks());
                        float deliveryPitch = primaryInk.pitchBase() * shaping.pitchMul() * tipPitchMul;
                        plan.add(wordLayer(mix, deliveryCue, origin, primaryInk, shaping, deliveryPitch, chargeBoost * selfMul,
                                stagger, SoundPriority.IMPORTANT, null, 0));
                    }
                    appendInkTextureLayer(mix, plan, primaryInk, shaping, origin, chargeBoost * selfMul,
                            "word_ink_commit:" + event.session() + ":" + primaryInk.inkId());
                    if (isChannel(descriptor)) {
                        float channelPitch = clampPitch(primaryInk.loopPitch() * shaping.pitchMul());
                        loop = new LoopStart("channel_loop", origin, channelPitch, channelPitch, 0,
                                shaping.volumeMul() * primaryInk.volumeScale() * selfMul, shaping.maxDistance());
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
                            plan.add(phaseLayer(mix, "rain_pass", contact, primaryInk, shaping, pulsePitch, pulseVol, 0,
                                    SoundPriority.NORMAL, "word_pulse:" + event.session() + ":rain_pass", 2));
                        }
                    } else if (contains(descriptor, WordKey.WAVE)) {
                        plan.add(phaseLayer(mix, "wave_front", contact, primaryInk, shaping, pulsePitch, pulseVol, 0,
                                SoundPriority.NORMAL, "word_pulse:" + event.session() + ":wave_front", 2));
                    } else if (shaping.hasVortex()) {
                        // 旋场周期脉冲：轻量错峰旋转气流声
                        plan.add(wordLayer(mix, "orbit", contact, primaryInk, shaping, pulsePitch * 0.96f, pulseVol * 0.68f, 0,
                                SoundPriority.NORMAL, "word_pulse:" + event.session() + ":vortex", 3));
                    } else if (isChannel(descriptor)) {
                        float channelPitch = clampPitch(primaryInk.loopPitch() * shaping.pitchMul());
                        loop = new LoopStart("channel_loop", origin, channelPitch, channelPitch, 0,
                                shaping.volumeMul() * primaryInk.volumeScale() * selfMul, shaping.maxDistance());
                        plan.add(phaseLayer(mix, "channel_pulse", contact, primaryInk, shaping, pulsePitch, pulseVol * selfMul, 0,
                                SoundPriority.NORMAL, "word_pulse:" + event.session() + ":channel_pulse", 2));
                    }
                }
            }
            case HIT, APPLIED -> appendResultLayers(mix, plan, event, descriptor, shaping, contact, localCaster);
            case EROSION -> {
                // 服务端确认的持续侵蚀跳伤：克制的 AMBIENT 湿蚀轻响，不抢占关键战斗声部
                InkAcousticProfile erodeInk = primaryInk;
                if (descriptor != null && event.effectIndex() >= 0 && event.effectIndex() < descriptor.effects().size()) {
                    erodeInk = InkAcousticProfile.of(descriptor.effects().get(event.effectIndex()).ink());
                }
                float erodePitch = erodeInk.pitchBase() * shaping.pitchMul() * mix.erosionTickPitchMul();
                float erodeVol = mix.erosionTickVolumeScale() * rampVolumeFactor(shaping, event.amountRatio());
                String coalesce = "word_erosion:" + event.session() + ":" + event.targetId();
                plan.add(wordLayer(mix, "erode", contact, erodeInk, shaping, erodePitch, erodeVol, 0,
                        SoundPriority.AMBIENT, coalesce, 4));
            }
            case SOUND -> {
                if (sound == ReworkCastFx.Sound.HOLD_CHARGE) {
                    float startPitch = clampPitch(primaryInk.loopPitch() * shaping.pitchMul());
                    float targetPitch = clampPitch(startPitch * (1.0f + mix.loop().holdChargePitchRise()));
                    loop = new LoopStart(sound.cue(), origin, startPitch, targetPitch,
                            mix.loop().holdChargeRampTicks(),
                            shaping.volumeMul() * primaryInk.volumeScale() * selfMul, shaping.maxDistance());
                } else if (sound == ReworkCastFx.Sound.RESULT) {
                    appendResultLayers(mix, plan, event, descriptor, shaping, contact, localCaster);
                } else if (sound != null) {
                    SoundPriority prio = priorityForFeedbackSound(sound);
                    float fbPitch = primaryInk.pitchBase() * (sound == ReworkCastFx.Sound.CHAIN_HOP ? 1.06f : 1.0f);
                    plan.add(phaseLayer(mix, sound.cue(), contact, primaryInk, shaping, fbPitch, 1.0f, 0,
                            prio, "word_sound:" + event.session() + ":" + sound.cue(), 2));
                }
            }
            case RESISTED -> {
                boolean waveOccluded = event.reason() == ReworkCastFx.WAVE_OCCLUDED_REASON
                        && descriptor != null && contains(descriptor, WordKey.WAVE);
                String cue = waveOccluded ? "wave_occluded" : "resisted";
                plan.add(phaseLayer(mix, cue, contact, InkAcousticProfile.NEUTRAL, shaping, 1.0f, 1.0f, 0,
                        SoundPriority.CRITICAL, "word_resist:" + event.session() + ":" + cue, 2));
            }
            case FAIL -> {
                String failCue = WordSoundCatalog.forFailure(event.reason());
                plan.add(phaseLayer(mix, failCue, origin, InkAcousticProfile.NEUTRAL, AcousticShaping.NEUTRAL,
                        1.0f, 1.0f, 0, SoundPriority.CRITICAL, "word_fail:" + failCue, 3));
            }
            default -> { }
        }

        return new ComposedWordAudio(plan.build(), loop);
    }

    /** 编排护盾受击/破碎/自然消散事件。 */
    public static SoundCuePlan composeWard(WardVisualEvent event, Vec3 at) {
        WordAudioMixConfig.Snapshot mix = WordAudioMixConfig.current();
        return switch (event.kind()) {
            case HIT -> {
                boolean active = event.active();
                String cue = active ? "ward_absorb" : "ward_break";
                SoundPriority prio = active ? SoundPriority.IMPORTANT : SoundPriority.CRITICAL;
                yield SoundCuePlan.of(SoundLayer.builder(WordSoundCatalog.event(cue), at)
                        .volume(active ? mix.phaseBaseVolume() : mix.wordBaseVolume())
                        .pitch(active ? 1.02f : 0.94f)
                        .pitchJitter(0.03f)
                        .priority(prio)
                        .maxDistance(active ? mix.defaultMaxDistance() : Math.max(mix.defaultMaxDistance(), 32.0f))
                        .coalesce("ward:" + event.identity() + ":" + cue, 2)
                        .build());
            }
            case EXPIRED -> SoundCuePlan.of(SoundLayer.builder(WordSoundCatalog.event("ward_fade"), at)
                    .volume(mix.phaseBaseVolume())
                    .pitch(0.96f)
                    .pitchJitter(0.02f)
                    .priority(SoundPriority.NORMAL)
                    .maxDistance(mix.defaultMaxDistance())
                    .coalesce("ward:" + event.identity() + ":ward_fade", 4)
                    .build());
            default -> SoundCuePlan.empty();
        };
    }

    /** 汇总一个法术描述符中四源 + 全部形态/时序/修饰词对声学的塑形参数。 */
    public static AcousticShaping analyzeShaping(ReworkFxDescriptor descriptor) {
        WordAudioMixConfig.Snapshot mix = WordAudioMixConfig.current();
        if (descriptor == null) {
            return new AcousticShaping(1f, 1f, 0f, 1f, 0, mix.defaultMaxDistance(),
                    false, false, false, false, false, false,
                    false, false, false, false, false, false,
                    false, false, false, false);
        }
        WordAudioMixConfig.SourceRule sourceRule = mix.source(descriptor.source());
        float pitchMul = sourceRule.pitchMul();
        float volumeMul = sourceRule.volumeMul();
        float extraJitter = 0.0f;
        float jitterScale = sourceRule.jitterScale();
        int staggerDelta = sourceRule.staggerDelta();
        float distanceMul = 1.0f;
        boolean restrained = false;
        boolean hasReach = false;
        boolean hasRamp = false;
        boolean hasEcho = false;
        boolean hasBurst = false;
        boolean hasCharge = false;
        boolean multiCarrier = false;
        boolean hasBreach = false;
        boolean hasPierce = false;
        boolean hasFall = false;
        boolean hasRise = false;
        boolean hasVortex = false;
        boolean hasGuide = false;
        boolean hasArea = false;
        boolean hasDome = false;
        boolean hasLine = false;
        boolean hasWave = false;

        for (ReworkFxDescriptor.WordCue wc : descriptor.words()) {
            ReworkWordCatalog.Word word = ReworkWordCatalog.byId(wc.id());
            if (word == null || word.key() == null) continue;
            WordKey key = word.key();
            WordAudioMixConfig.ModifierRule rule = mix.modifier(key.name().toLowerCase(Locale.ROOT));
            pitchMul *= rule.pitchMul();
            volumeMul *= rule.volumeMul();
            extraJitter += rule.extraPitchJitter();
            jitterScale *= rule.jitterScale();
            staggerDelta += rule.staggerDelta();
            distanceMul *= rule.distanceMul();

            switch (key) {
                case RESTRAIN -> restrained = true;
                case REACH -> hasReach = true;
                case FORK, SCATTER, RAIN -> multiCarrier = true;
                case RAMP -> hasRamp = true;
                case ECHO -> hasEcho = true;
                case BURST -> hasBurst = true;
                case CHARGE -> hasCharge = true;
                case BREACH -> hasBreach = true;
                case PIERCE -> hasPierce = true;
                case FALL -> hasFall = true;
                case RISE -> hasRise = true;
                case VORTEX -> { hasVortex = true; hasArea = true; }
                case GUIDE -> hasGuide = true;
                case VOLUME, RING, CURTAIN, BLAST -> hasArea = true;
                case DOME -> { hasDome = true; hasArea = true; }
                case LINE -> { hasLine = true; hasArea = true; }
                case WAVE -> { hasWave = true; hasArea = true; }
                default -> { }
            }
        }
        pitchMul = Math.max(0.68f, Math.min(1.45f, pitchMul));
        volumeMul = Math.max(0.45f, Math.min(1.25f, volumeMul));
        jitterScale = Math.max(0.25f, Math.min(1.60f, jitterScale));

        float maxDistance = mix.defaultMaxDistance() * distanceMul;
        if (restrained && !hasReach) {
            maxDistance = Math.min(maxDistance, mix.restrainedMaxDistance());
        } else if (hasReach && !restrained) {
            maxDistance = Math.max(maxDistance, mix.reachMaxDistance());
        }
        maxDistance = Math.max(12.0f, Math.min(48.0f, maxDistance));

        return new AcousticShaping(pitchMul, volumeMul, extraJitter, jitterScale, staggerDelta, maxDistance,
                restrained, hasRamp, hasEcho, hasBurst, hasCharge, multiCarrier,
                hasBreach, hasPierce, hasFall, hasRise, hasVortex, hasGuide,
                hasArea, hasDome, hasLine, hasWave);
    }

    private static void appendResultLayers(WordAudioMixConfig.Snapshot mix, SoundCuePlan.Builder plan,
                                           ReworkCastFx event, ReworkFxDescriptor descriptor,
                                           AcousticShaping shaping, Vec3 at, boolean localCaster) {
        if (descriptor == null || event.effectIndex() < 0 || event.effectIndex() >= descriptor.effects().size()) return;
        ReworkFxDescriptor.Effect effect = descriptor.effects().get(event.effectIndex());
        String cue = WordSoundCatalog.forWordId(effect.word());
        if (cue == null) return;

        InkAcousticProfile ink = InkAcousticProfile.of(effect.ink());
        boolean secondary = event.effectIndex() > 0;
        boolean selfTarget = localCaster && event.targetId() == event.casterId();
        float volMul = (secondary ? mix.secondaryVolumeScale() : 1.0f)
                * rampVolumeFactor(shaping, event.amountRatio())
                * (selfTarget ? mix.selfCastVolumeScale() : 1.0f);
        float pitch = ink.pitchBase() * shaping.pitchMul() * rampPitchFactor(shaping, event.amountRatio());
        if (secondary) pitch *= mix.secondaryPitchMul();
        if (shaping.hasFall()) {
            pitch *= 0.88f;
            volMul *= 1.10f;
        } else if (shaping.hasRise()) {
            pitch *= 1.05f;
        } else if (shaping.hasDome()) {
            pitch *= 0.95f;
        }
        if (shaping.hasPierce() && event.phase() == ReworkCastFx.Phase.HIT) {
            pitch *= 1.0f + 0.04f * (event.revision() % 3);
        }
        int delay = secondary ? mix.secondaryDelayTicks() : 0;
        SoundPriority prio = secondary ? SoundPriority.NORMAL : SoundPriority.IMPORTANT;
        int coalesceWindow = shaping.hasPierce() ? 1 : (shaping.multiCarrier() ? 3 : 2);
        // 范围/多载体法术按 targetId 细化防抖键：同目标防刷屏，多目标放行交由 SoundBudgetPlanner 阶梯压限
        boolean perTargetKey = (shaping.multiCarrier() || shaping.hasArea()) && event.targetId() >= 0;
        String coalesceKey = perTargetKey
                ? "word_hit:" + event.session() + ":" + cue + ":" + event.targetId()
                : "word_hit:" + event.session() + ":" + cue;

        plan.add(wordLayer(mix, cue, at, ink, shaping, pitch, volMul, delay, prio, coalesceKey, coalesceWindow));

        if (!secondary) {
            // 可选 L2 墨质实录纹理层（在 word_mix.json 配置 texture_sound 且非敛/非多载荷时生效）
            appendInkTextureLayer(mix, plan, ink, shaping, at, volMul,
                    "word_ink_hit:" + event.session() + ":" + ink.inkId());

            // 含「破」词时，主命中后补一层高瞬态脆裂强调（AMBIENT 优先级，不抢占关键声部）
            if (shaping.hasBreach() && event.phase() == ReworkCastFx.Phase.HIT && mix.breachAccentVolume() > 0.01f) {
                plan.add(SoundLayer.builder(WordSoundCatalog.event("sever"), at)
                        .volume(mix.wordBaseVolume() * mix.breachAccentVolume() * shaping.volumeMul() * volMul)
                        .pitch(clampPitch(pitch * mix.breachAccentPitch()))
                        .pitchJitter(0.02f)
                        .volumeJitter(0.03f)
                        .delay(delay + 1)
                        .priority(SoundPriority.AMBIENT)
                        .maxDistance(shaping.maxDistance())
                        .coalesce("word_breach:" + event.session(), 2)
                        .build());
            }

            // 含「回」词时，给主效果补一层轻量延迟余韵，拉出回响层次
            if (shaping.hasEcho()) {
                plan.add(wordLayer(mix, cue, at, ink, shaping,
                        pitch * mix.echoPitchMul(), volMul * mix.echoVolumeScale(), delay + mix.echoDelayTicks(),
                        SoundPriority.AMBIENT, "word_echo:" + event.session() + ":" + cue, 4));
            }
        }
    }

    /** 杖尖自带墨属性的轻量起手音高偏移（±4% 以内；未知或预览杖尖返回 1.0）。 */
    private static float tipPitchFactor(ReworkFxDescriptor descriptor) {
        if (descriptor == null || descriptor.tip() == null || descriptor.tip().isEmpty()) return 1.0f;
        String tipInk = ReworkPartCatalog.tipInk(descriptor.tip());
        if (tipInk == null || tipInk.isEmpty()) return 1.0f;
        InkAcousticProfile profile = InkAcousticProfile.of(tipInk);
        return Math.max(0.96f, Math.min(1.04f, 1.0f + (profile.pitchBase() - 1.0f) * 0.20f));
    }

    private static void appendInkTextureLayer(WordAudioMixConfig.Snapshot mix, SoundCuePlan.Builder plan,
                                              InkAcousticProfile ink, AcousticShaping shaping,
                                              Vec3 at, float volMul, String coalesceKey) {
        if (shaping.restrained() || shaping.multiCarrier() || mix.inkTextureVolumeScale() <= 0.01f) return;
        String textureSound = mix.inkTextureSound(ink.inkId());
        if (textureSound == null || textureSound.isEmpty()) return;
        plan.add(SoundLayer.builder(textureSound, at)
                .volume(mix.wordBaseVolume() * mix.inkTextureVolumeScale() * ink.volumeScale() * shaping.volumeMul() * volMul)
                .pitch(1.0f)
                .pitchJitter(ink.pitchJitter() * 0.6f * shaping.jitterScale())
                .volumeJitter(0.03f)
                .delay(mix.inkTextureDelayTicks())
                .priority(SoundPriority.AMBIENT)
                .maxDistance(shaping.maxDistance())
                .coalesce(coalesceKey, 3)
                .build());
    }

    private static SoundLayer wordLayer(WordAudioMixConfig.Snapshot mix, String cue, Vec3 at,
                                        InkAcousticProfile ink, AcousticShaping shaping,
                                        float pitch, float volumeMul, int delayTicks, SoundPriority priority,
                                        String coalesceKey, int coalesceWindow) {
        float effectiveJitter = (ink.pitchJitter() + shaping.extraPitchJitter()) * shaping.jitterScale();
        return SoundLayer.builder(WordSoundCatalog.event(cue), at)
                .volume(mix.wordBaseVolume() * ink.volumeScale() * shaping.volumeMul() * volumeMul)
                .pitch(pitch)
                .pitchJitter(effectiveJitter)
                .volumeJitter(0.04f)
                .delay(delayTicks)
                .priority(priority)
                .maxDistance(shaping.maxDistance())
                .coalesce(coalesceKey, coalesceWindow)
                .build();
    }

    private static SoundLayer phaseLayer(WordAudioMixConfig.Snapshot mix, String cue, Vec3 at,
                                         InkAcousticProfile ink, AcousticShaping shaping,
                                         float pitch, float volumeMul, int delayTicks, SoundPriority priority,
                                         String coalesceKey, int coalesceWindow) {
        float effectiveJitter = (ink.pitchJitter() * 0.75f + shaping.extraPitchJitter()) * shaping.jitterScale();
        return SoundLayer.builder(WordSoundCatalog.event(cue), at)
                .volume(mix.phaseBaseVolume() * ink.volumeScale() * shaping.volumeMul() * volumeMul)
                .pitch(pitch)
                .pitchJitter(effectiveJitter)
                .volumeJitter(0.03f)
                .delay(delayTicks)
                .priority(priority)
                .maxDistance(shaping.maxDistance())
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
