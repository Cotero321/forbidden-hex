package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.startup.StartupPresentation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class StartupPresentationMixin {
    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Overlay;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private void forbiddenHex$drawStartupLast(Overlay overlay, GuiGraphics gui, int x, int y, float delta,
                                              Operation<Void> original) {
        original.call(overlay, gui, x, y, delta);
        if (StartupPresentation.running()) StartupPresentation.afterOverlay(overlay, gui);
    }
}
