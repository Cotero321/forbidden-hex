package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.cinematic.CinematicClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MouseHandler.class)
abstract class CinematicMouseMixin {
    @Redirect(method = "turnPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void forbiddenHex$holdPlayerAim(net.minecraft.client.player.LocalPlayer player, double x, double y) {
        if (!CinematicClient.ownsPlayerInput(Minecraft.getInstance().getFrameTime())) {
            player.turn(x, y);
        }
    }
}
