package com.example.akaishi.forbidden.mixin.action;

import com.example.akaishi.forbidden.action.client.pose.ActionPosePipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 第一人称双手整体隐藏仲裁（过场、处决或高优先级全身动作层）。 */
@Mixin(ItemInHandRenderer.class)
abstract class ItemInHandRendererActionMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$hideFirstPersonHands(float partial, PoseStack pose,
                                                   MultiBufferSource.BufferSource buffers,
                                                   LocalPlayer player, int light, CallbackInfo callback) {
        if (ActionPosePipeline.hidesFirstPersonHands(player, partial)) {
            callback.cancel();
        }
    }
}
