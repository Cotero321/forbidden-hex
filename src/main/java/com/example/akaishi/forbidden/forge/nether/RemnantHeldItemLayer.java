package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredRemnantEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Equipment comes from the ordinary synchronized hand slots, never from body geometry. */
final class RemnantHeldItemLayer extends GeoRenderLayer<WitheredRemnantEntity> {
    RemnantHeldItemLayer(GeoRenderer<WitheredRemnantEntity> renderer) {
        super(renderer);
    }

    @Override
    public void renderForBone(PoseStack pose, WitheredRemnantEntity resident, GeoBone bone,
                              RenderType renderType, MultiBufferSource buffers, VertexConsumer buffer,
                              float partialTick, int light, int overlay) {
        boolean left;
        if (bone.getName().equals("forearm_right")) left = false;
        else if (bone.getName().equals("forearm_left")) left = true;
        else return;

        boolean mainHand = (resident.getMainArm() == HumanoidArm.LEFT) == left;
        ItemStack stack = mainHand ? resident.getMainHandItem() : resident.getOffhandItem();
        if (stack.isEmpty()) return;

        pose.pushPose();
        try {
            // GeoEntityRenderer 4.4.9 has already applied this bone's rotation and scale.
            // The layer receives coordinates translated back from its pivot. Reapplying
            // RenderUtils.translateAndRotateMatrixForBone would rotate the wrist twice.
            pose.translate((left ? 6.5 : -6.5) / 16.0, 11.25 / 16.0, -0.4 / 16.0);
            pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
            pose.mulPose(Axis.YP.rotationDegrees(180.0F));
            Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(
                    resident, stack, left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                            : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    left, pose, buffers, light);
        } finally {
            pose.popPose();
            // Layers switch the shared BufferBuilder's texture. Restore the body
            // RenderType before GeckoLib hands the original consumer to child bones.
            buffers.getBuffer(renderType);
        }
    }
}
