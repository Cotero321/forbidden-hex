package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Strike has no free displacement. Suppress only the native hurt call's own knockback.
 * Other nested damage and explicit displacement keep their normal calls and events.
 */
@Mixin(LivingEntity.class)
public abstract class ReworkDamageKnockbackMixin {
    @Redirect(method="hurt",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"))
    private void forbidden_hex$reworkImpact(LivingEntity target,double strength,double x,double z,DamageSource source,float amount) {
        if (!source.is(ReworkDamageTypes.FAMILY)) target.knockback(strength,x,z);
    }
}
