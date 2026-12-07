package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ritual.pact.RitualWitheringCurse;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AbstractHorse.class)
abstract class RitualCurseHorseRegenMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/horse/AbstractHorse;heal(F)V"))
    private void forbiddenHex$naturalHealing(AbstractHorse horse, float amount) {
        if (!RitualWitheringCurse.active(horse)) horse.heal(amount);
    }
}
