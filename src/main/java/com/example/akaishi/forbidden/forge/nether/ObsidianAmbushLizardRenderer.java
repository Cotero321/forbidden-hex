package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.ObsidianAmbushLizardEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class ObsidianAmbushLizardRenderer extends GeoEntityRenderer<ObsidianAmbushLizardEntity> {
    public ObsidianAmbushLizardRenderer(EntityRendererProvider.Context context) {
        super(context, new ObsidianAmbushLizardModel());
        shadowRadius = 0.45F;
    }
}