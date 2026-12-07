package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.ObsidianAmbushLizardEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public final class ObsidianAmbushLizardRenderer extends UpperWildlifeRenderer<ObsidianAmbushLizardEntity> {
    public ObsidianAmbushLizardRenderer(EntityRendererProvider.Context context) {
        super(context, new ObsidianAmbushLizardModel(), 0.45F);
    }
}