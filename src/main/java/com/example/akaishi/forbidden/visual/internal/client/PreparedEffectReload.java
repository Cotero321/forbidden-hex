package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset;
import java.util.List;
import java.util.Map;

record PreparedEffectAsset(VisualEffectAsset asset,
                           Map<String, VisualEffectAssetReloadListener.PreparedTexture> textures) { }

record PreparedEffectReload(List<PreparedEffectAsset> assets, boolean accepted) { }
