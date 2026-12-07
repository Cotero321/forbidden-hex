package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.familiar.entity.FamiliarMaterialColors;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/** Pixel-indexed material layers baked once per visible palette, so GeckoLib uses one entity pass. */
final class FamiliarPartTextures {
    private final ResourceLocation base;
    private final ResourceLocation parts;
    private final ResourceLocation shading;
    private final Map<FamiliarMaterialColors, CachedTexture> textures = new LinkedHashMap<>(16, 0.75f, true);
    private final ArrayDeque<ResourceLocation> freeSlots = new ArrayDeque<>();
    private int nextSlot;
    private int width;
    private int height;
    private int[] basePixels;
    private int[] layers;
    private boolean unavailable;

    private static final class CachedTexture {
        final ResourceLocation slot;
        long lastDraw = Util.getMillis();

        CachedTexture(ResourceLocation slot) {
            this.slot = slot;
        }
    }

    FamiliarPartTextures(ResourceLocation base, ResourceLocation parts, ResourceLocation shading) {
        this.base = base;
        this.parts = parts;
        this.shading = shading;
    }

    ResourceLocation texture(FamiliarMaterialColors colors) {
        if (unavailable || colors.equals(FamiliarMaterialColors.BASE)) return base;
        CachedTexture existing = textures.get(colors);
        if (existing != null) {
            existing.lastDraw = Util.getMillis();
            return existing.slot;
        }

        Minecraft client = Minecraft.getInstance();
        if (basePixels == null) {
            try {
                load(client.getResourceManager());
            } catch (IOException error) {
                unavailable = true;
                LogUtils.getLogger().warn("Could not load familiar material layers for {}", base, error);
                return base;
            }
        }
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int layer = layers[i];
                int color = colors.forMask(layer >>> 8);
                int pixel = basePixels[i];
                if (color >= 0) {
                    int shade = layer & 255;
                    int r = (((color >>> 16) & 255) * shade + 127) / 255;
                    int g = (((color >>> 8) & 255) * shade + 127) / 255;
                    int b = ((color & 255) * shade + 127) / 255;
                    pixel = (pixel & 0xFF000000) | (b << 16) | (g << 8) | r;
                }
                image.setPixelRGBA(x, y, pixel);
            }
        }
        ResourceLocation slot = freeSlots.pollFirst();
        if (slot == null) slot = base.withSuffix("/material_" + nextSlot++);
        client.getTextureManager().register(slot, new DynamicTexture(image));
        textures.put(colors, new CachedTexture(slot));
        return slot;
    }

    private void load(ResourceManager resources) throws IOException {
        try (NativeImage skin = read(resources, base);
             NativeImage mask = read(resources, parts);
             NativeImage tones = read(resources, shading)) {
            width = skin.getWidth();
            height = skin.getHeight();
            if (width != mask.getWidth() || width != tones.getWidth() || height != mask.getHeight() || height != tones.getHeight()) {
                throw new IOException("Mismatched image dimensions for " + base);
            }
            basePixels = new int[width * height];
            layers = new int[basePixels.length];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int i = y * width + x;
                    basePixels[i] = skin.getPixelRGBA(x, y);
                    layers[i] = ((mask.getPixelRGBA(x, y) & 255) << 8) | (tones.getPixelRGBA(x, y) & 255);
                }
            }
        }
    }

    private static NativeImage read(ResourceManager resources, ResourceLocation location) throws IOException {
        try (InputStream stream = resources.open(location)) {
            return NativeImage.read(NativeImage.Format.RGBA, stream);
        }
    }

    // Only recycle slots between frames, after all queued vertices have sampled their textures.
    void trim(int keep) {
        if (textures.size() <= keep) return;
        var iterator = textures.values().iterator();
        while (textures.size() > keep) {
            CachedTexture entry = iterator.next();
            if (keep > 0 && Util.getMillis() - entry.lastDraw < 5000L) break;
            iterator.remove();
            Minecraft.getInstance().getTextureManager().release(entry.slot);
            freeSlots.add(entry.slot);
        }
    }

    void reset() {
        trim(0);
        basePixels = null;
        layers = null;
        unavailable = false;
    }
}
