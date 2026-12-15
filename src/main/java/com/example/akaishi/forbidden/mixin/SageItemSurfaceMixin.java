package com.example.akaishi.forbidden.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ItemSurfaces;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chainable host bridge to the local visual library; MixinExtras is already embedded by Forbidden Hex. */
@Mixin(ItemRenderer.class)
public abstract class SageItemSurfaceMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;renderModelLists(Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/item/ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
    private void forbiddenHex$modelSurface(ItemRenderer renderer, BakedModel pass, ItemStack part, int light, int overlay,
            PoseStack pose, VertexConsumer out, Operation<Void> original, ItemStack stack, ItemDisplayContext display,
            boolean left, PoseStack outerPose, MultiBufferSource buffers, int outerLight, int outerOverlay, BakedModel model) {
        ItemSurfaces.withContext(display, buffers, () -> {
            original.call(renderer, pass, part, light, overlay, pose, out);
            // Embeddium can cancel renderModelLists at HEAD, before a RETURN injection would execute.
            ItemSurfaces.afterModel(part, pass, pose, light, overlay);
        });
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;renderByItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V"))
    private void forbiddenHex$customSurface(BlockEntityWithoutLevelRenderer renderer, ItemStack stack, ItemDisplayContext display,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay, Operation<Void> original) {
        ItemSurfaces.withContext(display, buffers, () -> original.call(renderer, stack, display, pose, buffers, light, overlay));
    }

}
