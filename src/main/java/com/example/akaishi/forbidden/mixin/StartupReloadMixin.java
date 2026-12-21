package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.startup.StartupPresentation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class StartupReloadMixin {
    @Inject(method = "setOverlay", at = @At("HEAD"), require = 0)
    private void forbiddenHex$finishStartup(Overlay overlay, CallbackInfo ci) {
        if (overlay == null && StartupPresentation.running()) StartupPresentation.finish();
    }

    @ModifyExpressionValue(method = "<init>", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/packs/resources/ReloadableResourceManager;createReload(Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;Ljava/util/concurrent/CompletableFuture;Ljava/util/List;)Lnet/minecraft/server/packs/resources/ReloadInstance;"))
    private ReloadInstance forbiddenHex$initialReload(ReloadInstance reload) {
        StartupPresentation.begin(reload);
        return reload;
    }
}
