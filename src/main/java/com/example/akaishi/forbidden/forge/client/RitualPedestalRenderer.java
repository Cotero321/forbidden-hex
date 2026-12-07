package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.ritual.RitualPedestalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemDisplayContext;

/** 仪式基座：祭品悬浮在台面（11/16）上方缓慢自转；只用原版物品渲染，不改光影管线。 */
public final class RitualPedestalRenderer implements BlockEntityRenderer<RitualPedestalBlockEntity> {
    public RitualPedestalRenderer(BlockEntityRendererProvider.Context context) { }

    @Override
    public void render(RitualPedestalBlockEntity pedestal, float partialTick, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        var stack = pedestal.offering();
        if (stack.isEmpty() || pedestal.getLevel() == null) return;
        long seed = pedestal.getBlockPos().asLong();
        float time = pedestal.getLevel().getGameTime() + partialTick;
        // 按位置错开相位，八座基座不同步上下浮动。
        float phase = (seed & 0xFF) * 0.1f;
        poses.pushPose();
        poses.translate(.5, .95 + Math.sin(time * .05 + phase) * .03, .5);
        poses.mulPose(Axis.YP.rotationDegrees(time * 1.2f + phase * 40f));
        poses.scale(.45f, .45f, .45f);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, overlay,
                poses, buffers, pedestal.getLevel(), (int) seed);
        poses.popPose();
    }
}
