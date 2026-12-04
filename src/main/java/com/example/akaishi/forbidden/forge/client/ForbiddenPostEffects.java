package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.effect.UnnameableClientAmbience;
import com.ssakuracotero.umbralib.api.client.post.ClientPostEffects;
import com.example.akaishi.forbidden.sanity.ClientSanityVision;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import com.ssakuracotero.umbralib.api.client.VisualConfig;

/**
 * Forbidden Hex content registered on the visual library's post-effect manager.
 *
 * <p>Moved verbatim out of {@code ClientPostEffects}: same IDs, chains, priorities, thresholds, uniforms and
 * reset/update order (sanity first, then unnameable).
 */
public final class ForbiddenPostEffects {
    public static final ResourceLocation SANITY = new ResourceLocation(AkaishiMod.MOD_ID, "sanity_vision");
    public static final ResourceLocation UNNAMEABLE = new ResourceLocation(AkaishiMod.MOD_ID, "unnameable");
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
                10, 0.02f, () -> Math.max(ClientSanityVision.gray(), Math.max(ClientSanityVision.blood(), ClientSanityVision.mono())),
                Map.of(SANITY, (program, strength) -> {
                    float scale = VisualConfig.POST_STRENGTH.get().floatValue();
                    ClientPostEffects.scalar(program, "AkaishiGray", ClientSanityVision.gray() * scale);
                    ClientPostEffects.scalar(program, "AkaishiBlood", ClientSanityVision.blood() * scale);
                    ClientPostEffects.scalar(program, "AkaishiMono", ClientSanityVision.mono() * scale);
                })));
        posts.register(UNNAMEABLE, new ClientPostEffects.Definition(
                new ResourceLocation(AkaishiMod.MOD_ID, "shaders/post/unnameable.json"),
                100, 0.02f, UnnameableClientAmbience::peek,
                Map.of(UNNAMEABLE, (program, strength) -> ClientPostEffects.scalar(program, "AkaishiIntensity", strength))));
        posts.addSessionResetHook(() -> {
            ClientSanityVision.reset();
            UnnameableClientAmbience.reset();
            UnnameableClientExposure.reset();
        });
        posts.addTickHook(() -> {
            ClientSanityVision.update();
            UnnameableClientAmbience.update();
            UnnameableClientExposure.update();
        });
    }

    public static boolean sanityPostActive() {
        return ClientPostEffects.INSTANCE.isActive(SANITY);
    }
}
