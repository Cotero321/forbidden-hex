package com.example.akaishi.forbidden.mixin.action;

import com.example.akaishi.forbidden.action.client.pose.ActionPosePipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 第三人称手持物品渲染接入原生 {@link ActionPosePipeline}。 */
@Mixin(ItemInHandLayer.class)
abstract class ItemInHandLayerActionMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$renderHeldItem(LivingEntity entity, ItemStack stack, ItemDisplayContext display,
                                             HumanoidArm arm, PoseStack pose, MultiBufferSource buffers,
                                             int packedLight, CallbackInfo callback) {
        if (stack.isEmpty()) {
            return;
        }
        ArmedModel model = (ArmedModel) ((ItemInHandLayer<?, ?>) (Object) this).getParentModel();
        if (ActionPosePipeline.renderHeldItem(entity, model, stack, display, arm, pose, buffers, packedLight)) {
            callback.cancel();
        }
    }
}
