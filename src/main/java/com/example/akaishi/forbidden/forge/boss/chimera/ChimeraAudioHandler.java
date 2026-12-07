package com.example.akaishi.forbidden.forge.boss.chimera;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import com.example.akaishi.forbidden.boss.chimera.ChimeraHead;
import com.example.akaishi.forbidden.boss.chimera.ChimeraSkillDirector.Action;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosMusicHandler;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosMusicTrack;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class ChimeraAudioHandler {
    private static final double MUSIC_RADIUS = 64D;
    private static final double FULL_RADIUS = 40D;
    private static final double CHANNEL_RADIUS = 28D;
    private static final int PHRASE_TICKS = 198;
    private static final int START_WINDOW_TICKS = 10;
    private static final Map<ChimeraEntity, DragonChannel> channels = new HashMap<>();
    private static ClientLevel level;
    private static ChimeraEntity bound;
    private static Vec3 defeatPosition;
    private static AgaitolosMusicTrack track;
    private static AgaitolosMusicTrack fading;
    private static int phraseTicks;
    private static int trackAge;

    private ChimeraAudioHandler() {
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        SoundManager sounds = minecraft.getSoundManager();
        if (level != minecraft.level || minecraft.player == null) {
            stopMusic(sounds);
            for (DragonChannel channel : channels.values()) sounds.stop(channel);
            channels.clear();
            level = minecraft.level;
        }
        LocalPlayer player = minecraft.player;
        if (player == null || level == null || minecraft.isPaused()) return;

        List<ChimeraEntity> nearby = level.getEntitiesOfClass(ChimeraEntity.class,
                player.getBoundingBox().inflate(MUSIC_RADIUS));
        updateChannels(sounds, player, nearby);
        if (AgaitolosMusicHandler.INSTANCE.isPlayingMusic()) {
            stopMusic(sounds);
            return;
        }
        updateMusic(minecraft, player, nearby);
    }

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        if ((track != null || fading != null) && event.getSound() != null
                && event.getSound().getSource() == SoundSource.MUSIC
                && !(event.getSound() instanceof AgaitolosMusicTrack)) {
            event.setSound(null);
        }
    }

    private static void updateChannels(SoundManager sounds, LocalPlayer player, List<ChimeraEntity> nearby) {
        channels.entrySet().removeIf(entry -> {
            ChimeraEntity boss = entry.getKey();
            DragonChannel channel = entry.getValue();
            if (!boss.isRemoved() && boss.dragonChannelStart() == channel.startedAt) return false;
            sounds.stop(channel);
            return true;
        });
        for (ChimeraEntity boss : nearby) {
            if (player.distanceToSqr(boss) > CHANNEL_RADIUS * CHANNEL_RADIUS || channels.containsKey(boss)) continue;
            long startedAt = boss.dragonChannelStart();
            if (!recentStart(startedAt)) continue;
            Action action = boss.getHeadAction(ChimeraHead.DRAGON);
            if (action == Action.DRAGON_BREATH || action == Action.DRAGON_BEAM) {
                DragonChannel channel = new DragonChannel(boss, action, startedAt);
                channels.put(boss, channel);
                sounds.play(channel);
            }
        }
    }

    private static void updateMusic(Minecraft minecraft, LocalPlayer player, List<ChimeraEntity> nearby) {
        SoundManager sounds = minecraft.getSoundManager();
        if (fading != null && (fading.isStopped() || !sounds.isActive(fading))) fading = null;
        if (track != null && ++trackAge > 40 && (track.isStopped() || !sounds.isActive(track))) track = null;
        if (defeatPosition != null) {
            float gain = distanceGain(player.distanceToSqr(defeatPosition));
            if (--phraseTicks > 0 && track != null && gain > 0F) {
                track.setGain(gain);
                return;
            }
            fadeTrack(sounds, 10);
            defeatPosition = null;
        }
        if (bound != null) {
            float gain = distanceGain(player.distanceToSqr(bound));
            if (gain > 0F && bound.isDeadOrDying()) {
                fadeTrack(sounds, 10);
                defeatPosition = bound.position();
                bound = null;
                phraseTicks = PHRASE_TICKS;
                start(minecraft, AkaishiForbiddenSounds.CHIMERA_MUSIC_DEFEAT.get(), false, gain);
                return;
            }
            if (gain == 0F || bound.isRemoved() || !bound.isAlive()) {
                fadeTrack(sounds, 30);
                bound = null;
            } else {
                if (phraseTicks > 0 && --phraseTicks == 0) fadeTrack(sounds, 12);
                if (track == null && phraseTicks == 0) {
                    start(minecraft, AkaishiForbiddenSounds.CHIMERA_MUSIC_BATTLE.get(), true, gain);
                }
                if (track != null) track.setGain(gain);
                return;
            }
        }

        double nearest = MUSIC_RADIUS * MUSIC_RADIUS;
        for (ChimeraEntity boss : nearby) {
            double distance = player.distanceToSqr(boss);
            if (boss.isAlive() && boss.audioEntranceStart() >= 0L && distance < nearest) {
                nearest = distance;
                bound = boss;
            }
        }
        if (bound == null) return;
        if (recentStart(bound.audioEntranceStart())) {
            phraseTicks = PHRASE_TICKS;
            start(minecraft, AkaishiForbiddenSounds.CHIMERA_MUSIC_ENTRANCE.get(), false, distanceGain(nearest));
        } else {
            phraseTicks = 0;
            start(minecraft, AkaishiForbiddenSounds.CHIMERA_MUSIC_BATTLE.get(), true, distanceGain(nearest));
        }
    }

    private static boolean recentStart(long startedAt) {
        long age = level.getGameTime() - startedAt;
        return startedAt >= 0L && age >= -2L && age <= START_WINDOW_TICKS;
    }

    private static float distanceGain(double squaredDistance) {
        double distance = Math.sqrt(squaredDistance);
        return (float) Math.max(0D, Math.min(1D, (MUSIC_RADIUS - distance) / (MUSIC_RADIUS - FULL_RADIUS)));
    }

    private static void start(Minecraft minecraft, SoundEvent event, boolean loop, float gain) {
        track = new AgaitolosMusicTrack(event, loop, 0.8F, loop ? 20 : 0, RandomSource.create().nextLong());
        trackAge = 0;
        track.setGain(gain);
        minecraft.getMusicManager().stopPlaying();
        minecraft.getSoundManager().play(track);
    }

    private static void fadeTrack(SoundManager sounds, int ticks) {
        if (track == null) return;
        if (fading != null) sounds.stop(fading);
        fading = track;
        track = null;
        fading.fadeOut(ticks);
    }

    private static void stopMusic(SoundManager sounds) {
        if (track != null) sounds.stop(track);
        if (fading != null) sounds.stop(fading);
        track = null;
        fading = null;
        bound = null;
        defeatPosition = null;
        phraseTicks = 0;
    }

    private static final class DragonChannel extends AbstractTickableSoundInstance {
        private final ChimeraEntity boss;
        private final long startedAt;

        private DragonChannel(ChimeraEntity boss, Action action, long startedAt) {
            super(action == Action.DRAGON_BEAM ? AkaishiForbiddenSounds.CHIMERA_SFX_DRAGON_BEAM.get()
                    : AkaishiForbiddenSounds.CHIMERA_SFX_DRAGON_BREATH.get(), SoundSource.HOSTILE, RandomSource.create());
            this.boss = boss;
            this.startedAt = startedAt;
            volume = 1.35F;
            updatePosition();
        }

        @Override
        public void tick() {
            if (boss.isRemoved() || boss.dragonChannelStart() != startedAt) {
                stop();
                return;
            }
            updatePosition();
        }

        private void updatePosition() {
            Vec3 position = boss.headPosition(ChimeraHead.DRAGON);
            x = position.x;
            y = position.y;
            z = position.z;
        }
    }
}
