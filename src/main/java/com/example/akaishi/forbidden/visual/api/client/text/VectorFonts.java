package com.example.akaishi.forbidden.visual.api.client.text;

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
 * Vector fonts from resources: index at {@code assets/<namespace>/vector_fonts/<name>.json} and packed outlines at
 * {@code assets/<namespace>/vector_fonts/<name>.uvg}. Files are read and parsed off the render thread; the new set is
 * swapped in, and the old set's textures released, on the render thread at the next {@link #get}. A font whose files
 * are missing or invalid is skipped, so {@link #get} returns null and callers keep their vanilla text path.
 */
public final class VectorFonts extends SimplePreparableReloadListener<Map<ResourceLocation, VectorFont>> {
    public static final VectorFonts INSTANCE = new VectorFonts();
    private static final String DIRECTORY = "vector_fonts";
    private static final String INDEX = ".json";
    private static final String DATA = ".uvg";
    private static Map<ResourceLocation, VectorFont> active = Map.of();
    private static volatile Map<ResourceLocation, VectorFont> pending;

    private VectorFonts() { }

    /** Loaded font, or null when no valid font with this ID is present. Render thread only. */
    public static VectorFont get(ResourceLocation id) {
        RenderSystem.assertOnRenderThread();
        Map<ResourceLocation, VectorFont> next = pending;
        if (next != null) {
            pending = null;
            Map<ResourceLocation, VectorFont> old = active;
            active = next;
            old.values().forEach(VectorFont::close);
        }
        return active.get(id);
    }

    @Override
    protected Map<ResourceLocation, VectorFont> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, VectorFont> fonts = new LinkedHashMap<>();
        manager.listResources(DIRECTORY, file -> file.getPath().endsWith(INDEX)).forEach((file, resource) -> {
            String path = file.getPath();
            String name = path.substring(DIRECTORY.length() + 1, path.length() - INDEX.length());
            ResourceLocation id = new ResourceLocation(file.getNamespace(), name);
            ResourceLocation dataFile = new ResourceLocation(file.getNamespace(), DIRECTORY + "/" + name + DATA);
            try (Reader reader = resource.openAsReader()) {
                JsonObject index = GsonHelper.parse(reader);
                Optional<Resource> data = manager.getResource(dataFile);
                if (data.isEmpty()) {
                    LogUtils.getLogger().warn("Ignoring vector font {}: data {} not found", id, dataFile);
                    return;
                }
                byte[] bytes;
                try (InputStream in = data.get().open()) {
                    bytes = in.readAllBytes();
                }
                fonts.put(id, VectorFont.parse(id, index, bytes));
            } catch (IOException | RuntimeException exception) {
                LogUtils.getLogger().warn("Ignoring invalid vector font {}", id, exception);
            }
        });
        return fonts;
    }

    @Override
    protected void apply(Map<ResourceLocation, VectorFont> fonts, ResourceManager manager, ProfilerFiller profiler) {
        pending = Map.copyOf(fonts);
        LogUtils.getLogger().info("Loaded {} vector fonts", fonts.size());
    }
}
