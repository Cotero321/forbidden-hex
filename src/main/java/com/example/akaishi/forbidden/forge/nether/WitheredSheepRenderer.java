package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredSheepEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class WitheredSheepRenderer extends GeoEntityRenderer<WitheredSheepEntity> {
    public WitheredSheepRenderer(EntityRendererProvider.Context context) {
        super(context, new WitheredSheepModel());
        shadowRadius = 0.44F;
    }

    @Override
    public void preRender(PoseStack pose, WitheredSheepEntity sheep, BakedGeoModel model,
                          MultiBufferSource buffers, VertexConsumer buffer, boolean reRender,
                          float partialTick, int light, int overlay, float red, float green,
                          float blue, float alpha) {
        float scale = sheep.isBaby() ? 0.5F : 1.0F;
        withScale(scale);
        shadowRadius = 0.44F * scale;
        // GeckoLib applies this scale only on the main pass, avoiding double scaling in layers.
        super.preRender(pose, sheep, model, buffers, buffer, reRender, partialTick,
                light, overlay, red, green, blue, alpha);
    }
}
