package com.example.akaishi.forbidden.boss.guard;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

public interface GuardedBoss {
    void applyFinalDamage(DamageSource source, float requestedHealth);

    boolean allowsRemoval(Entity.RemovalReason reason);
}
