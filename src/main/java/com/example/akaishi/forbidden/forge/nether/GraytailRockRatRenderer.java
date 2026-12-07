package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.GraytailRockRatEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public final class GraytailRockRatRenderer extends UpperWildlifeRenderer<GraytailRockRatEntity> {
    public GraytailRockRatRenderer(EntityRendererProvider.Context context) {
        super(context, new GraytailRockRatModel(), 0.21F);
    }
}