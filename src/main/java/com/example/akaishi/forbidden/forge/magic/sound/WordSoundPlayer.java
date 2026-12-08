package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.visual.WardVisualEvent;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 词魔法音效的客户端播放：只把服务端已经结算并下发的阶段与护盾事件映射为 {@code spell.word.*}，
 * 不在客户端推断结果。全部经 {@link SpellSoundHandler} 播放，共用其配置开关、音量、28 格距离与声部预算。
 * <p>对应关系（2026-11-25）：CHARGE→起手；COMMIT→释放 + 投送词；HIT/APPLIED→该效果词（接触点）；
 * RESISTED→抵抗；FAIL→按新咒核下发的失败原因（{@link WordSoundCatalog#forFailure}：绑定失效→受阻、资源不足→no_resources、
 * 冷却变化→cooldown_denied、其余→散去）；PULSE 使用流脉冲、雨发射、涛首次波前的已结算消息。
 * SOUND 是服务端确认的离散状态通知，不创建视觉效果；预留但没有执行路径的 cue 不播放。
 * 蓄力与流循环由服务端通知刷新，终止通知先清理句柄，再检查是否补播声音。
 * 护盾受击→吸收，耗尽→破碎，自然到期→消散；CLEARED、BEGIN、STOP 不补播离散声音。
 */
public final class WordSoundPlayer {
    /** 超过这个 tick 数的迟到事件只补画面不补声音，避免重连或卡顿后一次放出一串旧声音。 */
    static final int MAX_LATE_TICKS = 4;
    private static final float WORD_VOLUME = 0.5f;
    private static final float PHASE_VOLUME = 0.4f;
    private static final String CHANNEL_LABEL = com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey.CHANNEL.label();

    private WordSoundPlayer() { }

    /** 由 {@code ReworkFxDirector.accept} 在去重与过期检查之后调用；descriptor 未知时只给阶段声。 */
    public static void cast(ReworkCastFx event, ReworkFxDescriptor descriptor, long now) {
        var sound = event.phase() == ReworkCastFx.Phase.SOUND ? ReworkCastFx.Sound.fromReason(event.reason()) : null;
        if (event.phase() == ReworkCastFx.Phase.STOP || event.phase() == ReworkCastFx.Phase.FAIL
                || event.phase() == ReworkCastFx.Phase.COMMIT && !channel(descriptor)
                || sound == ReworkCastFx.Sound.CHANNEL_STOP)
            SpellSoundHandler.INSTANCE.stopWordLoop(event.session());
        if (now - event.worldTick() > MAX_LATE_TICKS) return;
        Vec3 origin = event.a(), contact = event.b();
        switch (event.phase()) {
            case CHARGE -> phase("windup", origin);
            case COMMIT -> {
                phase("release", origin);
                if (descriptor != null) word(WordSoundCatalog.forLabel(descriptor.delivery()), origin);
                if (channel(descriptor)) SpellSoundHandler.INSTANCE.startWordLoop(event.session(), "channel_loop", origin);
            }
            case PULSE -> {
                if (descriptor != null) {
                    // 雨 has a second PULSE at landing (ratio=1); only the launched drop (ratio=0) gets rain_pass.
                    if (contains(descriptor, com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey.RAIN)) {
                        if (event.amountRatio() == 0) phase("rain_pass", contact);
                    } else if (contains(descriptor, com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey.WAVE)) {
                        phase("wave_front", contact);
                    } else if (channel(descriptor)) {
                        SpellSoundHandler.INSTANCE.startWordLoop(event.session(), "channel_loop", origin);
                        phase("channel_pulse", contact);
                    }
                }
            }
            case HIT, APPLIED -> {
                result(event, descriptor, contact);
            }
            case SOUND -> {
                if (sound == ReworkCastFx.Sound.HOLD_CHARGE)
                    SpellSoundHandler.INSTANCE.startWordLoop(event.session(), sound.cue(), origin);
                else if (sound == ReworkCastFx.Sound.RESULT) result(event, descriptor, contact);
                else if (sound != null) phase(sound.cue(), contact);
            }
            case RESISTED -> phase(event.reason() == ReworkCastFx.WAVE_OCCLUDED_REASON && descriptor != null
                    && contains(descriptor, com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey.WAVE)
                    ? "wave_occluded" : "resisted", contact);
            case FAIL -> phase(WordSoundCatalog.forFailure(event.reason()), origin);
            default -> { }
        }
    }

    private static boolean channel(ReworkFxDescriptor descriptor) {
        return descriptor != null && CHANNEL_LABEL.equals(descriptor.delivery());
    }

    private static boolean contains(ReworkFxDescriptor descriptor,
                                    com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey key) {
        return descriptor.words().stream().anyMatch(word -> word.id().equals(key.word().id()));
    }

    private static void result(ReworkCastFx event, ReworkFxDescriptor descriptor, Vec3 at) {
        if (descriptor != null && event.effectIndex() >= 0 && event.effectIndex() < descriptor.effects().size())
            word(WordSoundCatalog.forWordId(descriptor.effects().get(event.effectIndex()).word()), at);
    }

    /** 由 {@code ReworkWardVisuals.accept} 在修订号去重与归属检查之后调用。 */
    public static void ward(WardVisualEvent event, Entity owner, int lagTicks) {
        if (lagTicks > MAX_LATE_TICKS) return;
        Vec3 at = owner != null ? owner.position().add(0, owner.getBbHeight() * 0.5, 0) : event.center();
        switch (event.kind()) {
            case HIT -> {
                if (event.hitAgeTicks() + lagTicks > MAX_LATE_TICKS) return;
                phase(event.active() ? "ward_absorb" : "ward_break", at);
            }
            case EXPIRED -> phase("ward_fade", at);
            default -> { }
        }
    }

    private static void word(String cue, Vec3 at) {
        if (cue != null) SpellSoundHandler.INSTANCE.playWord(WordSoundCatalog.event(cue), at, WORD_VOLUME);
    }

    private static void phase(String cue, Vec3 at) {
        SpellSoundHandler.INSTANCE.playWord(WordSoundCatalog.event(cue), at, PHASE_VOLUME);
    }
}
