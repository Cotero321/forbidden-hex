package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.WordSoundCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** One budgeted word loop, renewed only by authoritative charge/channel receipts. */
final class WordSpellLoopSound extends AbstractTickableSoundInstance {
    static final int FADE_TICKS = 6;
    static final long REFRESH_TIMEOUT = 24L;

    private final ClientLevel world;
    private final String cue;
    private long refreshed;
    private int fading;
    private float fadeVolume;

    WordSpellLoopSound(ClientLevel world, String cue, UUID session, Vec3 at) {
        super(AkaishiForbiddenSounds.spell(WordSoundCatalog.event(cue)), SoundSource.PLAYERS,
                RandomSource.create(session.getMostSignificantBits() ^ session.getLeastSignificantBits()));
        this.world = world;
        this.cue = cue;
        this.looping = true;
        this.attenuation = Attenuation.LINEAR;
        this.volume = gain();
        refresh(at);
    }

    String cue() { return cue; }

    void refresh(Vec3 at) {
        if (isStopped()) return;
        refreshed = world.getGameTime();
        x = at.x;
        y = at.y;
        z = at.z;
        fading = 0;
        volume = gain();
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
        var client = Minecraft.getInstance();
        var listener = client.getCameraEntity();
        if (client.level != world || client.player == null || !ForbiddenVisualConfig.SPELL_SOUNDS.get()
                || ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get() <= 0d) {
            halt();
            return;
        }
        if (listener == null || listener.position().distanceToSqr(x, y, z) > 28d * 28d
                || world.getGameTime() - refreshed > REFRESH_TIMEOUT) fade();
        if (fading > 0) {
            volume = fadeVolume * (--fading / (float) FADE_TICKS);
            if (fading == 0) stop();
        } else volume = gain();
    }

    private static float gain() {
        return 0.28f * ForbiddenVisualConfig.SPELL_SOUND_VOLUME.get().floatValue();
    }
}
