package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.visual.WardVisualEvent;
import com.example.akaishi.forbidden.sound.composer.WordSpellAudioComposer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 词魔法音效的客户端播放入口：
 * 只把服务端已结算并下发的阶段与护盾事件交由 {@link WordSpellAudioComposer} 实时编排，
 * 再经 {@link SpellSoundHandler} 统一执行错峰调度、同源防抖与优先级声部预算。
 */
public final class WordSoundPlayer {
    /** 超过这个 tick 数的迟到事件只补画面不补声音，避免重连或卡顿后一次放出一串旧声音。 */
    static final int MAX_LATE_TICKS = 4;

    private WordSoundPlayer() { }

    /** 由 {@code ReworkFxDirector.accept} 在去重与过期检查之后调用；descriptor 未知时只给阶段声。 */
    public static void cast(ReworkCastFx event, ReworkFxDescriptor descriptor, long now) {
        var local = Minecraft.getInstance().player;
        boolean localCaster = local != null && local.getId() == event.casterId();
        WordSpellAudioComposer.ComposedWordAudio composed = WordSpellAudioComposer.composeCast(event, descriptor, localCaster);
        if (composed.loop() instanceof WordSpellAudioComposer.LoopStop) {
            SpellSoundHandler.INSTANCE.stopWordLoop(event.session());
        }
        if (now - event.worldTick() > MAX_LATE_TICKS) return;
        if (composed.loop() instanceof WordSpellAudioComposer.LoopStart start) {
            SpellSoundHandler.INSTANCE.startWordLoop(
                    event.session(), start.cue(), start.position(),
                    start.pitch(), start.targetPitch(), start.rampTicks(),
                    start.volumeScale(), start.maxDistance());
        }
        if (!composed.plan().isEmpty()) {
            SpellSoundHandler.INSTANCE.playPlan(composed.plan());
        }
    }

    /** 由 {@code ReworkWardVisuals.accept} 在修订号去重与归属检查之后调用。 */
    public static void ward(WardVisualEvent event, Entity owner, int lagTicks) {
        if (lagTicks > MAX_LATE_TICKS) return;
        if (event.kind() == WardVisualEvent.Kind.HIT && event.hitAgeTicks() + lagTicks > MAX_LATE_TICKS) return;
        Vec3 at = owner != null ? owner.position().add(0, owner.getBbHeight() * 0.5, 0) : event.center();
        var plan = WordSpellAudioComposer.composeWard(event, at);
        if (!plan.isEmpty()) SpellSoundHandler.INSTANCE.playPlan(plan);
    }
}
