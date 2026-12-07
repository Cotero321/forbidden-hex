package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Solid-color artwork on the animated faces of the held codex. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
final class CodexBookSurface {
    private record Atlas(int width, int height, int[] abgr) {}
    private record Patch(int abgr, Vector3f[] corners) {}

    private static final Atlas MISSING = new Atlas(2, 2, new int[]{0xffff00ff, 0xff000000, 0xff000000, 0xffff00ff});
    private static Atlas atlas = MISSING;
    private static final Map<GeoQuad, List<Patch>> FACES = new IdentityHashMap<>();

    private CodexBookSurface() {}

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new SimplePreparableReloadListener<Atlas>() {
            @Override
            protected Atlas prepare(ResourceManager resources, ProfilerFiller profiler) {
                try (var input = resources.open(CodexHeldBookRenderer.TEXTURE);
                     var image = NativeImage.read(input)) {
                    return new Atlas(image.getWidth(), image.getHeight(), image.getPixelsRGBA());
                } catch (IOException e) {
                    LogUtils.getLogger().warn("Could not read the held codex artwork", e);
                    return MISSING;
                }
            }

            @Override
            protected void apply(Atlas art, ResourceManager resources, ProfilerFiller profiler) {
                atlas = art;
                FACES.clear();
            }
        });
    }

    static void draw(GeoQuad face, Matrix4f pose, Vector3f normal, VertexConsumer buffer, int light, int overlay,
                     float red, float green, float blue, float alpha, int stock) {
        List<Patch> patches = FACES.computeIfAbsent(face, CodexBookSurface::bake);
        Vector3f vertex = new Vector3f();
        for (int i = 0; i < patches.size(); i++) {
            Patch patch = patches.get(i);
            int abgr = patch.abgr();
            float r = red * ((abgr & 255) / 255f);
            float g = green * (((abgr >>> 8) & 255) / 255f);
            float b = blue * (((abgr >>> 16) & 255) / 255f);
            if (stock >= 0) {
                // Re-ink the existing paper relief relative to the atlas' base parchment (233, 214, 171).
                float shade = ((abgr & 255) + 2 * ((abgr >>> 8) & 255) + ((abgr >>> 16) & 255)) / 832f;
                r = red * Math.min(1f, ((stock >>> 16) & 255) * shade / 255f);
                g = green * Math.min(1f, ((stock >>> 8) & 255) * shade / 255f);
                b = blue * Math.min(1f, (stock & 255) * shade / 255f);
            }
            float a = alpha * ((abgr >>> 24) / 255f);
            for (Vector3f point : patch.corners()) {
                pose.transformPosition(point, vertex);
                buffer.vertex(vertex.x, vertex.y, vertex.z, r, g, b, a, 0.5f, 0.5f, overlay, light,
                        normal.x, normal.y, normal.z);
            }
        }
    }

    private static List<Patch> bake(GeoQuad face) {
        GeoVertex[] vertices = face.vertices();
        // GeckoLib assigns U along vertex 0 -> 1 and V along vertex 0 -> 3, including mirrored UVs.
        Axis u = axis(vertices[0].texU(), vertices[1].texU(), atlas.width());
        Axis v = axis(vertices[0].texV(), vertices[3].texV(), atlas.height());
        int width = u.samples().length;
        int height = v.samples().length;
        int[] colors = new int[width * height];
        for (int y = 0; y < height; y++) {
            int sourceRow = v.samples()[y] * atlas.width();
            for (int x = 0; x < width; x++) {
                colors[y * width + x] = atlas.abgr()[sourceRow + u.samples()[x]];
            }
        }
        Vector3f origin = vertices[0].position();
        Vector3f alongU = new Vector3f(vertices[1].position()).sub(origin);
        Vector3f alongV = new Vector3f(vertices[3].position()).sub(origin);
        List<Patch> patches = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width;) {
                int color = colors[y * width + x];
                if ((color >>> 24) == 0) {
                    x++;
                    continue;
                }
                int end = x + 1;
                while (end < width && colors[y * width + end] == color) end++;
                int bottom = y + 1;
                while (bottom < height && sameColor(colors, bottom * width + x, bottom * width + end, color)) {
                    Arrays.fill(colors, bottom * width + x, bottom * width + end, 0);
                    bottom++;
                }
                float left = u.edges()[x], right = u.edges()[end], top = v.edges()[y], base = v.edges()[bottom];
                Vector3f[] corners = {
                        new Vector3f(origin).fma(left, alongU).fma(top, alongV),
                        new Vector3f(origin).fma(right, alongU).fma(top, alongV),
                        new Vector3f(origin).fma(right, alongU).fma(base, alongV),
                        new Vector3f(origin).fma(left, alongU).fma(base, alongV)
                };
                patches.add(new Patch(color, corners));
                x = end;
            }
        }
        return List.copyOf(patches);
    }

    private static boolean sameColor(int[] colors, int start, int end, int color) {
        for (int i = start; i < end; i++) {
            if (colors[i] != color) return false;
        }
        return true;
    }

    private record Axis(int[] samples, float[] edges) {}

    private static Axis axis(float from, float to, int size) {
        float start = from * size, finish = to * size;
        int low = Mth.floor(Math.min(start, finish));
        int count = Math.max(1, Mth.ceil(Math.max(start, finish)) - low);
        int[] samples = new int[count];
        float[] edges = new float[count + 1];
        boolean forward = finish >= start;
        for (int i = 0; i < count; i++) {
            int pixel = forward ? low + i : low + count - i - 1;
            samples[i] = Math.floorMod(pixel, size);
            if (i > 0) {
                float boundary = forward ? pixel : pixel + 1;
                edges[i] = (boundary - start) / (finish - start);
            }
        }
        edges[count] = 1;
        return new Axis(samples, edges);
    }
}
