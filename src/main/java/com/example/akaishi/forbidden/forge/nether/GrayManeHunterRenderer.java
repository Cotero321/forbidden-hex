package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.GrayManeHunterEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class GrayManeHunterRenderer extends GeoEntityRenderer<GrayManeHunterEntity> {
    public GrayManeHunterRenderer(EntityRendererProvider.Context context) {
        super(context, new GrayManeHunterModel());
        shadowRadius = 0.63F;
    }
}