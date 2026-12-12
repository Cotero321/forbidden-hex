package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.EmberPredator;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class EmberPredatorRenderer extends GeoEntityRenderer<EmberPredator> {
    public EmberPredatorRenderer(EntityRendererProvider.Context context, String id) {
        super(context, new Model(id));
        shadowRadius = .65F;
    }

    @Override public void render(EmberPredator mob, float yaw, float partialTick, PoseStack stack,
                                 MultiBufferSource buffers, int light) {
        stack.pushPose();
        try {
            if (mob.burrowed()) stack.translate(0, -1.2, 0);
            super.render(mob, yaw, partialTick, stack, buffers, light);
        } finally {
            stack.popPose();
        }
    }

    private static final class Model extends GeoModel<EmberPredator> {
        private final ResourceLocation geometry, texture, animation;
        Model(String id) {
            geometry = new ResourceLocation("forbidden_hex", "geo/entity/" + id + ".geo.json");
            texture = new ResourceLocation("forbidden_hex", "textures/entity/" + id + ".png");
            animation = new ResourceLocation("forbidden_hex", "animations/entity/" + id + ".animation.json");
        }

        @Override public ResourceLocation getModelResource(EmberPredator mob) { return geometry; }
        @Override public ResourceLocation getTextureResource(EmberPredator mob) { return texture; }
        @Override public ResourceLocation getAnimationResource(EmberPredator mob) { return animation; }
    }
}
