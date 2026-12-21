package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.nether.NetherLighting;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightTexture.class)
abstract class NetherAmbientLightmapMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private NativeImage lightPixels;

    @Inject(method = "updateLightTexture", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"))
    private void forbiddenHex$applyNetherAmbientLight(float partialTick, CallbackInfo callback) {
        NetherLighting.apply(minecraft, lightPixels, partialTick);
    }
}
