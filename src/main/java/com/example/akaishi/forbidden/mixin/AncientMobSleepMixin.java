package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.ancient.AncientStatuses;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
abstract class AncientMobSleepMixin {
    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$ancientSleep(CallbackInfo callback) {
        if (AncientStatuses.aiSuspended((Mob)(Object)this)) callback.cancel();
    }
}
