package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.WitheredPigSpawns;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;

/** MOD bus only; the Architectury entity registry has already been initialized. */
public final class WitheredPigSpawnRegistration {
    private WitheredPigSpawnRegistration() { }

    public static void register(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.WITHERED_PIG.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, WitheredPigSpawns::canSpawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }
}
