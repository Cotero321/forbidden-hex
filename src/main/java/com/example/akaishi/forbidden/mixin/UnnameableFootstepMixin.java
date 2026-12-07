package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.UnnameableFootsteps;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
abstract class UnnameableFootstepMixin {
    @Redirect(method = {"playStepSound", "playMuffledStepSound", "playCombinationStepSounds"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;playSound(Lnet/minecraft/sounds/SoundEvent;FF)V"))
    private void forbiddenHex$observeFootstep(Entity entity, SoundEvent sound, float volume, float pitch) {
        UnnameableFootsteps.playStep(entity, sound, volume, pitch);
    }
}
