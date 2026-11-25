package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientCombatPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class AncientBladeSwingMixin {
    @Shadow private int getCurrentSwingDuration() { throw new AssertionError(); }

    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/LivingEntity;swingTime:I",
            opcode = Opcodes.PUTFIELD, shift = At.Shift.BEFORE))
    private void forbiddenHex$bladeSwing(InteractionHand hand, boolean broadcastToSelf, CallbackInfo callback) {
        if ((Object)this instanceof AbstractClientPlayer player)
            AncientCombatPose.onSwing(player, hand, getCurrentSwingDuration());
    }
}
