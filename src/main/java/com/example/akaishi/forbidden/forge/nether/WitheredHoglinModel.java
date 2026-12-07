package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.WitheredHoglinEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

final class WitheredHoglinModel extends GeoModel<WitheredHoglinEntity> {
    private static final ResourceLocation MODEL = new ResourceLocation(AkaishiMod.MOD_ID, "geo/entity/withered_hoglin.geo.json");
    private static final ResourceLocation TEXTURE = new ResourceLocation(AkaishiMod.MOD_ID, "textures/entity/withered_hoglin.png");
    private static final ResourceLocation ANIMATION = new ResourceLocation(AkaishiMod.MOD_ID, "animations/entity/withered_hoglin.animation.json");

    @Override public ResourceLocation getModelResource(WitheredHoglinEntity hoglin) { return MODEL; }
    @Override public ResourceLocation getTextureResource(WitheredHoglinEntity hoglin) { return TEXTURE; }
    @Override public ResourceLocation getAnimationResource(WitheredHoglinEntity hoglin) { return ANIMATION; }
}
