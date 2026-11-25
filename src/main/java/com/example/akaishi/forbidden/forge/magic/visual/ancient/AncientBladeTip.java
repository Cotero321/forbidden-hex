package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.renderer.MultiBufferSource;

public final class AncientBladeTip {
    private AncientBladeTip() {}

    public static void paint(LivingEntity holder, ItemDisplayContext display, boolean left, PoseStack pose,
                             BakedModel model, MultiBufferSource buffers) {
        if (holder == null || display != ItemDisplayContext.FIRST_PERSON_RIGHT_HAND && display != ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                && display != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && display != ItemDisplayContext.THIRD_PERSON_LEFT_HAND) return;
        boolean first = display.firstPerson();
        if (first != (holder == Minecraft.getInstance().getCameraEntity() && Minecraft.getInstance().options.getCameraType().isFirstPerson() && !AncientExecutionCamera.activeFrame())) return;
        pose.pushPose();
        try {
            model.getTransforms().getTransform(display).apply(left, pose);
            if (holder.level() instanceof ClientLevel level)
                AncientSpellbladeGeometry.paintAura(level, holder, pose, buffers, first, 0);
            AncientFxDirector.paintStanceBlade(holder, pose, buffers, first);
        } finally { pose.popPose(); }
    }
}
