package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.ScorchLizard;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class ScorchLizardRenderer extends UpperWildlifeRenderer<ScorchLizard> {
    public ScorchLizardRenderer(EntityRendererProvider.Context context) {
        super(context,new Model(),.4F);
    }

    @Override protected void applyRotations(ScorchLizard animal, PoseStack pose, float age, float yaw, float partialTick) {
        super.applyRotations(animal,pose,age,yaw,partialTick);
        if (animal.climbing()) {
            pose.translate(0,.3,-.48);
            pose.mulPose(Axis.XP.rotationDegrees(90));
        }
    }

    private static final class Model extends GeoModel<ScorchLizard> {
        private static final ResourceLocation GEO = new ResourceLocation("forbidden_hex","geo/entity/obsidian_ambush_lizard.geo.json");
        private static final ResourceLocation SKIN = new ResourceLocation("forbidden_hex","textures/entity/obsidian_ambush_lizard.png");
        private static final ResourceLocation CLIPS = new ResourceLocation("forbidden_hex","animations/entity/obsidian_ambush_lizard.animation.json");

        @Override public ResourceLocation getModelResource(ScorchLizard animal) { return GEO; }
        @Override public ResourceLocation getTextureResource(ScorchLizard animal) { return SKIN; }
        @Override public ResourceLocation getAnimationResource(ScorchLizard animal) { return CLIPS; }
    }
}
