package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

final class AncientSpellLoopSound extends AbstractTickableSoundInstance {
    private static final int FADE_TICKS = 6;
    private static final long REFRESH_TIMEOUT = 24L;

    private final ClientLevel world;
    private long refreshed;
    private int fading;
    private float fadeVolume;

    AncientSpellLoopSound(ClientLevel world, String cue, int instance, Vec3 position) {
        super(AkaishiForbiddenSounds.spell(AncientSpellSoundCatalog.eventId(cue)), SoundSource.PLAYERS,
                RandomSource.create(instance));
        this.world = world;
        this.refreshed = world.getGameTime();
        this.looping = true;
        this.attenuation = Attenuation.LINEAR;
        this.volume = 0.28f * ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get().floatValue();
        setPosition(position);
    }

    void refresh(Vec3 position) {
        refreshed = world.getGameTime();
        setPosition(position);
        if (fading > 0) fading = 0;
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
        if (client.level != world || client.player == null || !ForbiddenVisualConfig.SPELL_SOUNDS.get()
                || client.player.distanceToSqr(x, y, z) > 28d * 28d
                || world.getGameTime() - refreshed > REFRESH_TIMEOUT) {
            fade();
        }
        if (fading > 0) {
            volume = fadeVolume * (--fading / (float) FADE_TICKS);
            if (fading == 0) stop();
        }
    }

    private void setPosition(Vec3 position) {
        x = position.x;
        y = position.y;
        z = position.z;
    }
}
