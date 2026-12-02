package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredMountainHorseEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class WitheredMountainHorseRenderer extends GeoEntityRenderer<WitheredMountainHorseEntity> {
    public WitheredMountainHorseRenderer(EntityRendererProvider.Context context) {
        super(context, new WitheredMountainHorseModel());
        shadowRadius = 0.68F;
    }

    @Override public void preRender(PoseStack poses, WitheredMountainHorseEntity mob, BakedGeoModel model,
                                    MultiBufferSource buffers, VertexConsumer vertices, boolean reRender,
                                    float partialTick, int light, int overlay, float red, float green, float blue, float alpha) {
        withScale(mob.getScale());
        shadowRadius = 0.68F * mob.getScale();
        super.preRender(poses, mob, model, buffers, vertices, reRender, partialTick, light, overlay, red, green, blue, alpha);
    }
}
