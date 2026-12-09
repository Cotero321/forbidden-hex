package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.armor.ArmorTraitRuntime;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemStack.class)
public abstract class ArmorTraitWearMixin {
    @WrapOperation(method = "hurtAndBreak", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;hurt(ILnet/minecraft/util/RandomSource;Lnet/minecraft/server/level/ServerPlayer;)Z"))
    private boolean forbiddenHex$armorWear(ItemStack stack, int points, RandomSource random, ServerPlayer player,
            Operation<Boolean> hurt, @Local(argsOnly = true) LivingEntity wearer) {
        int before = stack.getDamageValue();
        int filtered = ArmorTraitRuntime.filterArmorWear(wearer, stack, points);
        if (points > 0 && filtered == 0) return false;
        boolean broken = hurt.call(stack, filtered, random, player);
        if (!broken) ArmorTraitRuntime.recordArmorWear(wearer, stack, stack.getDamageValue() - before);
        return broken;
    }
}
