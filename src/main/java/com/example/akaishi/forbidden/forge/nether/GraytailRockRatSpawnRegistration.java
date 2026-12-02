package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.GraytailRockRatSpawns;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;

/** MOD bus only; the Architectury entity registry has already been initialized. */
public final class GraytailRockRatSpawnRegistration {
    private GraytailRockRatSpawnRegistration() { }

    public static void register(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.GRAYTAIL_ROCK_RAT.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, GraytailRockRatSpawns::canSpawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }
}
