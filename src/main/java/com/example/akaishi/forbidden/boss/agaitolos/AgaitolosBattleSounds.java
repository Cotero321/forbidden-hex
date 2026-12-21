package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.sound.composer.BossAudioComposer;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class AgaitolosBattleSounds {
    private AgaitolosBattleSounds() {
    }

    static void play(LivingEntity source, RegistrySupplier<SoundEvent> event) {
        play(source.level(), source.position().add(0D, 1D, 0D), event);
    }

    static void play(Level level, Vec3 position, RegistrySupplier<SoundEvent> event) {
        if (level instanceof ServerLevel server) {
            ModSoundRouter.broadcast(server, BossAudioComposer.compose(
                    event.get(), position, BossAudioComposer.DEFAULT_BOSS_VOLUME, 1.0F));
        }
    }
}
