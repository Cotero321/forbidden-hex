package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.WitheredPigEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

public final class WitheredPigModel extends GeoModel<WitheredPigEntity> {
    private static final ResourceLocation MODEL = resource("geo/entity/withered_pig.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/withered_pig.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/entity/withered_pig.animation.json");

    private static ResourceLocation resource(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(WitheredPigEntity pig) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(WitheredPigEntity pig) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(WitheredPigEntity pig) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(WitheredPigEntity pig, long instanceId,
                                    AnimationState<WitheredPigEntity> state) {
        super.setCustomAnimations(pig, instanceId, state);
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        if (data == null) return;
        // Attack clip owns head pitch while its synchronized overlay is active.
        // Otherwise look pitch is absolute, avoiding frame-to-frame accumulation.
        getBone("head").ifPresent(head -> {
            if (!pig.isShowingDefenseAttack()) {
                head.setRotX(Mth.clamp(data.headPitch(), -30.0F, 30.0F) * Mth.DEG_TO_RAD);
            }
            head.setRotY(Mth.clamp(data.netHeadYaw(), -45.0F, 45.0F) * Mth.DEG_TO_RAD);
        });
    }
}
