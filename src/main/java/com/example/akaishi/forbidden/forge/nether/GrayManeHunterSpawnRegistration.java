package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.GrayManeHunterEntity;
import com.example.akaishi.forbidden.nether.ecology.GrayManeHunterSpawns;
import com.example.akaishi.forbidden.nether.ecology.WitheredPigEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredSheepEntity;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

public final class GrayManeHunterSpawnRegistration {
    private GrayManeHunterSpawnRegistration() { }

    public static void register(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.GRAY_MANE_HUNTER.get(), SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, GrayManeHunterSpawns::canSpawn,
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    public static void protectHandledLivestock(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide() && event.getTarget() instanceof Animal animal
                && (animal instanceof WitheredPigEntity || animal instanceof WitheredSheepEntity)
                && (animal.isFood(event.getItemStack()) || event.getItemStack().is(Items.LEAD))) {
            animal.getPersistentData().putBoolean(GrayManeHunterEntity.KEPT_PREY, true);
        }
    }
}
