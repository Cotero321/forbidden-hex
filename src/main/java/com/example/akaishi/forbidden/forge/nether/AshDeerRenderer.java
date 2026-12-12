package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.AshDeer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

public final class AshDeerRenderer extends UpperWildlifeRenderer<AshDeer> {
    public AshDeerRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), .48f);
    }

    private static final class Model extends GeoModel<AshDeer> {
        private static final ResourceLocation GEO = new ResourceLocation("forbidden_hex", "geo/entity/ash_deer.geo.json");
        private static final ResourceLocation SKIN = new ResourceLocation("forbidden_hex", "textures/entity/ash_deer.png");
        private static final ResourceLocation ANIM = new ResourceLocation("forbidden_hex", "animations/entity/ash_deer.animation.json");

        @Override public ResourceLocation getModelResource(AshDeer deer) { return GEO; }
        @Override public ResourceLocation getTextureResource(AshDeer deer) { return SKIN; }
        @Override public ResourceLocation getAnimationResource(AshDeer deer) { return ANIM; }

        @Override public void setCustomAnimations(AshDeer deer, long id, AnimationState<AshDeer> state) {
            super.setCustomAnimations(deer, id, state);
            getBone("antlers").ifPresent(b -> b.setHidden(deer.isBaby()));
        }
    }
}
