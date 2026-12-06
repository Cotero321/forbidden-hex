package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.familiar.FamiliarModel;
import com.example.akaishi.forbidden.forge.familiar.FamiliarSoulAura;
import com.example.akaishi.forbidden.menu.AkaishiCodexScreen;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Host-content reload hooks split out of the visual library's ClientVisualResources. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForbiddenClientReloads {
    private ForbiddenClientReloads() { }

    @SubscribeEvent
    public static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> AkaishiCodexScreen.onResourceReload());
        event.registerReloadListener((ResourceManagerReloadListener) manager -> FamiliarModel.onResourceReload());
        event.registerReloadListener((ResourceManagerReloadListener) manager -> FamiliarSoulAura.clear());
    }
}
