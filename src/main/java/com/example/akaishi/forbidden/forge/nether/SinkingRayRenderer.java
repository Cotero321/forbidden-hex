package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.SinkingRay;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class SinkingRayRenderer extends GeoEntityRenderer<SinkingRay> {
    public SinkingRayRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        shadowRadius = .85f;
    }

    private static final class Model extends GeoModel<SinkingRay> {
        private static final ResourceLocation GEO = new ResourceLocation("forbidden_hex", "geo/entity/sinking_ray.geo.json");
        private static final ResourceLocation SKIN = new ResourceLocation("forbidden_hex", "textures/entity/sinking_ray.png");
        private static final ResourceLocation ANIM = new ResourceLocation("forbidden_hex", "animations/entity/sinking_ray.animation.json");

        @Override public ResourceLocation getModelResource(SinkingRay ray) { return GEO; }
        @Override public ResourceLocation getTextureResource(SinkingRay ray) { return SKIN; }
        @Override public ResourceLocation getAnimationResource(SinkingRay ray) { return ANIM; }
    }
}
