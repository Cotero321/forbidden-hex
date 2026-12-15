package com.example.akaishi.forbidden.mixin.visual;

import com.example.akaishi.forbidden.visual.internal.client.SurfaceLayerDispatcher;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class SurfaceFrameMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void forbiddenHex$surfaceFrame(float partialTick, long nanoTime, boolean renderLevel, CallbackInfo ci) {
        SurfaceLayerDispatcher.clearView();
    }
}
