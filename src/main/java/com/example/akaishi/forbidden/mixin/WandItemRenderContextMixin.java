package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.forge.magic.core.WandRenderer;
import com.example.akaishi.forbidden.wand.WandItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Supplies the actual holder to the BEWLR for the duration of this one draw. */
@Mixin(ItemRenderer.class)
public class WandItemRenderContextMixin {
    @Redirect(method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V"))
    private void forbiddenHex$renderHeld(ItemRenderer renderer, ItemStack stack, ItemDisplayContext context,
            boolean left, PoseStack pose, MultiBufferSource buffers, int light, int overlay, BakedModel model,
            LivingEntity holder, ItemStack original, ItemDisplayContext display, boolean leftHand,
            PoseStack stackPose, MultiBufferSource stackBuffers, Level level, int packedLight, int packedOverlay, int seed) {
        if (!(stack.getItem() instanceof WandItem)) {
            renderer.render(stack, context, left, pose, buffers, light, overlay, model);
            if (stack.getItem() instanceof com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade)
                com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBladeTip.paint(holder, context, left, pose, model, buffers);
            return;
        }
        WandRenderer.INSTANCE.renderForHolder(holder, () -> renderer.render(stack, context, left, pose, buffers, light, overlay, model));
    }
}
