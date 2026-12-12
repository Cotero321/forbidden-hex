package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.LavaWhale;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class LavaWhaleRenderer extends GeoEntityRenderer<LavaWhale> {
    public LavaWhaleRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        shadowRadius = 1.1f;
    }

    private static final class Model extends GeoModel<LavaWhale> {
        private static final ResourceLocation GEO = new ResourceLocation("forbidden_hex", "geo/entity/lava_whale.geo.json");
        private static final ResourceLocation SKIN = new ResourceLocation("forbidden_hex", "textures/entity/lava_whale.png");
        private static final ResourceLocation ANIM = new ResourceLocation("forbidden_hex", "animations/entity/lava_whale.animation.json");

        @Override public ResourceLocation getModelResource(LavaWhale whale) { return GEO; }
        @Override public ResourceLocation getTextureResource(LavaWhale whale) { return SKIN; }
        @Override public ResourceLocation getAnimationResource(LavaWhale whale) { return ANIM; }
    }
}
