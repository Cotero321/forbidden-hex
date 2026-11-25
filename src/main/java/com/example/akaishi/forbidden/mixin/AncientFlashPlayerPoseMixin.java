package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientCombatPose;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashActor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public class AncientFlashPlayerPoseMixin {
    @Unique private float forbiddenHex$savedAttackTime;
    @Unique private boolean forbiddenHex$replacesSwing;
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void forbiddenHex$resetCombatTorso(LivingEntity entity, float swing, float swingAmount, float animationAge,
                                            float headYaw, float headPitch, CallbackInfo callback) {
        PlayerModel<?> model = (PlayerModel<?>)(Object)this;
        AncientCombatPose.restoreTorso(model);
        forbiddenHex$replacesSwing = AncientCombatPose.overridesVanillaSwing(entity);
        if (forbiddenHex$replacesSwing) {
            forbiddenHex$savedAttackTime = model.attackTime;
            model.attackTime = 0;
        }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void forbiddenHex$flashArms(LivingEntity entity, float swing, float swingAmount, float animationAge,
                                      float headYaw, float headPitch, CallbackInfo callback) {
        PlayerModel<?> model = (PlayerModel<?>)(Object)this;
        if (forbiddenHex$replacesSwing) {
            model.attackTime = forbiddenHex$savedAttackTime;
            forbiddenHex$replacesSwing = false;
        }
        if (entity instanceof AbstractClientPlayer player) {
            float partial = Minecraft.getInstance().getFrameTime();
            AncientFlashActor.poseArms(player, model, partial);
            AncientCombatPose.thirdPersonArms(player, model, partial);
        }
    }
}
