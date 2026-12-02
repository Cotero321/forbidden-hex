package com.example.akaishi.forbidden.boss.guard;

import net.minecraft.world.entity.Entity;

public interface GuardedBossPart {
    boolean allowsRemoval(Entity.RemovalReason reason);
}
