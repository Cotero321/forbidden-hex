package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredZombifiedPiglinEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class WitheredZombifiedPiglinRenderer extends GeoEntityRenderer<WitheredZombifiedPiglinEntity> {
    public WitheredZombifiedPiglinRenderer(EntityRendererProvider.Context context) {
        super(context, new WitheredZombifiedPiglinModel());
        shadowRadius = 0.43F;
    }

    @Override public void preRender(PoseStack poses, WitheredZombifiedPiglinEntity mob, BakedGeoModel model,
                                    MultiBufferSource buffers, VertexConsumer vertices, boolean reRender,
                                    float partialTick, int light, int overlay, float red, float green, float blue, float alpha) {
        withScale(mob.getScale());
        shadowRadius = 0.43F * mob.getScale();
        super.preRender(poses, mob, model, buffers, vertices, reRender, partialTick, light, overlay, red, green, blue, alpha);
    }
}
