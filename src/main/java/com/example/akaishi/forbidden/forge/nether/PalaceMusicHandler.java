package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosMusicHandler;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosMusicTrack;
import com.example.akaishi.forbidden.nether.PalaceMusicSync;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 宫城配乐（仅客户端）：服务端判定玩家在宫城内时，循环播放《高岭之花v1》。
 *
 * <ul>
 *   <li>复用 {@link AgaitolosMusicTrack}：非定位立体声、MUSIC 通道、可静音起播；</li>
 *   <li>播放期间拦下原版/群系背景音乐（MUSIC 通道，唱片机不受影响）；</li>
 *   <li>离开宫城、离开下界或阿盖托洛丝战斗音乐开始时淡出，二者不叠播。</li>
 * </ul>
 */
public final class PalaceMusicHandler {

    public static final PalaceMusicHandler INSTANCE = new PalaceMusicHandler();

    private static final float MUSIC_VOLUME = 0.8F;
    private static final int FADE_IN_TICKS = 40;
    private static final int FADE_OUT_TICKS = 60;
    private static final int START_GRACE_TICKS = 40;

    private AgaitolosMusicTrack track;
    private boolean fading;
    private int age;

    private PalaceMusicHandler() {
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            stopNow(minecraft);
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        SoundManager sounds = minecraft.getSoundManager();
        if (track != null) {
            age++;
            if (track.isStopped() || (age > START_GRACE_TICKS && !sounds.isActive(track))) {
                track = null;
                fading = false;
            }
        }
        boolean want = PalaceMusicSync.clientInside()
                && minecraft.level.dimension() == EmberGate.EMBER
                && !AgaitolosMusicHandler.INSTANCE.isPlayingMusic();
        if (want && (track == null || fading)) {
            start(minecraft);
        } else if (!want && track != null && !fading) {
            track.fadeOut(FADE_OUT_TICKS);
            fading = true;
        }
    }

    /** 宫城曲在响时拦下其他背景音乐（阿盖托洛丝套曲同为 AgaitolosMusicTrack，不拦） */
    @SubscribeEvent
    public void onPlaySound(PlaySoundEvent event) {
        if (track == null || fading) {
            return;
        }
        SoundInstance sound = event.getSound();
        if (sound == null || sound == track || sound instanceof AgaitolosMusicTrack) {
            return;
        }
        if (sound.getSource() == SoundSource.MUSIC) {
            event.setSound(null);
        }
    }

    private void start(Minecraft minecraft) {
        // 正在淡出的旧音轨不再持有引用，淡到 0 后自行停止
        track = new AgaitolosMusicTrack(AkaishiForbiddenSounds.NETHER_MUSIC_PALACE.get(), true, MUSIC_VOLUME,
                FADE_IN_TICKS, minecraft.player.getRandom().nextLong());
        fading = false;
        age = 0;
        minecraft.getMusicManager().stopPlaying();
        minecraft.getSoundManager().play(track);
    }

    private void stopNow(Minecraft minecraft) {
        if (track != null) {
            track.fadeOut(0);
            minecraft.getSoundManager().stop(track);
            track = null;
        }
        fading = false;
    }
}
