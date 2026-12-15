package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientCastGesture;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientCombatPose;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashActor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Blade swing posing moved to the local visual library's swing stages ({@code AncientBladeSwingAnimation}). What stays here is not
 * part of a swing: restoring the shared model's torso before vanilla poses it, and the flash gesture while no blade is
 * held (with a blade, the animation poses the flash first so the order is unchanged).
 */
@Mixin(PlayerModel.class)
public class AncientFlashPlayerPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void forbiddenHex$resetCombatTorso(LivingEntity entity, float swing, float swingAmount, float animationAge,
                                            float headYaw, float headPitch, CallbackInfo callback) {
        AncientCombatPose.restoreTorso((PlayerModel<?>)(Object)this);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void forbiddenHex$flashArms(LivingEntity entity, float swing, float swingAmount, float animationAge,
                                      float headYaw, float headPitch, CallbackInfo callback) {
        if (entity instanceof AbstractClientPlayer player && !AncientCombatPose.holdsBladeForFlash(player))
            AncientFlashActor.poseArms(player, (PlayerModel<?>)(Object)this, Minecraft.getInstance().getFrameTime());
        if (entity instanceof AbstractClientPlayer player)
            AncientCastGesture.poseArms(player, (PlayerModel<?>)(Object)this, Minecraft.getInstance().getFrameTime());
    }
}
