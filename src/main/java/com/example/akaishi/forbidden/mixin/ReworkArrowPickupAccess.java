package com.example.akaishi.forbidden.mixin;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 屏 (2026-11-27): an intercepted pick-up-able arrow/trident drops its item instead of being destroyed. */
@Mixin(AbstractArrow.class)
public interface ReworkArrowPickupAccess {
    @Invoker("getPickupItem") ItemStack forbiddenHex$pickupItem();
}