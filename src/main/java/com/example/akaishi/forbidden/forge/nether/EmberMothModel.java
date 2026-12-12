package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.EmberMothEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class EmberMothModel extends GeoModel<EmberMothEntity> {
    private static final ResourceLocation MODEL = resource("geo/entity/ember_moth.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/ember_moth.png");
    private static final ResourceLocation STAR = resource("textures/entity/ash_star_moth.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/entity/ember_moth.animation.json");

    private static ResourceLocation resource(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(EmberMothEntity moth) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(EmberMothEntity moth) {
        return moth.isStarMoth() ? STAR : TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(EmberMothEntity moth) {
        return ANIMATIONS;
    }

}
