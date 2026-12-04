package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.AshBeetleEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class AshBeetleRenderer extends GeoEntityRenderer<AshBeetleEntity> {
    public AshBeetleRenderer(EntityRendererProvider.Context context) {
        super(context, new AshBeetleModel());
        shadowRadius = 0.15F;
    }
}