package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.ecology.GraytailRockRatEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animation.AnimationState;
import net.minecraft.util.Mth;

public final class GraytailRockRatModel extends GeoModel<GraytailRockRatEntity> {
    private static final ResourceLocation MODEL = resource("geo/entity/graytail_rock_rat.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/graytail_rock_rat.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/entity/graytail_rock_rat.animation.json");

    private static ResourceLocation resource(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(GraytailRockRatEntity rat) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(GraytailRockRatEntity rat) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(GraytailRockRatEntity rat) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(GraytailRockRatEntity rat, long id, AnimationState<GraytailRockRatEntity> state) {
        super.setCustomAnimations(rat, id, state);
        var facing = state.getData(DataTickets.ENTITY_MODEL_DATA);
        if (facing != null && (rat.posture() == GraytailRockRatEntity.ALERT || rat.posture() == GraytailRockRatEntity.FORAGE))
            getBone("head").ifPresent(head -> head.setRotY(Mth.clamp(facing.netHeadYaw(), -32F, 32F) * Mth.DEG_TO_RAD));
    }
}