package com.example.akaishi.forbidden.forge.nether;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.animal.Animal;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

class UpperWildlifeRenderer<T extends Animal & GeoEntity> extends GeoEntityRenderer<T> {
    private final float adultShadow;

    UpperWildlifeRenderer(EntityRendererProvider.Context context, GeoModel<T> model, float adultShadow) {
        super(context, model);
        this.adultShadow = adultShadow;
        shadowRadius = adultShadow;
    }

    @Override
    public void preRender(PoseStack pose, T animal, BakedGeoModel model, MultiBufferSource buffers,
                          VertexConsumer buffer, boolean reRender, float partialTick, int light,
                          int overlay, float red, float green, float blue, float alpha) {
        float scale = animal.getScale();
        withScale(scale);
        shadowRadius = adultShadow * scale;
        super.preRender(pose, animal, model, buffers, buffer, reRender, partialTick, light, overlay, red, green, blue, alpha);
    }
}
