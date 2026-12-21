package com.example.akaishi.forbidden.mixin.action;

import com.example.akaishi.forbidden.action.client.pose.ActionPosePipeline;
import com.example.akaishi.forbidden.action.client.pose.HumanoidTorsoGuard;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 统一的人形模型姿态 Mixin：
 * <ul>
 *   <li>HEAD：自动还原共享 {@link HumanoidModel} 躯干与四肢基准姿态，并按需抑制原版攻击挥手。</li>
 *   <li>TAIL：按优先级从低到高叠加所有激活的 {@code PoseLayer}，最后统一同步衣袖覆盖层。</li>
 * </ul>
 */
@Mixin(HumanoidModel.class)
abstract class HumanoidModelActionMixin {
    @Unique
    private float forbiddenHex$actionAttackTime;
    @Unique
    private boolean forbiddenHex$actionSuppressed;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void forbiddenHex$actionBeforePose(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                               float ageInTicks, float netHeadYaw, float headPitch,
                                               CallbackInfo callback) {
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        HumanoidTorsoGuard.captureAndRestore(model);
        forbiddenHex$actionAttackTime = model.attackTime;
        forbiddenHex$actionSuppressed = model.attackTime > 0f && ActionPosePipeline.suppressesVanillaSwing(entity);
        if (forbiddenHex$actionSuppressed) {
            model.attackTime = 0f;
        }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void forbiddenHex$actionAfterPose(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                              float ageInTicks, float netHeadYaw, float headPitch,
                                              CallbackInfo callback) {
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        if (forbiddenHex$actionSuppressed) {
            model.attackTime = forbiddenHex$actionAttackTime;
            forbiddenHex$actionSuppressed = false;
        }
        ActionPosePipeline.poseModel(entity, model, forbiddenHex$actionAttackTime);
    }
}
