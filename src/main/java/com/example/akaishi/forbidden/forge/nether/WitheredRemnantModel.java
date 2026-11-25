package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.WitheredRemnantEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class WitheredRemnantModel extends GeoModel<WitheredRemnantEntity> {
    private static final ResourceLocation MODEL = resource("geo/entity/withered_remnant.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/withered_remnant.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/entity/withered_remnant.animation.json");

    private static ResourceLocation resource(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(WitheredRemnantEntity resident) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(WitheredRemnantEntity resident) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(WitheredRemnantEntity resident) {
        return ANIMATIONS;
    }
}
