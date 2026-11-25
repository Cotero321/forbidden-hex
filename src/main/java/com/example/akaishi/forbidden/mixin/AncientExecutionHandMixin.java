package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientExecutionCamera;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class AncientExecutionHandMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$noFirstPersonHands(float partial, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                                 LocalPlayer player, int light, CallbackInfo callback) {
        if (AncientExecutionCamera.activeFrame())
            callback.cancel();
    }
}
