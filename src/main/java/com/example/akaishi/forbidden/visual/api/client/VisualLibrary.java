package com.example.akaishi.forbidden.visual.api.client;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.visual.api.VisualIds;
import net.minecraft.resources.ResourceLocation;

/** Shared client entry for Forbidden Hex shaders, materials and live quality settings. */
public final class VisualLibrary {
    public static final String NAMESPACE = VisualIds.NAMESPACE;

    private VisualLibrary() { }

    /** Live library settings; {@link VisualSettings#VANILLA_FALLBACK} until {@code forbidden_hex-client.toml} is loaded. */
    public static VisualSettings settings() {
        return ForbiddenVisualConfig.SPEC.isLoaded() ? ForbiddenVisualConfig.SETTINGS : VisualSettings.VANILLA_FALLBACK;
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(NAMESPACE, path);
    }
}
