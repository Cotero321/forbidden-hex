package com.example.akaishi.forbidden.mixin.action;

import com.example.akaishi.forbidden.action.client.pose.ActionPosePipeline;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 统一上报客户端挥手起始事件至 {@link ActionPosePipeline}，替代旧 {@code LivingEntitySwingMixin}。 */
@Mixin(LivingEntity.class)
abstract class LivingEntityActionMixin {
    @Shadow
    private int getCurrentSwingDuration() {
        throw new AssertionError();
    }

    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/LivingEntity;swingTime:I", opcode = Opcodes.PUTFIELD,
            shift = At.Shift.BEFORE))
    private void forbiddenHex$actionSwingStarted(InteractionHand hand, boolean broadcast, CallbackInfo callback) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide) {
            ActionPosePipeline.swingStarted(self, hand, getCurrentSwingDuration());
        }
    }
}
