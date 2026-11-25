package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the offhand slot intact while vanilla equipment, item use and totems see an empty hand. */
@Mixin(Player.class)
abstract class AncientStanceOffhandMixin {
    @Inject(method = "getItemBySlot", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$suspendStanceOffhand(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> callback) {
        if (slot == EquipmentSlot.OFFHAND && AncientStanceBlade.offhandSuppressed((Player) (Object) this))
            callback.setReturnValue(ItemStack.EMPTY);
    }
}
