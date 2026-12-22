package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.familiar.FamiliarModel;
import com.example.akaishi.forbidden.forge.familiar.FamiliarSoulAura;
import com.example.akaishi.forbidden.sound.composer.WordAudioMixConfig;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Host-content reload hooks split out of the visual library's ClientVisualResources. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForbiddenClientReloads {
    private static final Logger LOGGER = LoggerFactory.getLogger(ForbiddenClientReloads.class);

    private ForbiddenClientReloads() { }

    @SubscribeEvent
    public static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> FamiliarModel.onResourceReload());
        event.registerReloadListener((ResourceManagerReloadListener) manager -> FamiliarSoulAura.clear());
        event.registerReloadListener((ResourceManagerReloadListener) ForbiddenClientReloads::reloadWordAudioMix);
        event.registerReloadListener(com.example.akaishi.forbidden.forge.magic.visual.SpellRuneAtlas.listener());
    }

    private static void reloadWordAudioMix(ResourceManager manager) {
        var resource = manager.getResource(WordAudioMixConfig.RESOURCE_ID);
        if (resource.isEmpty()) {
            WordAudioMixConfig.resetToDefaults();
            return;
        }
        try (var stream = resource.get().open()) {
            String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            var result = WordAudioMixConfig.reloadFromJson(json);
            if (!result.ok()) {
                LOGGER.warn("Word audio mix reload failed ({}), using defaults", result.error());
            }
        } catch (IOException ex) {
            LOGGER.warn("Failed reading {}: {}", WordAudioMixConfig.RESOURCE_ID, ex.getMessage());
            WordAudioMixConfig.resetToDefaults();
        }
    }
}
