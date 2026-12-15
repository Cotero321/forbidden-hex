package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.magic.rework.ReworkDecoyEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

/**
 * 影 placeholder look (2026-11-27, Q3=A): the vanilla player model wearing the caster's skin; no new texture or
 * particles. The real afterimage visual belongs to the visual batch, which checks the local visual library first.
 */
public final class ReworkDecoyRenderer extends LivingEntityRenderer<ReworkDecoyEntity, PlayerModel<ReworkDecoyEntity>> {
    public ReworkDecoyRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), .5f);
    }

    @Override public ResourceLocation getTextureLocation(ReworkDecoyEntity decoy) {
        var owner = decoy.ownerId();
        if (owner == null) return DefaultPlayerSkin.getDefaultSkin();
        var connection = Minecraft.getInstance().getConnection();
        var info = connection == null ? null : connection.getPlayerInfo(owner);
        return info != null ? info.getSkinLocation() : DefaultPlayerSkin.getDefaultSkin(owner);
    }

    @Override protected boolean shouldShowName(ReworkDecoyEntity decoy) { return false; }
}
