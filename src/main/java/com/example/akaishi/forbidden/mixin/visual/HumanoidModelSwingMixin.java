package com.example.akaishi.forbidden.mixin.visual;

import com.example.akaishi.forbidden.visual.api.client.swing.WeaponSwingRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets registered swing animations suppress the vanilla attack motion and pose the model afterwards.
 * {@code PlayerModel#setupAnim} calls this method first and copies sleeves after it returns.
 */
@Mixin(HumanoidModel.class)
abstract class HumanoidModelSwingMixin {
    @Unique
    private float forbiddenHex$attackTime;
    @Unique
    private boolean forbiddenHex$suppressed;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void forbiddenHex$beforePose(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                     float netHeadYaw, float headPitch, CallbackInfo callback) {
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        forbiddenHex$attackTime = model.attackTime;
        forbiddenHex$suppressed = model.attackTime > 0f && WeaponSwingRenderer.suppressesVanillaSwing(entity);
        if (forbiddenHex$suppressed) model.attackTime = 0f;
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void forbiddenHex$afterPose(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                    float netHeadYaw, float headPitch, CallbackInfo callback) {
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        if (forbiddenHex$suppressed) {
            model.attackTime = forbiddenHex$attackTime;
            forbiddenHex$suppressed = false;
        }
        WeaponSwingRenderer.poseModel(entity, model, forbiddenHex$attackTime);
    }
}
