package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.startup.EarlyRitualWindow;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.loading.ForgeLoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ForgeLoadingOverlay.class)
abstract class StartupForgeOverlayMixin {
    @Inject(method = {"render", "m_88315_"}, remap = false, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/fml/earlydisplay/DisplayWindow;close()V"))
    private void forbiddenHex$releaseStartupTexture(GuiGraphics graphics, int x, int y, float tick, CallbackInfo ci) {
        EarlyRitualWindow.close();
    }
}
