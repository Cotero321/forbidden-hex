package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.forge.client.visual.SageFamiliarSurfaces;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** GeckoLib draws the assembled material skin in the normal entity pass. */
public final class FamiliarRenderer extends GeoEntityRenderer<FamiliarEntity> {
    private FamiliarEntity portrait;
    private SageFamiliarSurfaces.Mesh sageSurface;
    public FamiliarRenderer(EntityRendererProvider.Context context) {
        super(context, new FamiliarModel());
        this.shadowRadius = 0.35F;
    }

    void drawPortrait(GuiGraphics graphics, FamiliarEntity entity, int center, int feet, int scale, int dx, int dy) {
        portrait = entity;
        try {
            InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, center, feet, scale, dx, dy, entity);
        } finally {
            portrait = null;
        }
    }

    @Override public void actuallyRender(PoseStack pose, FamiliarEntity entity, BakedGeoModel model, RenderType type,
            MultiBufferSource buffers, VertexConsumer vertices, boolean reRender, float partialTick,
            int light, int overlay, float red, float green, float blue, float alpha) {
        SageFamiliarSurfaces.Mesh previous = sageSurface;
        sageSurface = !reRender && !entity.isInvisible() ? SageFamiliarSurfaces.begin(entity) : null;
        try {
            super.actuallyRender(pose, entity, model, type, buffers, vertices, reRender, partialTick,
                    light, overlay, red, green, blue, alpha);
            if (sageSurface != null) sageSurface.draw(buffers, portrait == entity
                    || Math.abs(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().m33()) > .5f);
        } finally {
            sageSurface = previous;
        }
    }

    @Override public void createVerticesOfQuad(GeoQuad quad, Matrix4f pose, Vector3f normal, VertexConsumer vertices,
            int light, int overlay, float red, float green, float blue, float alpha) {
        super.createVerticesOfQuad(quad, pose, normal, vertices, light, overlay, red, green, blue, alpha);
        if (sageSurface != null) sageSurface.capture(quad, pose, normal, light, overlay, red, green, blue, alpha);
    }

    @Override public void renderRecursively(PoseStack pose, FamiliarEntity entity, GeoBone bone, RenderType type,
            MultiBufferSource buffers, VertexConsumer vertices, boolean reRender, float partialTick,
            int light, int overlay, float red, float green, float blue, float alpha) {
        // Vanilla supplies the cursor's head/body angles. Apply the head delta on top of the animated geo pose.
        boolean aimHead = portrait == entity && bone.getName().equals("head");
        float pitch = bone.getRotX(), yaw = bone.getRotY();
        if (aimHead) {
            bone.setRotX(pitch - entity.getXRot() * Mth.DEG_TO_RAD);
            bone.setRotY(yaw + (entity.yHeadRot - entity.yBodyRot) * Mth.DEG_TO_RAD);
        }
        try {
            super.renderRecursively(pose, entity, bone, type, buffers, vertices, reRender, partialTick,
                    light, overlay, red, green, blue, alpha);
        } finally {
            if (aimHead) {
                bone.setRotX(pitch);
                bone.setRotY(yaw);
            }
        }
    }
}
