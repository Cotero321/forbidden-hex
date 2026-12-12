package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.CinderFeatherCrowFood;
import com.example.akaishi.forbidden.nether.ecology.CinderFeatherCrowSpawns;
import com.example.akaishi.forbidden.nether.ecology.GraytailRockRatEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredHoglinEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;

public final class CinderFeatherCrowSpawnRegistration {
    private CinderFeatherCrowSpawnRegistration() { }

    public static void register(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.GRAY_CROW.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, CinderFeatherCrowSpawns::canSpawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(AkaishiForbiddenEntities.CINDER_FEATHER_CROW.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, CinderFeatherCrowSpawns::canSpawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    public static void recordAnimalDeath(LivingDeathEvent event) {
        var animal = event.getEntity();
        if (animal.level() instanceof ServerLevel level && (animal instanceof Animal
                || animal instanceof WitheredHoglinEntity || animal instanceof GraytailRockRatEntity)) {
            CinderFeatherCrowFood.record(level, animal.blockPosition());
        }
    }
}
