package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.EmberMothEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class EmberMothRenderer extends GeoEntityRenderer<EmberMothEntity> {
    public EmberMothRenderer(EntityRendererProvider.Context context) {
        super(context, new EmberMothModel());
        shadowRadius = 0.12F;
    }
}