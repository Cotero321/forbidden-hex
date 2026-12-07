package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.AshBeetleEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class AshBeetleModel extends GeoModel<AshBeetleEntity> {
    private static final ResourceLocation MODEL = resource("geo/entity/ash_beetle.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/ash_beetle.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/entity/ash_beetle.animation.json");

    private static ResourceLocation resource(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(AshBeetleEntity beetle) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(AshBeetleEntity beetle) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(AshBeetleEntity beetle) {
        return ANIMATIONS;
    }

}
