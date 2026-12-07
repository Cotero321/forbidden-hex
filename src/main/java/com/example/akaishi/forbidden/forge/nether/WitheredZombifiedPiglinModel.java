package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.WitheredZombifiedPiglinEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

final class WitheredZombifiedPiglinModel extends GeoModel<WitheredZombifiedPiglinEntity> {
    private static final ResourceLocation MODEL = new ResourceLocation(AkaishiMod.MOD_ID, "geo/entity/withered_zombified_piglin.geo.json");
    private static final ResourceLocation TEXTURE = new ResourceLocation(AkaishiMod.MOD_ID, "textures/entity/withered_zombified_piglin.png");
    private static final ResourceLocation ANIMATION = new ResourceLocation(AkaishiMod.MOD_ID, "animations/entity/withered_zombified_piglin.animation.json");

    @Override public ResourceLocation getModelResource(WitheredZombifiedPiglinEntity piglin) { return MODEL; }
    @Override public ResourceLocation getTextureResource(WitheredZombifiedPiglinEntity piglin) { return TEXTURE; }
    @Override public ResourceLocation getAnimationResource(WitheredZombifiedPiglinEntity piglin) { return ANIMATION; }
}
