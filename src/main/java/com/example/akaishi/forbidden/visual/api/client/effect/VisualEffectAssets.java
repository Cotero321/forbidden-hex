package com.example.akaishi.forbidden.visual.api.client.effect;

import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset;
import com.example.akaishi.forbidden.visual.internal.client.VisualEffectAssetReloadListener;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/** Client-only, read-only access to validated visual-effect definitions loaded from resource packs. */
public final class VisualEffectAssets {
    private VisualEffectAssets() { }

    public static Optional<VisualEffectAsset> get(ResourceLocation id) {
        return VisualEffectAssetReloadListener.get(id);
    }

    public static List<VisualEffectAsset> all() {
        return VisualEffectAssetReloadListener.all();
    }
}
