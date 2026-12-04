package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.ObsidianAmbushLizardEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class ObsidianAmbushLizardModel extends GeoModel<ObsidianAmbushLizardEntity> {
    private static final ResourceLocation MODEL = resource("geo/entity/obsidian_ambush_lizard.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/obsidian_ambush_lizard.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/entity/obsidian_ambush_lizard.animation.json");

    private static ResourceLocation resource(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(ObsidianAmbushLizardEntity lizard) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(ObsidianAmbushLizardEntity lizard) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(ObsidianAmbushLizardEntity lizard) {
        return ANIMATIONS;
    }

}
