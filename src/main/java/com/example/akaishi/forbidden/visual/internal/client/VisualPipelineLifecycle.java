package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Releases pipeline-owned GPU targets when the client leaves a world. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT)
public final class VisualPipelineLifecycle {
    private static net.minecraft.client.multiplayer.ClientLevel previous;

    private VisualPipelineLifecycle() { }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var level = Minecraft.getInstance().level;
        if (previous != null && previous != level) {
            VisualBloomProbe.stop();
            VisualPipeline.releaseTargets();
        }
        previous = level;
        if (!Minecraft.getInstance().isPaused()) VisualBloomProbe.tick();
    }

    @SubscribeEvent
    public static void shutdown(net.minecraftforge.event.GameShuttingDownEvent event) {
        previous = null;
        VisualPipeline.releaseTargets();
    }
}
