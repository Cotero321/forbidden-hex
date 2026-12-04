package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredHoglinEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class WitheredHoglinRenderer extends GeoEntityRenderer<WitheredHoglinEntity> {
    public WitheredHoglinRenderer(EntityRendererProvider.Context context) {
        super(context, new WitheredHoglinModel());
        shadowRadius = 0.83F;
    }
}
