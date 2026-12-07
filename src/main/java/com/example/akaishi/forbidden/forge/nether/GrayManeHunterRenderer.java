package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.GrayManeHunterEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public final class GrayManeHunterRenderer extends UpperWildlifeRenderer<GrayManeHunterEntity> {
    public GrayManeHunterRenderer(EntityRendererProvider.Context context) {
        super(context, new GrayManeHunterModel(), 0.63F);
    }
}