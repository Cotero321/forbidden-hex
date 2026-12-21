package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.client.codex.CodexIdentification;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Apply the same observed name when Forge briefly labels the selected hotbar stack. */
@Mixin(Gui.class)
abstract class CodexSelectedItemNameMixin {
    @WrapOperation(method = "renderSelectedItemName(Lnet/minecraft/client/gui/GuiGraphics;I)V", remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getHighlightTip(Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/Component;"))
    private Component forbiddenHex$observedHighlight(ItemStack stack, Component original, Operation<Component> next) {
        return CodexIdentification.identified(stack) ? next.call(stack, original) : CodexIdentification.name(stack);
    }
}
