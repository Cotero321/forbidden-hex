package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** One complete theme per encounter; phase changes never interrupt the user's music. */
public final class AgaitolosMusicHandler {
    public static final AgaitolosMusicHandler INSTANCE = new AgaitolosMusicHandler();
    private static final double MUSIC_RADIUS = 64D;
    private static final double FULL_RADIUS = 40D;
    private static final float MUSIC_VOLUME = 0.8F;
    private static final int START_GRACE_TICKS = 40;

    private static final class Playing {
        final AgaitolosMusicTrack track;
        int age;

        Playing(AgaitolosMusicTrack track) { this.track = track; }
    }

    private final List<Playing> playing = new ArrayList<>();
    private Playing lead;
    private AgaitolosEntity bound;

    private AgaitolosMusicHandler() {}

    public boolean isPlayingMusic() { return !playing.isEmpty(); }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            stopAll();
            return;
        }
        if (minecraft.isPaused()) return;
        prune(minecraft.getSoundManager());
        if (bound != null && !isAudible(player, bound)) {
            fadeOutAll(bound.isDeadOrDying() ? 10 : 30);
            bound = null;
            lead = null;
        }
        if (bound == null) bound = findNearest(player);
        if (bound == null) return;
        float gain = distanceGain(player, bound);
        if (lead == null) {
            AgaitolosMusicTrack track = new AgaitolosMusicTrack(AkaishiForbiddenSounds.AGAITOLOS_THEME.get(),
                    true, MUSIC_VOLUME, 20, player.getRandom().nextLong());
            track.setGain(gain);
            lead = new Playing(track);
            playing.add(lead);
            minecraft.getMusicManager().stopPlaying();
            minecraft.getSoundManager().play(track);
        }
        lead.track.setGain(gain);
    }

    /** Keep vanilla background music quiet while the theme or its fade is active. */
    @SubscribeEvent
    public void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound != null && !playing.isEmpty() && !(sound instanceof AgaitolosMusicTrack)
                && sound.getSource() == SoundSource.MUSIC) event.setSound(null);
    }

    private void prune(SoundManager sounds) {
        Iterator<Playing> it = playing.iterator();
        while (it.hasNext()) {
            Playing p = it.next();
            if (p.track.isStopped() || (++p.age > START_GRACE_TICKS && !sounds.isActive(p.track))) {
                if (p == lead) lead = null;
                it.remove();
            }
        }
    }

    private void fadeOutAll(int ticks) {
        for (Playing p : playing) p.track.fadeOut(ticks);
    }

    private void stopAll() {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        for (Playing p : playing) {
            p.track.fadeOut(0);
            sounds.stop(p.track);
        }
        playing.clear();
        lead = null;
        bound = null;
    }

    private static float distanceGain(LocalPlayer player, AgaitolosEntity boss) {
        double distance = Math.sqrt(player.distanceToSqr(boss));
        return (float) Math.max(0D, Math.min(1D, (MUSIC_RADIUS - distance) / (MUSIC_RADIUS - FULL_RADIUS)));
    }

    private static AgaitolosEntity findNearest(LocalPlayer player) {
        AgaitolosEntity nearest = null;
        double nearestSqr = MUSIC_RADIUS * MUSIC_RADIUS;
        for (AgaitolosEntity candidate : player.level().getEntitiesOfClass(AgaitolosEntity.class,
                player.getBoundingBox().inflate(MUSIC_RADIUS))) {
            if (!isAliveBoss(candidate)) continue;
            double distance = candidate.distanceToSqr(player);
            if (distance <= nearestSqr) {
                nearestSqr = distance;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private static boolean isAliveBoss(AgaitolosEntity boss) {
        return boss != null && !boss.isRemoved() && !boss.isDeadOrDying() && boss.isAlive()
                && !boss.isRestingAtThrone();
    }

    private static boolean isAudible(LocalPlayer player, AgaitolosEntity boss) {
        return isAliveBoss(boss) && boss.level() == player.level()
                && player.distanceToSqr(boss) <= MUSIC_RADIUS * MUSIC_RADIUS;
    }
}
