package com.example.akaishi.forbidden.forge.projection;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge seams of the projection system: datapack loading, client sync and the operator command. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class ProjectionForgeEvents {
    private ProjectionForgeEvents() {
    }

    @SubscribeEvent
    public static void reloadListeners(AddReloadListenerEvent event) {
        event.addListener(ProjectionDataLoader.INSTANCE);
    }

    @SubscribeEvent
    public static void syncData(OnDatapackSyncEvent event) {
        ProjectionNetwork.sendData(event);
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        ProjectionCommand.register(event.getDispatcher(), event.getBuildContext());
    }
}
