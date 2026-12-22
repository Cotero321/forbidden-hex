package com.example.akaishi.forbidden.visual.api.client.art;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Loads UVA1 vector art assets from {@code assets/<namespace>/vector_art/<path>.{json,uva}}.
 * Parsing happens off the render thread; GPU texture upload and release happen strictly on the render thread.
 */
public final class VectorArtAssets extends SimplePreparableReloadListener<Map<ResourceLocation, VectorArtAsset>> {
    public static final VectorArtAssets INSTANCE = new VectorArtAssets();
    private static final String DIRECTORY = "vector_art";
    private static final String INDEX = ".json";
    private static final String DATA = ".uva";

    private static Map<ResourceLocation, VectorArtAsset> active = Map.of();
    private static volatile Map<ResourceLocation, VectorArtAsset> pending;

    private VectorArtAssets() {
    }

    /** Returns the loaded vector art asset, or null if absent/invalid. Render thread only. */
    public static VectorArtAsset get(ResourceLocation id) {
        RenderSystem.assertOnRenderThread();
        Map<ResourceLocation, VectorArtAsset> next = pending;
        if (next != null) {
            pending = null;
            Map<ResourceLocation, VectorArtAsset> old = active;
            active = next;
            old.values().forEach(VectorArtAsset::close);
        }
        return id == null ? null : active.get(id);
    }

    @Override
    protected Map<ResourceLocation, VectorArtAsset> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, VectorArtAsset> loaded = new LinkedHashMap<>();
        manager.listResources(DIRECTORY, file -> file.getPath().endsWith(INDEX)).forEach((file, resource) -> {
            String path = file.getPath();
            String name = path.substring(DIRECTORY.length() + 1, path.length() - INDEX.length());
            ResourceLocation id = new ResourceLocation(file.getNamespace(), name);
            ResourceLocation dataFile = new ResourceLocation(file.getNamespace(), DIRECTORY + "/" + name + DATA);
            try (Reader reader = resource.openAsReader()) {
                JsonObject index = GsonHelper.parse(reader);
                Optional<Resource> data = manager.getResource(dataFile);
                if (data.isEmpty()) {
                    LogUtils.getLogger().warn("Ignoring vector art {}: data {} not found", id, dataFile);
                    return;
                }
                byte[] bytes;
                try (InputStream in = data.get().open()) {
                    bytes = in.readAllBytes();
                }
                loaded.put(id, VectorArtAsset.parse(id, index, bytes));
            } catch (IOException | RuntimeException exception) {
                LogUtils.getLogger().warn("Ignoring invalid vector art {}", id, exception);
            }
        });
        return loaded;
    }

    @Override
    protected void apply(Map<ResourceLocation, VectorArtAsset> assets, ResourceManager manager,
                         ProfilerFiller profiler) {
        pending = Map.copyOf(assets);
        LogUtils.getLogger().info("Loaded {} vector art assets", assets.size());
    }
}
