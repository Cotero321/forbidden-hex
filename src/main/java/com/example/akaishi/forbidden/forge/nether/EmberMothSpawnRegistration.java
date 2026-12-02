package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.EmberMothSpawns;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;

/** MOD bus only; the Architectury entity registry has already been initialized. */
public final class EmberMothSpawnRegistration {
    private EmberMothSpawnRegistration() { }

    public static void register(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.EMBER_MOTH.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, EmberMothSpawns::canSpawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }
}
