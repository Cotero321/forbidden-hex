package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.UnnameableAtmosphere;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(SoundEngine.class)
abstract class UnnameableSoundGainMixin {
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Shadow protected abstract float calculateVolume(SoundInstance sound);

    @Unique private float forbiddenHex$previousGain = 1f;

    @Inject(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F", at = @At("RETURN"), cancellable = true, require = 0)
    private void forbiddenHex$applyGain(float volume, SoundSource source, CallbackInfoReturnable<Float> callback) {
        float gain = UnnameableAtmosphere.soundGain(source);
        if (gain != 1f) {
            callback.setReturnValue(callback.getReturnValueF() * gain);
        }
    }

    @Inject(method = "tick(Z)V", at = @At("RETURN"), require = 0)
    private void forbiddenHex$refreshPlayingSounds(boolean paused, CallbackInfo callback) {
        float gain = UnnameableAtmosphere.soundGain(SoundSource.AMBIENT);
        if (forbiddenHex$previousGain == gain) {
            return;
        }
        forbiddenHex$previousGain = gain;
        instanceToChannel.forEach((sound, channel) -> {
            if (sound.getSource() == SoundSource.AMBIENT || sound.getSource() == SoundSource.WEATHER) {
                float volume = calculateVolume(sound);
                channel.execute(source -> source.setVolume(volume));
            }
        });
    }
}
