package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredZoglinEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class WitheredZoglinRenderer extends GeoEntityRenderer<WitheredZoglinEntity> {
    public WitheredZoglinRenderer(EntityRendererProvider.Context context) {
        super(context, new WitheredZoglinModel());
        shadowRadius = 0.94F;
    }
}
