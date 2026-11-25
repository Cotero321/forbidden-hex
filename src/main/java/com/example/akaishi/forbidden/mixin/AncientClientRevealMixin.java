package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.magic.visual.AncientCastVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class AncientClientRevealMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$ancientReveal(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (AncientCastVisuals.revealed(entity)) result.setReturnValue(true);
    }
}
