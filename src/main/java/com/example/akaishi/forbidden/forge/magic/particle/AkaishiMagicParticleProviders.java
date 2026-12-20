package com.example.akaishi.forbidden.forge.magic.particle;

import com.example.akaishi.forbidden.forge.client.visual.RitualClientFx;
import com.example.akaishi.forbidden.visual.api.particle.VisualParticles;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.example.akaishi.forbidden.visual.api.client.particle.GlowMoteParticle;
import com.example.akaishi.forbidden.visual.api.client.particle.MoteParticle;
import com.example.akaishi.forbidden.visual.api.client.particle.PhotonParticle;

/**
 * 粒子 provider 注册（<b>仅客户端</b>，视觉库所有）。
 *
 * <p>Forge 的 {@code RegisterParticleProvidersEvent} 与粒子 provider 都是客户端专有类，
 * 故本类带 {@code Dist.CLIENT} —— 专用服务端不会加载它，避免 NoClassDefFoundError。
 * 类型本身的注册在 common（{@link VisualParticles}），两侧各管各的那一半。
 *
 * <p>{@code spell_mote} 的形态由 {@code MoteOptions.variant} 在同一张贴图列表里选下标，
 * 运动参数由宿主装入的形态表提供；颜色由 {@code MoteOptions.rgb} 逐实例染色。
 */
@Mod.EventBusSubscriber(modid = com.example.akaishi.AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AkaishiMagicParticleProviders {

    private AkaishiMagicParticleProviders() {
    }

    @SubscribeEvent
    public static void onRegisterProviders(RegisterParticleProvidersEvent event) {
        com.example.akaishi.forbidden.visual.api.client.particle.ParticleGraphBatch.register();
        event.registerSpriteSet(com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.mote().get(), MoteParticle.Provider::new);
        event.registerSpriteSet(com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.photon().get(), PhotonParticle.Provider::new);
        event.registerSpriteSet(com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.glow().get(),
                sprites -> {
                    GlowMoteParticle.Provider provider = new GlowMoteParticle.Provider(sprites,
                            com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.GLOW_SPRITE_COUNT);
                    RitualClientFx.bindGlowProvider(provider);
                    return provider;
                });
    }
}
