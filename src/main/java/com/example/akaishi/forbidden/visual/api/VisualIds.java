package com.example.akaishi.forbidden.visual.api;

import net.minecraft.resources.ResourceLocation;

/** Common-side namespace of Forbidden Hex visual resources (loaded on both distributions). */
public final class VisualIds {
    public static final String NAMESPACE = com.example.akaishi.forbidden.AkaishiForbiddenMod.MOD_ID;

    private VisualIds() { }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(NAMESPACE, path);
    }
}
