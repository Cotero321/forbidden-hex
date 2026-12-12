package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.Lightless;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class LightlessRenderer extends GeoEntityRenderer<Lightless> {
    public LightlessRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        shadowRadius = .8f;
    }

    private static final class Model extends GeoModel<Lightless> {
        private static final ResourceLocation GEO = new ResourceLocation("forbidden_hex", "geo/entity/lightless.geo.json");
        private static final ResourceLocation SKIN = new ResourceLocation("forbidden_hex", "textures/entity/lightless.png");
        private static final ResourceLocation ANIM = new ResourceLocation("forbidden_hex", "animations/entity/lightless.animation.json");

        @Override public ResourceLocation getModelResource(Lightless mob) { return GEO; }
        @Override public ResourceLocation getTextureResource(Lightless mob) { return SKIN; }
        @Override public ResourceLocation getAnimationResource(Lightless mob) { return ANIM; }
    }
}
