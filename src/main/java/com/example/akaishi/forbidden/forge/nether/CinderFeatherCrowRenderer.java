package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.CinderFeatherCrowEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class CinderFeatherCrowRenderer extends GeoEntityRenderer<CinderFeatherCrowEntity> {
    public CinderFeatherCrowRenderer(EntityRendererProvider.Context context) {
        super(context, new CinderFeatherCrowModel());
        shadowRadius = 0.19F;
    }
}