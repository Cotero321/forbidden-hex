package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.ssakuracotero.umbralib.api.client.render.SurfaceLayers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoQuad;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Uses the existing pixel-indexed part masks; ordinary material areas remain entirely transparent. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SageFamiliarSurfaces {
    private record Mask(String template, int slot) { }
    private record Vertex(float x, float y, float z, float red, float green, float blue, float alpha,
                          float u, float v, int overlay, int light, float nx, float ny, float nz) {
        void emit(VertexConsumer out) {
            out.vertex(x, y, z, red, green, blue, alpha, u, v, overlay, light, nx, ny, nz);
        }
    }

    // The six configured templates have five fixed masks each: the cache has at most thirty textures.
    private static final Map<Mask, ResourceLocation> TEXTURES = new HashMap<>();
    private static final Set<Mask> UNAVAILABLE = new HashSet<>();
    private static volatile boolean reloadPending;

    private SageFamiliarSurfaces() { }

    @SubscribeEvent
    public static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> reloadPending = true);
    }

    @Nullable
    public static Mesh begin(FamiliarEntity entity) {
        // GPU resource release occurs only when this method is called from the render thread.
        if (reloadPending) {
            for (ResourceLocation texture : TEXTURES.values()) Minecraft.getInstance().getTextureManager().release(texture);
            TEXTURES.clear();
            UNAVAILABLE.clear();
            reloadPending = false;
        }
        int[] profiles = new int[5];
        boolean sage = false;
        for (int slot = 0; slot < profiles.length; slot++) {
            profiles[slot] = entity.sageMaterialProfile(slot);
            sage |= profiles[slot] >= 1;
        }
        FamiliarTemplateId template = entity.template();
        if (!template.isConfigured()) template = FamiliarTemplateId.WOLF;
        return sage ? new Mesh(template.id(), profiles) : null;
    }

    public static final class Mesh {
        private final String template;
        private final int[] profiles;
        private final List<Vertex> vertices = new ArrayList<>();

        private Mesh(String template, int[] profiles) {
            this.template = template;
            this.profiles = profiles;
        }

        /** Called after GeckoLib has resolved each visible quad's pose and normal. */
        public void capture(GeoQuad quad, Matrix4f pose, Vector3f normal, int light, int overlay,
                            float red, float green, float blue, float alpha) {
            if (alpha <= 0.001f) return;
            for (var vertex : quad.vertices()) {
                Vector4f position = pose.transform(new Vector4f(vertex.position(), 1f));
                vertices.add(new Vertex(position.x(), position.y(), position.z(), red, green, blue, alpha,
                        vertex.texU(), vertex.texV(), overlay, light, normal.x(), normal.y(), normal.z()));
            }
        }

        /** Call once after the complete base mesh, so obtaining another buffer cannot invalidate its consumer. */
        public void draw(MultiBufferSource base, boolean gui) {
            if (vertices.isEmpty()) return;
            for (int slot = 0; slot < profiles.length; slot++) {
                if (profiles[slot] < 1) continue;
                ResourceLocation texture = texture(new Mask(template, slot));
                if (texture == null) continue;
                SurfaceLayers.draw(SageItemSurfaces.material(profiles[slot], true, 1), texture, base, gui,
                        out -> vertices.forEach(vertex -> vertex.emit(out)));
            }
        }
    }

    @Nullable
    private static ResourceLocation texture(Mask key) {
        ResourceLocation cached = TEXTURES.get(key);
        if (cached != null || UNAVAILABLE.contains(key)) return cached;
        String prefix = "textures/entity/familiar/" + key.template() + "_";
        var resources = Minecraft.getInstance().getResourceManager();
        try (var baseStream = resources.open(asset(prefix + "base.png"));
             var maskStream = resources.open(asset(prefix + "parts.png"));
             var shadeStream = resources.open(asset(prefix + "shading.png"));
             NativeImage base = NativeImage.read(baseStream);
             NativeImage mask = NativeImage.read(maskStream);
             NativeImage shade = NativeImage.read(shadeStream)) {
            int width = base.getWidth(), height = base.getHeight();
            if (width != mask.getWidth() || width != shade.getWidth()
                    || height != mask.getHeight() || height != shade.getHeight()) {
                throw new IOException("Mismatched familiar surface-mask dimensions: " + key.template());
            }
            NativeImage image = new NativeImage(width, height, false);
            try {
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                    int pixel = 0;
                    if ((mask.getPixelRGBA(x, y) & 255) == key.slot() + 1) {
                        int tone = shade.getPixelRGBA(x, y) & 255;
                        pixel = (base.getPixelRGBA(x, y) & 0xFF000000) | tone | (tone << 8) | (tone << 16);
                    }
                    image.setPixelRGBA(x, y, pixel);
                }
                ResourceLocation id = asset("dynamic/sage_familiar/" + key.template() + "/" + key.slot());
                Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
                TEXTURES.put(key, id);
                return id;
            } catch (RuntimeException failure) {
                image.close();
                throw failure;
            }
        } catch (IOException | RuntimeException failure) {
            UNAVAILABLE.add(key);
            LogUtils.getLogger().warn("Sage familiar surface {} unavailable; preserving the ordinary skin", key, failure);
            return null;
        }
    }

    private static ResourceLocation asset(String path) { return new ResourceLocation(AkaishiMod.MOD_ID, path); }
}
