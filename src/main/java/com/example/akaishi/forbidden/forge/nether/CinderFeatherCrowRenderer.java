package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.CinderFeatherCrowEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public final class CinderFeatherCrowRenderer extends UpperWildlifeRenderer<CinderFeatherCrowEntity> {
    public CinderFeatherCrowRenderer(EntityRendererProvider.Context context) {
        super(context, new CinderFeatherCrowModel(), 0.19F);
    }
}