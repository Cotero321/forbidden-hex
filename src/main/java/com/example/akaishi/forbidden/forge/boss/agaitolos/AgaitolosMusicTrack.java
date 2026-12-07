package com.example.akaishi.forbidden.forge.boss.agaitolos;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * 「幽冥王冠」套曲中的一条音轨（仅客户端）。
 * <p>
 * 套曲为 48 kHz <b>立体声</b>：OpenAL 不对立体声源做空间定位与距离衰减，因此本类以
 * {@code relative = true} + {@link Attenuation#NONE} 作为非定位音乐播放，
 * 由 {@link AgaitolosMusicHandler} 逐 tick 写入距离增益，自行完成远近淡出。
 * <p>
 * 音量 = 基础音量 × 距离增益 × 淡入淡出系数；淡出到 0 即在本 tick 停止声道。
 * {@link #canStartSilent()} 为 true：玩家把"音乐"滑块调到 0 时仍会建立声道，调回后即可听到，
 * 不会因静音开播被声音引擎跳过。
 */
public final class AgaitolosMusicTrack extends AbstractTickableSoundInstance {

    private final float baseVolume;
    private float gain = 1.0F;
    private float fade;
    private int fadeInTicks;
    private int fadeOutTicks;
    private boolean fadingOut;

    public AgaitolosMusicTrack(SoundEvent event, boolean loop, float baseVolume, int fadeInTicks, long seed) {
        super(event, SoundSource.MUSIC, RandomSource.create(seed));
        this.looping = loop;
        this.delay = 0;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
        this.x = 0.0D;
        this.y = 0.0D;
        this.z = 0.0D;
        this.baseVolume = baseVolume;
        this.fadeInTicks = Math.max(0, fadeInTicks);
        this.fade = this.fadeInTicks == 0 ? 1.0F : 0.0F;
        applyVolume();
    }

    @Override
    public void tick() {
        if (fadingOut) {
            fade -= 1.0F / fadeOutTicks;
            if (fade <= 0.0F) {
                fade = 0.0F;
                stop();
                return;
            }
        } else if (fade < 1.0F) {
            fade = fadeInTicks == 0 ? 1.0F : Math.min(1.0F, fade + 1.0F / fadeInTicks);
        }
        applyVolume();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    /** 距离增益（0~1），由管理器逐 tick 写入 */
    public void setGain(float gain) {
        this.gain = Math.max(0.0F, Math.min(1.0F, gain));
    }

    /** 在给定 tick 数内淡出后停止；0 = 立即停止 */
    public void fadeOut(int ticks) {
        if (ticks <= 0) {
            fade = 0.0F;
            stop();
            return;
        }
        if (!fadingOut || ticks < fadeOutTicks) {
            fadingOut = true;
            fadeOutTicks = ticks;
        }
    }

    boolean isFadingOut() {
        return fadingOut;
    }

    private void applyVolume() {
        this.volume = baseVolume * gain * fade;
    }
}
