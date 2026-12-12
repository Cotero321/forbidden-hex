package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.CrystalCrab;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class CrystalCrabRenderer extends GeoEntityRenderer<CrystalCrab> {
    public CrystalCrabRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        shadowRadius = .56f;
    }

    private static final class Model extends GeoModel<CrystalCrab> {
        private static final ResourceLocation GEO = new ResourceLocation("forbidden_hex", "geo/entity/crystal_crab.geo.json");
        private static final ResourceLocation SKIN = new ResourceLocation("forbidden_hex", "textures/entity/crystal_crab.png");
        private static final ResourceLocation ANIM = new ResourceLocation("forbidden_hex", "animations/entity/crystal_crab.animation.json");

        @Override public ResourceLocation getModelResource(CrystalCrab crab) { return GEO; }
        @Override public ResourceLocation getTextureResource(CrystalCrab crab) { return SKIN; }
        @Override public ResourceLocation getAnimationResource(CrystalCrab crab) { return ANIM; }

        @Override public void setCustomAnimations(CrystalCrab crab, long id, AnimationState<CrystalCrab> state) {
            super.setCustomAnimations(crab, id, state);
            int stage = crab.stage();
            getBone("bud1").ifPresent(b -> b.setHidden(stage < 1));
            getBone("bud2").ifPresent(b -> b.setHidden(stage < 1));
            getBone("bud3").ifPresent(b -> b.setHidden(stage < 2));
            getBone("bud4").ifPresent(b -> b.setHidden(stage < 2));
        }
    }
}
