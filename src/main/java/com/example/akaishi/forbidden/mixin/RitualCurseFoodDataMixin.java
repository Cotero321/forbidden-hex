package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ritual.pact.RitualWitheringCurse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FoodData.class)
abstract class RitualCurseFoodDataMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean forbiddenHex$allowNaturalRegeneration(GameRules rules, GameRules.Key<GameRules.BooleanValue> key,
                                                          Player player) {
        return rules.getBoolean(key) && !RitualWitheringCurse.active(player);
    }
}
