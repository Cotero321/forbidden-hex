package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.cinematic.CinematicClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class CinematicProjectionMixin {
    @Inject(method = "getProjectionMatrix", at = @At("RETURN"))
    private void forbiddenHex$thronePrincipalPoint(double fov, CallbackInfoReturnable<Matrix4f> callback) {
        Minecraft mc = Minecraft.getInstance();
        if (CinematicClient.offsetProjection(mc.isPaused() ? 0F : mc.getFrameTime())) {
            Matrix4f projection = callback.getReturnValue();
            projection.m21(projection.m21() - .24F);
        }
    }
}
