package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredRemnantEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import org.joml.Matrix3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class WitheredRemnantRenderer extends GeoEntityRenderer<WitheredRemnantEntity> {
    public WitheredRemnantRenderer(EntityRendererProvider.Context context) {
        super(context, new WitheredRemnantModel());
        // Fit the 33.53-unit v11 silhouette to the resident's existing 1.95-block standing height.
        withScale(0.93F);
        shadowRadius = 0.3F;
        addRenderLayer(new RemnantArmorLayer(this));
        addRenderLayer(new RemnantHeldItemLayer(this));
    }

    private boolean equipmentOnly() {
        return animatable != null && animatable.isInvisibleTo(Minecraft.getInstance().player)
                && !Minecraft.getInstance().shouldEntityAppearGlowing(animatable);
    }

    @Override
    public void renderCubesOfBone(PoseStack pose, GeoBone bone, VertexConsumer buffer,
                                  int light, int overlay, float red, float green, float blue, float alpha) {
        if (!equipmentOnly()) super.renderCubesOfBone(pose, bone, buffer, light, overlay, red, green, blue, alpha);
    }

    @Override
    public void applyRenderLayers(PoseStack pose, WitheredRemnantEntity resident, BakedGeoModel model,
                                   RenderType type, MultiBufferSource buffers, VertexConsumer buffer,
                                   float partialTick, int light, int overlay) {
        super.applyRenderLayers(pose, resident, model, type, buffers, buffer, partialTick, light, overlay);
        if (!equipmentOnly()) return;
        // GeckoLib 4.4.9 updates animations and saves this complete model matrix,
        // but skips recursive rendering for an invisible, non-glowing entity.
        // Traverse just the equipment with that exact matrix. Never temporarily
        // clear the entity's invisibility or show its body to recover the layers.
        pose.pushPose();
        try {
            pose.last().pose().set(modelRenderTranslations);
            pose.last().normal().set(new Matrix3f(modelRenderTranslations).invert().transpose());
            RenderType equipmentType = RenderType.entityCutoutNoCull(getTextureLocation(resident));
            VertexConsumer equipmentBuffer = buffers.getBuffer(equipmentType);
            for (GeoBone bone : model.topLevelBones()) {
                renderRecursively(pose, resident, bone, equipmentType, buffers, equipmentBuffer,
                        false, partialTick, light, overlay, 1, 1, 1, 1);
            }
        } finally {
            pose.popPose();
        }
    }
}
