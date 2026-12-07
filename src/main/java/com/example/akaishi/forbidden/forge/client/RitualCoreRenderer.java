package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.ritual.RitualCoreBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * 仪式核心：中心物品悬浮在核心上方，高于成形后的四角立柱（16/16），缓慢自转。
 * 只用原版物品渲染，不改光影管线；仪式特效另行接入。
 */
public final class RitualCoreRenderer implements BlockEntityRenderer<RitualCoreBlockEntity> {
    public RitualCoreRenderer(BlockEntityRendererProvider.Context context) { }

    @Override
    public void render(RitualCoreBlockEntity core, float partialTick, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        var stack = core.center();
        if (stack.isEmpty() || core.getLevel() == null) return;
        float time = core.getLevel().getGameTime() + partialTick;
        poses.pushPose();
        poses.translate(.5, 1.2 + Math.sin(time * .04) * .04, .5);
        poses.mulPose(Axis.YP.rotationDegrees(time * .8f));
        poses.scale(.6f, .6f, .6f);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, overlay,
                poses, buffers, core.getLevel(), (int) core.getBlockPos().asLong());
        poses.popPose();
    }
}
