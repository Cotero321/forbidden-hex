package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.AshBeetleEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public final class AshBeetleRenderer extends UpperWildlifeRenderer<AshBeetleEntity> {
    public AshBeetleRenderer(EntityRendererProvider.Context context) {
        super(context, new AshBeetleModel(), 0.15F);
    }
}