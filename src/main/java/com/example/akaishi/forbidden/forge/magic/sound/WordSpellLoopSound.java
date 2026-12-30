package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import com.example.akaishi.forbidden.sound.composer.SpatialAcoustics;
import com.example.akaishi.forbidden.sound.composer.WordAudioMixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** One budgeted word loop with smooth fade-in, optional charge pitch ramp, and authoritative refresh timeout. */
final class WordSpellLoopSound extends AbstractTickableSoundInstance {
    static final int FADE_TICKS = 6;
    static final long REFRESH_TIMEOUT = 24L;

    private final ClientLevel world;
    private final String cue;
    private final int fadeInTicks;
    private final int fadeOutTicks;
    private final long refreshTimeoutTicks;
    private final float baseGain;
    private float startPitch;
    private float targetPitch;
    private int rampTicks;
    private float volumeScale;
    private float maxDistance;
    private long refreshed;
    private int age;
    private int fading;
    private float fadeVolume;
    private float acousticVolume;
    private float acousticPitch;

    WordSpellLoopSound(ClientLevel world, String cue, UUID session, Vec3 at,
                       float pitch, float targetPitch, int rampTicks, float volumeScale, float maxDistance) {
        super(AkaishiForbiddenSounds.spell(WordSoundCatalog.event(cue)), SoundSource.PLAYERS,
                RandomSource.create(session.getMostSignificantBits() ^ session.getLeastSignificantBits()));
        WordAudioMixConfig.LoopSettings cfg = WordAudioMixConfig.current().loop();
        this.world = world;
        this.cue = cue;
        this.fadeInTicks = cfg.fadeInTicks();
        this.fadeOutTicks = Math.max(1, cfg.fadeOutTicks());
        this.refreshTimeoutTicks = cfg.refreshTimeoutTicks();
        this.baseGain = cfg.baseGain();
        this.looping = true;
        this.attenuation = Attenuation.LINEAR;
        this.startPitch = clampPitch(pitch);
        this.targetPitch = clampPitch(targetPitch);
        this.rampTicks = Math.max(0, rampTicks);
        SpatialAcoustics.Profile initialAcoustics = SpellSoundHandler.INSTANCE.acousticProfile();
        this.acousticVolume = SpatialAcoustics.loopVolumeGain(initialAcoustics);
        this.acousticPitch = SpatialAcoustics.loopPitchShift(initialAcoustics);
        this.pitch = clampPitch(this.startPitch * this.acousticPitch);
        this.volumeScale = Math.max(0.2f, Math.min(1.5f, volumeScale));
        this.maxDistance = Math.max(8f, Math.min(64f, maxDistance));
        this.volume = fadeInTicks > 0 ? Math.max(0.01f, gain() * 0.15f * this.acousticVolume) : gain() * this.acousticVolume;
        refresh(at, this.startPitch, this.targetPitch, this.rampTicks, this.volumeScale, this.maxDistance);
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    String cue() { return cue; }

    int fadeOutTicks() { return fadeOutTicks; }

    long refreshTimeoutTicks() { return refreshTimeoutTicks; }

    void refresh(Vec3 at, float pitch, float targetPitch, int rampTicks, float volumeScale, float maxDistance) {
        if (isStopped()) return;
        refreshed = world.getGameTime();
        x = at.x;
        y = at.y;
        z = at.z;
        this.startPitch = clampPitch(pitch);
        this.targetPitch = clampPitch(targetPitch);
        this.rampTicks = Math.max(0, rampTicks);
        this.volumeScale = Math.max(0.2f, Math.min(1.5f, volumeScale));
        this.maxDistance = Math.max(8f, Math.min(64f, maxDistance));
        fading = 0;
        updateEnvelope();
    }

    void fade() {
        if (fading == 0 && !isStopped()) {
            fading = fadeOutTicks;
            fadeVolume = volume;
        }
    }

    void halt() {
        volume = 0f;
        stop();
    }

    @Override
    public void tick() {
        var client = Minecraft.getInstance();
        var listener = client.getCameraEntity();
        if (client.level != world || client.player == null || !ForbiddenVisualConfig.SPELL_SOUNDS.get()
                || ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get() <= 0d) {
            halt();
            return;
        }
        double distLimitSq = (double) maxDistance * (double) maxDistance;
        if (listener == null || listener.position().distanceToSqr(x, y, z) > distLimitSq
                || world.getGameTime() - refreshed > refreshTimeoutTicks) fade();
        if (fading > 0) {
            volume = fadeVolume * (--fading / (float) fadeOutTicks);
            if (fading == 0) stop();
        } else {
            age++;
            updateEnvelope();
        }
    }

    private void updateEnvelope() {
        SpatialAcoustics.Profile profile = SpellSoundHandler.INSTANCE.acousticProfile();
        acousticVolume = SpatialAcoustics.smoothStep(
                acousticVolume, SpatialAcoustics.loopVolumeGain(profile), SpatialAcoustics.LOOP_SMOOTH_ALPHA);
        acousticPitch = SpatialAcoustics.smoothStep(
                acousticPitch, SpatialAcoustics.loopPitchShift(profile), SpatialAcoustics.LOOP_SMOOTH_ALPHA);
        float fadeInFactor = fadeInTicks <= 0 ? 1.0f : Math.min(1.0f, 0.15f + 0.85f * (age / (float) fadeInTicks));
        float duckGain = SpellSoundHandler.INSTANCE.ambientDuckGain();
        volume = gain() * fadeInFactor * (0.35f + 0.65f * duckGain) * acousticVolume;
        float basePitch;
        if (rampTicks > 0 && targetPitch != startPitch) {
            float progress = Math.min(1.0f, age / (float) rampTicks);
            basePitch = clampPitch(startPitch + (targetPitch - startPitch) * progress);
        } else {
            basePitch = startPitch;
        }
        pitch = clampPitch(basePitch * acousticPitch);
    }

    private float gain() {
        return baseGain * volumeScale * ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get().floatValue();
    }

    private static float clampPitch(float pitch) {
        return Math.max(0.5f, Math.min(2.0f, pitch));
    }
}
