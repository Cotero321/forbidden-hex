package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.LostTowner;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class LostTownerRenderer extends GeoEntityRenderer<LostTowner> {
    public LostTownerRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        shadowRadius = .32f;
    }

    private static final class Model extends GeoModel<LostTowner> {
        private static final ResourceLocation GEO = new ResourceLocation("forbidden_hex", "geo/entity/lost_towner.geo.json");
        private static final ResourceLocation SKIN = new ResourceLocation("forbidden_hex", "textures/entity/lost_towner.png");
        private static final ResourceLocation ANIM = new ResourceLocation("forbidden_hex", "animations/entity/lost_towner.animation.json");

        @Override public ResourceLocation getModelResource(LostTowner towner) { return GEO; }
        @Override public ResourceLocation getTextureResource(LostTowner towner) { return SKIN; }
        @Override public ResourceLocation getAnimationResource(LostTowner towner) { return ANIM; }
    }
}
