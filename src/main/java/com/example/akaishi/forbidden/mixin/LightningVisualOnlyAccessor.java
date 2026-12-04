package com.example.akaishi.forbidden.mixin;

import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LightningBolt.class)
public interface LightningVisualOnlyAccessor {
    @Accessor("visualOnly")
    boolean forbiddenHex$isVisualOnly();
}
