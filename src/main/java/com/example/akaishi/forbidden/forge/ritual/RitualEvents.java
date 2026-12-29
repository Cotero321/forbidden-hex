package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.ritual.RitualRuntime;
import com.example.akaishi.forbidden.ritual.RitualStructureTracker;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 仪式的 Forge 事件接缝。停服由 ForbiddenServerLifecycle 的 ritual.runtime 统一清理。 */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class RitualEvents {
    private RitualEvents() {
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
            RitualStructureTracker.tick(level);
            RitualRuntime.tickLevel(level);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            RitualStructureTracker.unload(level);
            RitualRuntime.unload(level);
        }
    }

    @SubscribeEvent
    public static void syncData(OnDatapackSyncEvent event) {
        RitualDiagramSync.send(event);
    }

    @SubscribeEvent
    public static void reloadListeners(net.minecraftforge.event.AddReloadListenerEvent event) {
        event.addListener(RitualDataReloadListener.INSTANCE);
    }

    @SubscribeEvent
    public static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var pos = event.getChunk().getPos();
            RitualStructureTracker.chunkLoaded(level, pos.x, pos.z);
        }
    }
}
