package com.example.akaishi.forbidden.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface AgaitolosHealthDataAccess {
    @Accessor("DATA_HEALTH_ID")
    static EntityDataAccessor<Float> forbiddenHex$healthData() {
        throw new IllegalStateException("LivingEntity health accessor was not applied");
    }
}
