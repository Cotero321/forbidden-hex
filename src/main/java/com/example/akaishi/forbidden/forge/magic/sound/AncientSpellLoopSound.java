package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import com.example.akaishi.forbidden.sound.composer.SpatialAcoustics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

final class AncientSpellLoopSound extends AbstractTickableSoundInstance {
    static final int FADE_IN_TICKS = 4;
    static final int FADE_TICKS = 6;
    static final long REFRESH_TIMEOUT = 24L;
    private static final float BASE_GAIN = 0.28f;

    private final ClientLevel world;
    private long refreshed;
    private int age;
    private int fading;
    private float fadeVolume;
    private float acousticVolume;
    private float acousticPitch;

    AncientSpellLoopSound(ClientLevel world, String cue, int instance, Vec3 position) {
        super(AkaishiForbiddenSounds.spell(AncientSpellSoundCatalog.eventId(cue)), SoundSource.PLAYERS,
                RandomSource.create(instance));
        this.world = world;
        this.refreshed = world.getGameTime();
        this.looping = true;
        this.attenuation = Attenuation.LINEAR;
        SpatialAcoustics.Profile initialAcoustics = SpellSoundHandler.INSTANCE.acousticProfile();
        this.acousticVolume = SpatialAcoustics.loopVolumeGain(initialAcoustics);
        this.acousticPitch = SpatialAcoustics.loopPitchShift(initialAcoustics);
        this.pitch = clampPitch(this.acousticPitch);
        this.volume = Math.max(0.01f, baseGain() * 0.15f * this.acousticVolume);
        setPosition(position);
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    void refresh(Vec3 position) {
        if (isStopped()) return;
        refreshed = world.getGameTime();
        setPosition(position);
        if (fading > 0) fading = 0;
        updateEnvelope();
    }

    void fade() {
        if (fading == 0 && !isStopped()) {
            fading = FADE_TICKS;
            fadeVolume = volume;
        }
    }

    void halt() {
        volume = 0f;
        stop();
    }

    @Override
    public void tick() {
        Minecraft client = Minecraft.getInstance();
        var listener = client.getCameraEntity();
        if (client.level != world || client.player == null || !ForbiddenVisualConfig.SPELL_SOUNDS.get()
                || ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get() <= 0d) {
            halt();
            return;
        }
        if (listener == null || listener.position().distanceToSqr(x, y, z) > 28d * 28d
                || world.getGameTime() - refreshed > REFRESH_TIMEOUT) {
            fade();
        }
        if (fading > 0) {
            volume = fadeVolume * (--fading / (float) FADE_TICKS);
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
        float fadeInFactor = Math.min(1.0f, 0.15f + 0.85f * (age / (float) FADE_IN_TICKS));
        float duckGain = SpellSoundHandler.INSTANCE.ambientDuckGain();
        volume = baseGain() * fadeInFactor * (0.35f + 0.65f * duckGain) * acousticVolume;
        pitch = clampPitch(acousticPitch);
    }

    private static float clampPitch(float pitch) {
        return Math.max(0.5f, Math.min(2.0f, pitch));
    }

    private static float baseGain() {
        return BASE_GAIN * ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get().floatValue();
    }

    private void setPosition(Vec3 position) {
        x = position.x;
        y = position.y;
        z = position.z;
    }
}
