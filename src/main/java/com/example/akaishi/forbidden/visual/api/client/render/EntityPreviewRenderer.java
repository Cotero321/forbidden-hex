package com.example.akaishi.forbidden.visual.api.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.post.AfterWorldOverlay;
import com.example.akaishi.forbidden.visual.internal.client.TintVertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/** Draws a client-side display entity with its registered model and layers. */
public final class EntityPreviewRenderer {
    private EntityPreviewRenderer() {
    }

    public record Context(PoseStack poses, MultiBufferSource buffers, float partialTick, int packedLight, int tint) {
    }

    /**
     * Draws the supplied entity at the pose origin. The caller places, scales and owns the display entity
     * and flushes its buffers. The draw uses the registered renderer without the dispatcher's world shadow or fire.
     * Tint is ARGB and applies to standard base-texture layers. With the shader fallback, the base stays opaque.
     */
    public static void render(Entity entity, Context context) {
        PoseStack poses = context.poses();
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        ResourceLocation texture = renderer.getTextureLocation(entity);
        MultiBufferSource buffers = previewBuffers(context.buffers(), texture, context.tint());
        poses.pushPose();
        try {
            renderer.render(entity, entity.getYRot(), context.partialTick(), poses, buffers, context.packedLight());
        } finally {
            poses.popPose();
        }
    }

    private static MultiBufferSource previewBuffers(MultiBufferSource buffers, ResourceLocation texture, int tint) {
        if (texture == null || tint == 0xFFFFFFFF) {
            return buffers;
        }
        RenderType solid = RenderType.entitySolid(texture);
        RenderType cutout = RenderType.entityCutout(texture);
        RenderType cutoutNoCull = RenderType.entityCutoutNoCull(texture);
        RenderType translucent = RenderType.entityTranslucent(texture);
        boolean useTranslucency = AfterWorldOverlay.drawingScene() || ClientShaderCompatibility.allowsCustomPrograms();
        return layer -> {
            if (layer != solid && layer != cutout && layer != cutoutNoCull && layer != translucent) {
                return buffers.getBuffer(layer);
            }
            return new TintVertexConsumer(buffers.getBuffer(useTranslucency ? translucent : layer),
                    useTranslucency ? tint : tint | 0xFF000000);
        };
    }
}
