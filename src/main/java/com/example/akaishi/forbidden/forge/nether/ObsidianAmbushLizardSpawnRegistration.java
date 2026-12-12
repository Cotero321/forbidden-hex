package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.ObsidianAmbushLizardEntity;
import com.example.akaishi.forbidden.nether.ecology.ObsidianAmbushLizardSpawns;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;

public final class ObsidianAmbushLizardSpawnRegistration {
    private ObsidianAmbushLizardSpawnRegistration() { }

    public static void register(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.SCORCH_LIZARD.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, com.example.akaishi.forbidden.nether.ecology.ScorchLizard::spawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(AkaishiForbiddenEntities.OBSIDIAN_AMBUSH_LIZARD.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ObsidianAmbushLizardSpawns::canSpawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }
}
