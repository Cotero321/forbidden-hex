package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.WitheredHoglinEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public final class WitheredHoglinRenderer extends UpperWildlifeRenderer<WitheredHoglinEntity> {
    public WitheredHoglinRenderer(EntityRendererProvider.Context context) {
        super(context, new WitheredHoglinModel(), 0.83F);
    }
}
