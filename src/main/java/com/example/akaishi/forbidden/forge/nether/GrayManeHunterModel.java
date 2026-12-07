package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.GrayManeHunterEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class GrayManeHunterModel extends GeoModel<GrayManeHunterEntity> {
    private static final ResourceLocation MODEL = resource("geo/entity/gray_mane_hunter.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/gray_mane_hunter.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/entity/gray_mane_hunter.animation.json");

    private static ResourceLocation resource(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(GrayManeHunterEntity hunter) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(GrayManeHunterEntity hunter) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(GrayManeHunterEntity hunter) {
        return ANIMATIONS;
    }

}
