package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.effect.UnnameableClientAmbience;
import com.example.akaishi.forbidden.sanity.ClientSanityData;
import com.example.akaishi.forbidden.sanity.ClientSanityVision;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.post.ClientPostEffects;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;

import java.util.Map;

/**
 * Forbidden Hex content registered on the visual library's post-effect manager.
 *
 * <p>Sanity vision uses the normal post chain or the final shader-pack image. The modern
 * Unnameable atmosphere draws its brief edge anomaly before the HUD.
 */
public final class ForbiddenPostEffects {
    public static final ResourceLocation SANITY = new ResourceLocation(AkaishiMod.MOD_ID, "sanity_vision");
    public static final ResourceLocation UNNAMEABLE = new ResourceLocation(AkaishiMod.MOD_ID, "unnameable");
    static final float MIN_STRENGTH = 0.02f;
    private static boolean registered;

    private ForbiddenPostEffects() { }

    /** Client thread, during client setup, before the manager is subscribed to the event bus. */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientPostEffects posts = ClientPostEffects.INSTANCE;
        posts.register(SANITY, new ClientPostEffects.Definition(
                new ResourceLocation(AkaishiMod.MOD_ID, "shaders/post/sanity_vision.json"),
                10, MIN_STRENGTH, ForbiddenPostEffects::sanityStrength,
                Map.of(SANITY, (program, strength) -> writeSanityUniforms(program))));
        if (UnnameableAtmosphere.LEGACY) {
            posts.register(UNNAMEABLE, new ClientPostEffects.Definition(
                    new ResourceLocation(AkaishiMod.MOD_ID, "shaders/post/unnameable.json"),
                    100, 0.02f, UnnameableClientAmbience::peek,
                    Map.of(UNNAMEABLE, (program, strength) -> ClientPostEffects.scalar(program, "AkaishiIntensity", strength))));
        } else {
            PostComposite.register(SANITY, SanityPostComposite.INSTANCE);
            MinecraftForge.EVENT_BUS.addListener(SanityPostComposite.INSTANCE::beginFrame);
            MinecraftForge.EVENT_BUS.register(UnnameableAtmosphere.INSTANCE);
            Minecraft.getInstance().getSoundManager().addListener(UnnameableFootsteps::observe);
        }
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientSanityData.reset());
        posts.addSessionResetHook(() -> {
            ClientSanityVision.reset();
            UnnameableClientExposure.reset();
            if (UnnameableAtmosphere.LEGACY) {
                UnnameableClientAmbience.reset();
            } else {
                SanityPostComposite.INSTANCE.release();
                UnnameableAtmosphere.INSTANCE.reset();
            }
        });
        posts.addTickHook(() -> {
            ClientSanityVision.update();
            UnnameableClientExposure.update();
            if (UnnameableAtmosphere.LEGACY) {
                UnnameableClientAmbience.update();
            } else {
                UnnameableAtmosphere.INSTANCE.tick();
            }
        });
    }

    static float sanityStrength() {
        return Math.max(ClientSanityVision.gray(), Math.max(ClientSanityVision.blood(), ClientSanityVision.mono()));
    }

    static void writeSanityUniforms(EffectInstance program) {
        float scale = (float) VisualLibrary.settings().postStrength();
        ClientPostEffects.scalar(program, "AkaishiGray", ClientSanityVision.gray() * scale);
        ClientPostEffects.scalar(program, "AkaishiBlood", ClientSanityVision.blood() * scale);
        ClientPostEffects.scalar(program, "AkaishiMono", ClientSanityVision.mono() * scale);
    }

    public static boolean sanityPostActive() {
        return ClientPostEffects.INSTANCE.isActive(SANITY)
                || (!UnnameableAtmosphere.LEGACY && SanityPostComposite.INSTANCE.rendered());
    }
}
