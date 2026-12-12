package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.CinderFeatherCrowEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class CinderFeatherCrowModel extends GeoModel<CinderFeatherCrowEntity> {
    private static final ResourceLocation MODEL = resource("geo/entity/cinder_feather_crow.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/cinder_feather_crow.png");
    private static final ResourceLocation GRAY = resource("textures/entity/gray_crow.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/entity/cinder_feather_crow.animation.json");

    private static ResourceLocation resource(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(CinderFeatherCrowEntity crow) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(CinderFeatherCrowEntity crow) {
        return crow.gray() ? GRAY : TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(CinderFeatherCrowEntity crow) {
        return ANIMATIONS;
    }

}
