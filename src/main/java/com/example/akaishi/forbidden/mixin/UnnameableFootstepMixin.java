package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.UnnameableFootsteps;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Entity.class)
abstract class UnnameableFootstepMixin {
    @WrapOperation(method = {"playStepSound", "playMuffledStepSound", "playCombinationStepSounds"}, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;playSound(Lnet/minecraft/sounds/SoundEvent;FF)V"))
    private void forbiddenHex$observeFootstep(Entity entity, SoundEvent sound, float volume, float pitch,
                                             Operation<Void> original) {
        UnnameableFootsteps.playStep(entity, () -> original.call(entity, sound, volume, pitch));
    }
}
