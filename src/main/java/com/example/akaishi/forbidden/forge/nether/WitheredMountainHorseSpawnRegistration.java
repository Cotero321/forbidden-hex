package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.WitheredMountainHorseSpawns;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;

/** MOD bus only; the Architectury entity registry has already been initialized. */
public final class WitheredMountainHorseSpawnRegistration {
    private WitheredMountainHorseSpawnRegistration() { }

    public static void register(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.WITHERED_MOUNTAIN_HORSE.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, WitheredMountainHorseSpawns::canSpawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }
}
