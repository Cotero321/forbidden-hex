package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.startup.EarlyRitualWindow;
import net.minecraft.client.main.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Main.class)
abstract class StartupMainMixin {
    @Inject(method = "main", at = @At("HEAD"), remap = false, require = 0)
    private static void forbiddenHex$openStartupWindow(String[] args, CallbackInfo ci) {
        EarlyRitualWindow.install();
    }
}
