package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.forge.client.visual.SpellLightNodes;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

public final class SourceAltarRenderer implements BlockEntityRenderer<SourceAltarBlockEntity> {
    public SourceAltarRenderer(BlockEntityRendererProvider.Context context) { }
    @Override public void render(SourceAltarBlockEntity altar, float partialTick, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        var stack = altar.display();
        if (stack.isEmpty() || altar.getLevel() == null) return;
        poses.pushPose();
        boolean formed = altar.isFormed();
        poses.translate(.5, formed ? 1.8 : 1.02, .5);
        if (formed) {
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            var center = Vec3.atBottomCenterOf(altar.getBlockPos()).add(0, 1.8, 0);
            if (ClientVisualBudget.detailScale(camera.getPosition().distanceToSqr(center)) > 0f) {
                SpellLightNodes.paint(altar, SpellLightNodes.Style.OFFERING, poses, buffers, Vec3.ZERO,
                        camera.rotation(), .55f, 1f, .53f, 0xE5CD91);
            }
        }
        poses.mulPose(Axis.YP.rotationDegrees((altar.getLevel().getGameTime() + partialTick) * .8f));
        poses.scale(.45f, .45f, .45f);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, overlay,
                poses, buffers, altar.getLevel(), (int) altar.getBlockPos().asLong());
        poses.popPose();
    }
}
