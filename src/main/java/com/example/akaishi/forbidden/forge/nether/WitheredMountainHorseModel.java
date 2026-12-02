package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.WitheredMountainHorseEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.core.animation.AnimationState;

final class WitheredMountainHorseModel extends GeoModel<WitheredMountainHorseEntity> {
    private static final ResourceLocation MODEL = new ResourceLocation(AkaishiMod.MOD_ID, "geo/entity/withered_mountain_horse.geo.json");
    private static final ResourceLocation TEXTURE = new ResourceLocation(AkaishiMod.MOD_ID, "textures/entity/withered_mountain_horse.png");
    private static final ResourceLocation ANIMATION = new ResourceLocation(AkaishiMod.MOD_ID, "animations/entity/withered_mountain_horse.animation.json");

    @Override public ResourceLocation getModelResource(WitheredMountainHorseEntity horse) { return MODEL; }
    @Override public ResourceLocation getTextureResource(WitheredMountainHorseEntity horse) { return TEXTURE; }
    @Override public ResourceLocation getAnimationResource(WitheredMountainHorseEntity horse) { return ANIMATION; }
    @Override public void setCustomAnimations(WitheredMountainHorseEntity horse, long instance, AnimationState<WitheredMountainHorseEntity> state) {
        super.setCustomAnimations(horse, instance, state);
        getBone("saddle").ifPresent(bone -> bone.setHidden(!horse.isSaddled()));
    }
}
