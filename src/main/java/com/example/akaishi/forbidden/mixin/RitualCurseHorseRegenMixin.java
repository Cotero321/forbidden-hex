package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ritual.pact.RitualWitheringCurse;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractHorse.class)
abstract class RitualCurseHorseRegenMixin {
    @WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/horse/AbstractHorse;heal(F)V"))
    private void forbiddenHex$naturalHealing(AbstractHorse horse, float amount, Operation<Void> original) {
        if (!RitualWitheringCurse.active(horse)) original.call(horse, amount);
    }
}
