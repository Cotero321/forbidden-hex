package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.client.post.ClientPostEffects;
import com.example.akaishi.forbidden.visual.api.client.post.GravitySceneLensRenderer;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.art.VectorArtAssets;
import com.example.akaishi.forbidden.visual.api.client.text.VectorFonts;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;

/** Library-owned client wiring: resource reload hooks and the post-effect manager. Internal: not API. */
@Mod.EventBusSubscriber(modid = VisualLibrary.NAMESPACE, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientVisualResources {
    private ClientVisualResources() { }

    @SubscribeEvent
    public static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(VisualMaterials.INSTANCE);
        event.registerReloadListener(VectorFonts.INSTANCE);
        event.registerReloadListener(VectorArtAssets.INSTANCE);
        event.registerReloadListener(new VisualEffectAssetReloadListener());
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            ClientPostEffects.INSTANCE.onResourceReload();
            ClientShaderCompatibility.onResourceReload();
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline.onResourceReload();
            GravitySceneLensRenderer.onResourceReload();
            WorldFrameCost.release();
            com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget.resetWorldCost();
            ItemSurfaceDispatcher.reload();
            PostCompositeDispatcher.reset();
        });
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        MinecraftForge.EVENT_BUS.register(ClientPostEffects.INSTANCE);
        event.enqueueWork(() -> {
            SurfaceLayerDispatcher.initialize();
            VisualEffectRuntime.registerWorld();
            if (!net.minecraftforge.fml.loading.FMLEnvironment.production) VisualBloomProbe.register();
        });
    }

    @SubscribeEvent
    public static void registerPipelineShaders(RegisterShadersEvent event) {
        VisualPipelineShaders.register(event);
        if (!net.minecraftforge.fml.loading.FMLEnvironment.production) VisualBloomProbe.registerShaders(event);
    }
}
