package com.example.akaishi.forbidden.boss.chimera;

import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class ChimeraSounds {
    private ChimeraSounds() {
    }

    static void play(Level level, Vec3 position, RegistrySupplier<SoundEvent> event) {
        if (level instanceof ServerLevel server) {
            server.playSound(null, position.x, position.y, position.z, event.get(), SoundSource.HOSTILE, 1.35F, 1.0F);
        }
    }
}
