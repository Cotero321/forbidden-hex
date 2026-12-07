package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Vector3f;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = "forbidden_hex", value = net.minecraftforge.api.distmarker.Dist.CLIENT,
        bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
public final class SinkingWaterAppearance implements IClientFluidTypeExtensions {
    private static final ResourceLocation STILL = new ResourceLocation("minecraft", "block/water_still");
    private static final ResourceLocation FLOW = new ResourceLocation("minecraft", "block/water_flow");
    @Override public ResourceLocation getStillTexture() { return STILL; }
    @Override public ResourceLocation getFlowingTexture() { return FLOW; }
    private static final int TINT = 0xff548887;
    @Override public int getTintColor() { return TINT; }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void colors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, index) -> TINT,
                com.example.akaishi.forbidden.nether.survival.UpperWeatherContent.RAIN_CISTERN.get());
    }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            var translucent = net.minecraft.client.renderer.RenderType.translucent();
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(UpperFluidContent.SINKING_WATER.get(), translucent);
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(UpperFluidContent.FLOWING.get(), translucent);
        });
    }

    @Override public Vector3f modifyFogColor(Camera camera, float partial, ClientLevel level, int distance,
                                              float darken, Vector3f color) {
        return new Vector3f(0.085f, 0.19f, 0.20f);
    }

    @Override public void modifyFogRender(Camera camera, FogRenderer.FogMode mode, float distance,
                                         float partial, float near, float far, FogShape shape) {
        RenderSystem.setShaderFogStart(-2);
        RenderSystem.setShaderFogEnd(Math.min(16, distance));
    }
}
