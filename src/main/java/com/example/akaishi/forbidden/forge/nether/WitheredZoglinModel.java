package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.WitheredZoglinEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

final class WitheredZoglinModel extends GeoModel<WitheredZoglinEntity> {
    private static final ResourceLocation MODEL = new ResourceLocation(AkaishiMod.MOD_ID, "geo/entity/withered_zoglin.geo.json");
    private static final ResourceLocation TEXTURE = new ResourceLocation(AkaishiMod.MOD_ID, "textures/entity/withered_zoglin.png");
    private static final ResourceLocation ANIMATION = new ResourceLocation(AkaishiMod.MOD_ID, "animations/entity/withered_zoglin.animation.json");

    @Override public ResourceLocation getModelResource(WitheredZoglinEntity hoglin) { return MODEL; }
    @Override public ResourceLocation getTextureResource(WitheredZoglinEntity hoglin) { return TEXTURE; }
    @Override public ResourceLocation getAnimationResource(WitheredZoglinEntity hoglin) { return ANIMATION; }
}
