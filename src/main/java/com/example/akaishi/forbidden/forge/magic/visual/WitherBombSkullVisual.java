package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.SkullModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.WitherSkullRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** The vanilla projectile model drawn directly by the spell, without an entity. */
public final class WitherBombSkullVisual {
    private static final SkullModel MODEL = new SkullModel(WitherSkullRenderer.createSkullLayer().bakeRoot());
    private static final RenderType MATERIAL = RenderType.entityCutoutNoCull(
            new ResourceLocation("minecraft", "textures/entity/wither/wither.png"));

    private WitherBombSkullVisual() {}

    /** Draws a centered skull whose face points along local +Z. Width is in blocks. */
    public static void render(PoseStack pose, MultiBufferSource buffers, float width) {
        pose.pushPose();
        try {
            float scale = width * 2;
            pose.scale(scale, -scale, -scale);
            // The vanilla head is half a block tall and has its pivot at the bottom.
            pose.translate(0, .25, 0);
            MODEL.renderToBuffer(pose, buffers.getBuffer(VisualRenderTypes.compositedEntity(MATERIAL)), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        } finally {
            pose.popPose();
        }
    }
}
