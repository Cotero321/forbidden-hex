package com.example.akaishi.forbidden.action.client.pose;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 客户端姿态与手持渲染阶段的不可变上下文记录。
 */
public final class PoseContext {
    private PoseContext() {
    }

    public record SwingStart(LivingEntity entity, InteractionHand hand, ItemStack stack, int durationTicks) {
    }

    public record ModelPose(LivingEntity entity, HumanoidModel<?> model, InteractionHand hand, ItemStack stack,
                            float attackProgress, float partialTick) {
    }

    public record HeldItem(LivingEntity entity, ArmedModel model, InteractionHand hand, HumanoidArm arm,
                           ItemStack stack, ItemDisplayContext display, PoseStack pose,
                           MultiBufferSource buffers, int packedLight) {
    }

    public record FirstPerson(AbstractClientPlayer player, InteractionHand hand, ItemStack stack,
                              float swingProgress, float equipProgress, float partialTick, PoseStack pose,
                              MultiBufferSource buffers, int packedLight) {
    }
}
