package com.example.akaishi.forbidden.forge.wand;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.wand.WandSelectionService;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.world.entity.player.Player;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class WandSelectionLifecycle {
    private WandSelectionLifecycle() { }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        WandSelectionService.clear(event.getEntity());
    }

    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        WandSelectionService.clear(event.getEntity());
    }

    @SubscribeEvent public static void clone(PlayerEvent.Clone event) {
        WandSelectionService.clear(event.getOriginal());
        WandSelectionService.clear(event.getEntity());
    }

    @SubscribeEvent public static void death(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide && event.getEntity() instanceof Player player) {
            WandSelectionService.clear(player);
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) WandSelectionService.expire();
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        WandSelectionService.clearAll();
    }
}
