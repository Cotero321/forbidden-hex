package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.GraytailRockRatEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class GraytailRockRatRenderer extends GeoEntityRenderer<GraytailRockRatEntity> {
    public GraytailRockRatRenderer(EntityRendererProvider.Context context) {
        super(context, new GraytailRockRatModel());
        shadowRadius = 0.21F;
    }
}