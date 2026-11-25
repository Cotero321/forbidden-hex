package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastSessions;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.visual.WardVisualEvent;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 词魔法音效的客户端播放：只把服务端已经结算并下发的阶段与护盾事件映射为 {@code spell.word.*}，
 * 不在客户端推断结果。全部经 {@link SpellSoundHandler} 播放，共用其配置开关、音量、28 格距离与声部预算。
 * <p>对应关系（2026-11-25）：CHARGE→起手；COMMIT→释放 + 投送词；HIT/APPLIED→该效果词（接触点）；
 * RESISTED→抵抗；FAIL→绑定失效为受阻、其余为散去；PULSE 只在“流”时给引导脉冲（直接施法每次结算前都有 PULSE，
 * 其他投送若也播会与结果声重叠）。护盾：受击→吸收，受击且耗尽→只播破碎，自然到期→消散；建成由 APPLIED 的护词承担，
 * CLEARED 原因不明不发声。BEGIN、STOP 不发声。补充 21 条（资源不足、冷却变化等）待 R06 试听通过后再接。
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
        if (now - event.worldTick() > MAX_LATE_TICKS) return;
        Vec3 origin = event.a(), contact = event.b();
        switch (event.phase()) {
            case CHARGE -> phase("windup", origin);
            case COMMIT -> {
                phase("release", origin);
                if (descriptor != null) word(WordSoundCatalog.forLabel(descriptor.delivery()), origin);
            }
            case PULSE -> {
                if (descriptor != null && CHANNEL_LABEL.equals(descriptor.delivery())) phase("channel_pulse", contact);
            }
            case HIT, APPLIED -> {
                if (descriptor != null && event.effectIndex() >= 0 && event.effectIndex() < descriptor.effects().size())
                    word(WordSoundCatalog.forWordId(descriptor.effects().get(event.effectIndex()).word()), contact);
            }
            case RESISTED -> phase("resisted", contact);
            case FAIL -> phase(event.reason() == ReworkCastSessions.Stop.BINDING_INVALID.ordinal() ? "obstructed" : "cancel", origin);
            default -> { }
        }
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
