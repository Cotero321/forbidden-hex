package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class AncientBladeAttackPacketMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handleAnimate", at = @At("TAIL"))
    private void forbiddenHex$paidBladeSwing(ServerboundSwingPacket packet, CallbackInfo callback) {
        AncientStanceBlade.onSwingPacket(player, packet.getHand());
    }
}
