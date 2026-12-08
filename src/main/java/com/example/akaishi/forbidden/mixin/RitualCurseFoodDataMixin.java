package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ritual.pact.RitualWitheringCurse;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FoodData.class)
abstract class RitualCurseFoodDataMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean forbiddenHex$allowNaturalRegeneration(GameRules rules, GameRules.Key<GameRules.BooleanValue> key,
                                                          Operation<Boolean> original, @Local(argsOnly = true) Player player) {
        boolean enabled = original.call(rules, key);
        return enabled && (key != GameRules.RULE_NATURAL_REGENERATION || !RitualWitheringCurse.active(player));
    }
}
