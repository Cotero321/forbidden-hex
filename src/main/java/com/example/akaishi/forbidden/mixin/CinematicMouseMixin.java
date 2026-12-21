package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.cinematic.CinematicClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
abstract class CinematicMouseMixin {
    @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void forbiddenHex$holdPlayerAim(net.minecraft.client.player.LocalPlayer player, double x, double y,
                                          Operation<Void> original) {
        Minecraft mc = Minecraft.getInstance();
        if (!CinematicClient.ownsPlayerInput(mc.isPaused() ? 0F : mc.getFrameTime())) {
            original.call(player, x, y);
        }
    }
}
