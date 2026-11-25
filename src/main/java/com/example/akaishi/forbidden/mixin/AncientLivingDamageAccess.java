package com.example.akaishi.forbidden.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface AncientLivingDamageAccess {
    @Accessor("lastHurt") float forbiddenHex$lastHurt();
    @Accessor("lastHurt") void forbiddenHex$lastHurt(float value);
    @Accessor("dead") boolean forbiddenHex$dead();
}
