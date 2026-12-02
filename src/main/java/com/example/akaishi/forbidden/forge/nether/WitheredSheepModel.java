package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.WitheredSheepEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

final class WitheredSheepModel extends GeoModel<WitheredSheepEntity> {
    private static final ResourceLocation MODEL = new ResourceLocation(AkaishiMod.MOD_ID, "geo/entity/withered_sheep.geo.json");
    private static final ResourceLocation TEXTURE = new ResourceLocation(AkaishiMod.MOD_ID, "textures/entity/withered_sheep.png");
    private static final ResourceLocation ANIMATION = new ResourceLocation(AkaishiMod.MOD_ID, "animations/entity/withered_sheep.animation.json");

    @Override public ResourceLocation getModelResource(WitheredSheepEntity sheep) { return MODEL; }
    @Override public ResourceLocation getTextureResource(WitheredSheepEntity sheep) { return TEXTURE; }
    @Override public ResourceLocation getAnimationResource(WitheredSheepEntity sheep) { return ANIMATION; }
    @Override
    public void setCustomAnimations(WitheredSheepEntity sheep, long instanceId, AnimationState<WitheredSheepEntity> state) {
        super.setCustomAnimations(sheep, instanceId, state);
        getBone("wool").ifPresent(bone -> bone.setHidden(sheep.isShorn()));
        getBone("head_wool").ifPresent(bone -> bone.setHidden(sheep.isShorn()));
    }
}