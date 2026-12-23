package com.example.akaishi.forbidden.visual.internal.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Resource-pack loader for bounded, declarative visual effects and their optional flipbooks. */
public final class VisualEffectAssetReloadListener
        extends SimplePreparableReloadListener<PreparedEffectReload> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DIRECTORY = "visual_effects";
    private static final int MAX_ASSETS = 128;
    private static final int MAX_JSON_BYTES = 2 * 1024 * 1024;
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;
    private static final int MAX_TOTAL_BYTES = 32 * 1024 * 1024;
    private static final long MAX_TOTAL_PIXELS = 16_777_216L;
    private static final long MAX_TOTAL_SCHEDULE_WORK = 200_000L;
    private static volatile Map<ResourceLocation, VisualEffectAsset> assets = Map.of();
    private static Set<ResourceLocation> registeredTextures = Set.of();
    private static long generation;

    record PreparedTexture(NativeImage image, int width, int height) { }

    public static Optional<VisualEffectAsset> get(ResourceLocation id) {
        return Optional.ofNullable(assets.get(id));
    }

    public static List<VisualEffectAsset> all() {
        return List.copyOf(assets.values());
    }

    @Override
    protected PreparedEffectReload prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, Resource> files = resources.listResources(DIRECTORY,
                location -> location.getPath().endsWith(".json"));
        if (files.size() > MAX_ASSETS) {
            LOGGER.error("Visual effect asset count {} exceeds limit {}; rejecting this reload", files.size(), MAX_ASSETS);
            return new PreparedEffectReload(List.of(), false);
        }
        List<PreparedEffectAsset> result = new ArrayList<>();
        Map<String, PreparedTexture> sharedTextures = new LinkedHashMap<>();
        int totalBytes = 0;
        long totalPixels = 0;
        long totalScheduleWork = 0;
        for (Map.Entry<ResourceLocation, Resource> entry : files.entrySet()) {
            ResourceLocation source = entry.getKey();
            String path = source.getPath();
            String effectPath = path.substring(DIRECTORY.length() + 1, path.length() - ".json".length());
            ResourceLocation effectId = ResourceLocation.tryBuild(source.getNamespace(), effectPath);
            if (effectPath.isBlank() || effectId == null) {
                LOGGER.warn("Skipping invalid effect resource path {}", source);
                continue;
            }
            List<NativeImage> currentImages = new ArrayList<>();
            List<String> newSharedKeys = new ArrayList<>();
            try {
                byte[] json = readBounded(entry.getValue().open(), MAX_JSON_BYTES);
                totalBytes = checkedTotalBytes(totalBytes, json.length);
                JsonElement root = JsonParser.parseString(new String(json, StandardCharsets.UTF_8));
                if (!root.isJsonObject()) throw new IOException("Effect root must be an object");
                VisualEffectAsset asset = VisualEffectAsset.parse(effectId, root.getAsJsonObject());
                totalScheduleWork = Math.addExact(totalScheduleWork, asset.scheduleWork());
                if (totalScheduleWork > MAX_TOTAL_SCHEDULE_WORK) {
                    throw new IOException("Effect schedule work exceeds reload limit " + MAX_TOTAL_SCHEDULE_WORK);
                }
                Map<String, PreparedTexture> textures = new LinkedHashMap<>();
                for (VisualEffectAsset.Layer layer : asset.layers()) {
                    if (layer.kind() != VisualEffectAsset.Kind.SHEET) continue;
                    String imageField = layer.text("image");
                    boolean maskMode = layer.text("blend").equals("mask");
                    boolean embedded = imageField.startsWith("data:image/png;base64,");
                    String cacheKey = embedded ? null : (imageField + (maskMode ? "|mask" : "|raw"));
                    PreparedTexture cached = cacheKey == null ? null : sharedTextures.get(cacheKey);
                    if (cached != null) {
                        if (cached.width() % layer.integer("columns") != 0 || cached.height() % layer.integer("rows") != 0) {
                            throw new IOException("Fractional atlas cells in " + layer.id());
                        }
                        textures.put(layer.id(), cached);
                        continue;
                    }
                    byte[] encoded;
                    if (embedded) {
                        String base64 = imageField.substring("data:image/png;base64,".length());
                        if (base64.length() > ((MAX_IMAGE_BYTES + 2L) / 3L) * 4L) {
                            throw new IOException("Embedded image exceeds byte limit in layer " + layer.id());
                        }
                        encoded = Base64.getDecoder().decode(base64);
                    } else {
                        ResourceLocation textureSource = ResourceLocation.tryParse(imageField);
                        if (textureSource == null) throw new IOException("Invalid texture resource in layer " + layer.id());
                        ResourceLocation requestedTexture = textureSource;
                        Resource textureResource = resources.getResource(requestedTexture)
                                .orElseThrow(() -> new IOException("Missing texture " + requestedTexture));
                        encoded = readBounded(textureResource.open(), MAX_IMAGE_BYTES);
                    }
                    totalBytes = checkedTotalBytes(totalBytes, encoded.length);
                    NativeImage decoded = decodePng(encoded);
                    int width = decoded.getWidth();
                    int height = decoded.getHeight();
                    totalPixels += (long) width * height;
                    if (totalPixels > MAX_TOTAL_PIXELS) {
                        decoded.close();
                        throw new IOException("Visual effect image budget exceeds " + MAX_TOTAL_PIXELS + " pixels");
                    }
                    currentImages.add(decoded);
                    if (width % layer.integer("columns") != 0 || height % layer.integer("rows") != 0)
                        throw new IOException("Fractional atlas cells in " + layer.id());
                    if (maskMode) luminanceMask(decoded);
                    PreparedTexture prepared = new PreparedTexture(decoded, width, height);
                    textures.put(layer.id(), prepared);
                    if (cacheKey != null) {
                        sharedTextures.put(cacheKey, prepared);
                        newSharedKeys.add(cacheKey);
                    }
                }
                result.add(new PreparedEffectAsset(asset, Collections.unmodifiableMap(textures)));
            } catch (IOException | RuntimeException failure) {
                newSharedKeys.forEach(sharedTextures::remove);
                currentImages.forEach(NativeImage::close);
                LOGGER.error("Visual effect asset {} rejected during resource reload", effectId, failure);
            }
        }
        return new PreparedEffectReload(List.copyOf(result), true);
    }

    @Override
    protected void apply(PreparedEffectReload reload, ResourceManager resources, ProfilerFiller profiler) {
        if (!reload.accepted()) return;
        Minecraft minecraft = Minecraft.getInstance();
        Map<ResourceLocation, VisualEffectAsset> nextAssets = new LinkedHashMap<>();
        Set<ResourceLocation> nextTextures = new LinkedHashSet<>();
        Set<NativeImage> consumed = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        Map<PreparedTexture, ResourceLocation> uploadedShared = new java.util.IdentityHashMap<>();
        long nextGeneration = generation + 1;
        try {
            for (PreparedEffectAsset preparedAsset : reload.assets()) {
                VisualEffectAsset asset = preparedAsset.asset();
                for (VisualEffectAsset.Layer layer : asset.layers()) {
                    PreparedTexture texture = preparedAsset.textures().get(layer.id());
                    if (texture == null) continue;
                    ResourceLocation textureId = uploadedShared.get(texture);
                    if (textureId == null) {
                        // Private copies keep atlas filters and masks independent of other pack consumers.
                        textureId = ResourceLocation.tryBuild("forbidden_hex", "dynamic/visual_effects/"
                                + (nextGeneration & 1) + "/" + nextTextures.size());
                        DynamicTexture textureObject = new DynamicTexture(texture.image());
                        consumed.add(texture.image());
                        try {
                            minecraft.getTextureManager().register(textureId, textureObject);
                            nextTextures.add(textureId);
                            uploadedShared.put(texture, textureId);
                        } catch (RuntimeException failure) {
                            textureObject.close();
                            throw failure;
                        }
                    }
                    layer.bindTexture(textureId, texture.width(), texture.height());
                }
                nextAssets.put(asset.id(), asset);
            }
        } catch (RuntimeException failure) {
            nextTextures.forEach(minecraft.getTextureManager()::release);
            closeUnconsumed(reload.assets(), consumed);
            LOGGER.error("Visual effect asset reload failed; keeping the previous generation", failure);
            return;
        }
        Set<ResourceLocation> previousTextures = registeredTextures;
        VisualEffectRuntime.onAssetsReloaded();
        generation = nextGeneration;
        assets = Collections.unmodifiableMap(nextAssets);
        registeredTextures = Collections.unmodifiableSet(nextTextures);
        previousTextures.forEach(minecraft.getTextureManager()::release);
        VisualPipeline.onResourceReload();
    }

    private static void luminanceMask(NativeImage image) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int abgr = image.getPixelRGBA(x, y);
                float luma = .2126f * (abgr & 255) + .7152f * (abgr >>> 8 & 255) + .0722f * (abgr >>> 16 & 255);
                image.setPixelRGBA(x, y, Math.round((abgr >>> 24) * luma / 255) << 24 | 0xffffff);
            }
        }
    }

    private static int checkedTotalBytes(int total, int next) throws IOException {
        long sum = (long) total + next;
        if (sum > MAX_TOTAL_BYTES) {
            throw new IOException("Visual effect resource byte budget exceeds " + MAX_TOTAL_BYTES);
        }
        return (int) sum;
    }

    private static byte[] readBounded(InputStream input, int limit) throws IOException {
        try (input) {
            byte[] bytes = input.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("Visual effect resource exceeds " + limit + " bytes");
            return bytes;
        }
    }

    private static NativeImage decodePng(byte[] bytes) throws IOException {
        if (bytes.length < 24 || bytes[0] != (byte) 0x89 || bytes[1] != 'P' || bytes[2] != 'N'
                || bytes[3] != 'G' || bytes[4] != 0x0d || bytes[5] != 0x0a || bytes[6] != 0x1a || bytes[7] != 0x0a) {
            throw new IOException("Visual effect sheet must be a PNG");
        }
        ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        int width = header.getInt(16);
        int height = header.getInt(20);
        if (width < 1 || height < 1 || width > 4096 || height > 4096
                || (long) width * height > MAX_TOTAL_PIXELS) {
            throw new IOException("Visual effect PNG dimensions exceed limits");
        }
        NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes));
        if (image.getWidth() != width || image.getHeight() != height) {
            image.close();
            throw new IOException("Visual effect PNG dimensions changed during decoding");
        }
        return image;
    }

    private static void closeUnconsumed(List<PreparedEffectAsset> prepared, Set<NativeImage> consumed) {
        for (PreparedEffectAsset asset : prepared) {
            for (PreparedTexture texture : asset.textures().values()) {
                NativeImage image = texture.image();
                if (image != null && !consumed.contains(image)) image.close();
            }
        }
    }
}
