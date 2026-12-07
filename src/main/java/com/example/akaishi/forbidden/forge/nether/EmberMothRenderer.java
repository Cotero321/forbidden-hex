package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.EmberMothEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public final class EmberMothRenderer extends UpperWildlifeRenderer<EmberMothEntity> {
    public EmberMothRenderer(EntityRendererProvider.Context context) {
        super(context, new EmberMothModel(), 0.12F);
    }
}