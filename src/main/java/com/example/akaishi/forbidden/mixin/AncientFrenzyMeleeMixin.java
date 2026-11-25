package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.ancient.AncientMinions;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 恶意收购 +50% 攻速（20 → 13 tick）。
 * 原版节奏的实际来源（第21批逐 tick 追踪）：followingTargetEvenIfNotSeen=false 的近战目标在贴身后
 * 导航立即完成，canContinueToUse 返回 false 而停止；canUse 每 20 tick 才复查一次，start() 又把冷却清零，
 * 于是命中间隔被锁在 20 tick。只改 resetAttackCooldown 不生效。
 * 狂乱期间且目标存活时保持目标运行，并把命中后冷却设为 13 tick；非狂乱生物逻辑不变。
 */
@Mixin(MeleeAttackGoal.class)
abstract class AncientFrenzyMeleeMixin {
    @Shadow @Final protected PathfinderMob mob;
    @Shadow private int ticksUntilNextAttack;

    @Inject(method = "resetAttackCooldown", at = @At("TAIL"))
    private void forbiddenHex$frenzyCadence(CallbackInfo callback) {
        if (AncientMinions.frenzied(mob)) ticksUntilNextAttack = Math.min(ticksUntilNextAttack, AncientMinions.FRENZY_ATTACK_INTERVAL);
    }

    @Inject(method = "canContinueToUse", at = @At("RETURN"), cancellable = true)
    private void forbiddenHex$frenzyKeepsSwinging(CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ() || !AncientMinions.frenzied(mob)) return;
        var target = mob.getTarget();
        if (target != null && target.isAlive()) callback.setReturnValue(true);
    }
}