package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.entity.AgaitolosHexOrb;
import com.example.akaishi.forbidden.forge.client.visual.SpellLightNodes;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public final class AgaitolosHexOrbRenderer extends EntityRenderer<AgaitolosHexOrb> {
    public AgaitolosHexOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(AgaitolosHexOrb orb, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight) {
        float detail = ClientVisualBudget.detailScale(orb.distanceToSqr(entityRenderDispatcher.camera.getPosition()));
        if (detail <= 0f) return;
        float time = (orb.tickCount + partialTick) / 20f;
        float pulse = 1f + .035f * (float) Math.sin(time * 3.2f);
        SpellLightNodes.paint(orb, SpellLightNodes.Style.HEX_ORB, pose, buffers, Vec3.ZERO,
                entityRenderDispatcher.cameraOrientation(), .27f * 1.8f * pulse, 1f, 1f, AgaitolosEnergyVisuals.AURA);
        if (detail > .5f) SurfaceLayers.layers("hex_orb_bands", buffers,
                layers -> AgaitolosEnergyVisuals.orbBands(pose, layers, .27f, time, 1f, detail));
        super.render(orb, yaw, partialTick, pose, buffers, packedLight);
    }

    @Override
    public boolean shouldRender(AgaitolosHexOrb orb, Frustum frustum, double x, double y, double z) {
        return ClientVisualBudget.detailScale(orb.distanceToSqr(x, y, z)) > 0f
                && frustum.isVisible(orb.getBoundingBox().inflate(0.6));
    }

    @Override
    public ResourceLocation getTextureLocation(AgaitolosHexOrb orb) {
        return SpellVfx.COMET;
    }
}
