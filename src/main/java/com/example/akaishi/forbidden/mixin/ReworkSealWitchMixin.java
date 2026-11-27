package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.rework.ReworkSeal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 封补全 (2026-11-27, Q3=B). Witch potion throw (1 point) and self-drinking (2 points) only; melee, movement,
 * raid healing targets and the rest of the AI are untouched.
 *
 * <p>Throw: performRangedAttack spawns the ThrownPotion; cancelling it at HEAD skips only that throw (the ranged goal's
 * own cooldown still runs). Drink: in aiStep, the not-drinking branch picks one of four potions into a local and,
 * only when that local is non-null, equips it, sets usingTime and calls setUsingItem(true) (1.20.1 bytecode 173-477).
 * Returning null for each pick while sealed makes the start-drinking step never begin. A drink already in progress
 * finishes normally, and the finish branch (equip clear / effects) is not touched.
 */
@Mixin(Witch.class)
public abstract class ReworkSealWitchMixin {
    @Inject(method = "performRangedAttack", at = @At("HEAD"), cancellable = true)
    private void forbidden_hex$sealThrow(LivingEntity target, float power, CallbackInfo ci) {
        if (ReworkSeal.sealed((Witch) (Object) this, ReworkSeal.Ability.WITCH_THROW)) ci.cancel();
    }

    private Potion forbidden_hex$drink(Potion pick) {
        return ReworkSeal.sealed((Witch) (Object) this, ReworkSeal.Ability.WITCH_DRINK) ? null : pick;
    }

    @Redirect(method = "aiStep", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Lnet/minecraft/world/item/alchemy/Potions;WATER_BREATHING:Lnet/minecraft/world/item/alchemy/Potion;"))
    private Potion forbidden_hex$sealDrinkWater() { return forbidden_hex$drink(Potions.WATER_BREATHING); }

    @Redirect(method = "aiStep", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Lnet/minecraft/world/item/alchemy/Potions;FIRE_RESISTANCE:Lnet/minecraft/world/item/alchemy/Potion;"))
    private Potion forbidden_hex$sealDrinkFire() { return forbidden_hex$drink(Potions.FIRE_RESISTANCE); }

    @Redirect(method = "aiStep", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Lnet/minecraft/world/item/alchemy/Potions;HEALING:Lnet/minecraft/world/item/alchemy/Potion;"))
    private Potion forbidden_hex$sealDrinkHealing() { return forbidden_hex$drink(Potions.HEALING); }

    @Redirect(method = "aiStep", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Lnet/minecraft/world/item/alchemy/Potions;SWIFTNESS:Lnet/minecraft/world/item/alchemy/Potion;"))
    private Potion forbidden_hex$sealDrinkSwiftness() { return forbidden_hex$drink(Potions.SWIFTNESS); }
}
