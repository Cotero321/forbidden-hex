package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A printed illustration of the stack's GUI model. Runs store color boundaries in a 16-unit square. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
final class CodexPageIcons {
    static final int SIZE = 16;
    private static final Direction[] FACES = Direction.values();
    record Run(int x, int y, int end, int color) {}
    private record Key(Item item, CompoundTag tag, int count, BakedModel model, boolean foil, boolean sketch) {}
    private record Vertex(float x, float y, float z, float u, float v) {}

    private static final Map<Key, List<Run>> CACHE = new LinkedHashMap<>(128, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, List<Run>> eldest) {
            return size() > 512;
        }
    };

    private CodexPageIcons() {}

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> CACHE.clear());
    }

    static List<Run> illustration(ItemStack stack) {
        var client = Minecraft.getInstance();
        var model = client.getItemRenderer().getModel(stack, client.level, client.player, 0);
        boolean sketch = !CodexIdentification.identified(stack);
        var key = new Key(stack.getItem(), stack.getTag(), stack.getCount(), model, stack.hasFoil(), sketch);
        List<Run> cached = CACHE.get(key);
        if (cached != null) return cached;
        var icon = sample(client, stack, model, sketch);
        // Stacks on slots are mutable. Only the stored key needs an owned tag.
        CACHE.put(new Key(key.item(), key.tag() == null ? null : key.tag().copy(), key.count(), model, key.foil(), sketch), icon);
        return icon;
    }

    private static List<Run> sample(Minecraft client, ItemStack stack, BakedModel model, boolean sketch) {
        int[] pixels = new int[SIZE * SIZE];
        float[] depth = new float[pixels.length];
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        PoseStack pose = new PoseStack();
        model = model.applyTransform(ItemDisplayContext.GUI, pose, false);
        pose.translate(-0.5f, -0.5f, -0.5f);
        Matrix4f transform = pose.last().pose();
        RandomSource random = RandomSource.create();
        for (BakedModel pass : model.getRenderPasses(stack, true)) {
            for (int side = 0; side <= FACES.length; side++) {
                Direction direction = side == FACES.length ? null : FACES[side];
                random.setSeed(42);
                for (var quad : pass.getQuads(null, direction, random)) {
                    int tint = quad.isTinted() ? client.getItemColors().getColor(stack, quad.getTintIndex()) : -1;
                    Vertex[] vertices = vertices(quad, transform);
                    paint(vertices[0], vertices[1], vertices[2], quad.getSprite(), tint, pixels, depth);
                    paint(vertices[0], vertices[2], vertices[3], quad.getSprite(), tint, pixels, depth);
                }
            }
        }
        if (Arrays.stream(pixels).noneMatch(color -> color != 0)) {
            // Special item renderers have no baked GUI quads. Use their registered representative sprite.
            var sprite = model.getParticleIcon();
            if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) return List.of();
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    pixels[y * SIZE + x] = color(sprite, (x + 0.5f) / SIZE, (y + 0.5f) / SIZE, -1);
                }
            }
        }
        if (sketch) {
            int[] outline = new int[pixels.length];
            for (int i = 0; i < pixels.length; i++) {
                if (pixels[i] == 0) continue;
                boolean edge = i < SIZE || i >= pixels.length - SIZE || i % SIZE == 0 || i % SIZE == SIZE - 1
                        || pixels[i - 1] == 0 || pixels[i + 1] == 0 || pixels[i - SIZE] == 0 || pixels[i + SIZE] == 0;
                if (edge) outline[i] = 0xFF998C78;
            }
            pixels = outline;
        } else if (stack.hasFoil()) {
            // Print a stationary sheen inside the silhouette of enchanted items.
            for (int i = 0; i < pixels.length; i++) {
                int c = pixels[i];
                if (c >>> 24 == 0 || (i / SIZE + i % SIZE) % 7 > 1) continue;
                int red = (((c >>> 16) & 255) * 3 + 176) / 4;
                int green = (((c >>> 8) & 255) * 3 + 104) / 4;
                int blue = ((c & 255) * 3 + 238) / 4;
                pixels[i] = (c & 0xff000000) | (red << 16) | (green << 8) | blue;
            }
        }
        return colorRuns(pixels, SIZE, SIZE);
    }

    static List<Run> colorRuns(int[] pixels, int width, int height) {
        List<Run> runs = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            int x = 0;
            while (x < width) {
                int start = x++;
                int rgb = pixels[y * width + start];
                while (x < width && pixels[y * width + x] == rgb) x++;
                if ((rgb >>> 24) != 0) runs.add(new Run(start, y, x, rgb));
            }
        }
        return List.copyOf(runs);
    }

    private static Vertex[] vertices(BakedQuad quad, Matrix4f transform) {
        var sprite = quad.getSprite();
        int[] packed = quad.getVertices();
        int stride = packed.length / 4;
        Vertex[] vertices = new Vertex[4];
        for (int i = 0; i < 4; i++) {
            int offset = i * stride;
            Vector3f point = new Vector3f(Float.intBitsToFloat(packed[offset]), Float.intBitsToFloat(packed[offset + 1]),
                    Float.intBitsToFloat(packed[offset + 2])).mulPosition(transform);
            float u = (Float.intBitsToFloat(packed[offset + 4]) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (Float.intBitsToFloat(packed[offset + 5]) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            vertices[i] = new Vertex((0.5f + point.x) * SIZE, (0.5f - point.y) * SIZE, point.z, u, v);
        }
        return vertices;
    }

    private static void paint(Vertex a, Vertex b, Vertex c, TextureAtlasSprite sprite, int tint, int[] pixels, float[] depth) {
        float bx = b.x - a.x, by = b.y - a.y, cx = c.x - a.x, cy = c.y - a.y;
        float area = bx * cy - by * cx;
        if (Math.abs(area) < 1e-5f) return;
        int x0 = Math.max(0, Mth.floor(Math.min(a.x, Math.min(b.x, c.x))));
        int y0 = Math.max(0, Mth.floor(Math.min(a.y, Math.min(b.y, c.y))));
        int x1 = Math.min(SIZE, Mth.ceil(Math.max(a.x, Math.max(b.x, c.x))));
        int y1 = Math.min(SIZE, Mth.ceil(Math.max(a.y, Math.max(b.y, c.y))));
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                float dx = x + 0.5f - a.x, dy = y + 0.5f - a.y;
                float s = (dx * cy - dy * cx) / area;
                float t = (dy * bx - dx * by) / area;
                if (s < 0 || t < 0 || s + t > 1) continue;
                int p = y * SIZE + x;
                float z = a.z + s * (b.z - a.z) + t * (c.z - a.z);
                if (z < depth[p]) continue;
                int color = color(sprite, a.u + s * (b.u - a.u) + t * (c.u - a.u),
                        a.v + s * (b.v - a.v) + t * (c.v - a.v), tint);
                if ((color >>> 24) != 0) {
                    pixels[p] = color;
                    depth[p] = z;
                }
            }
        }
    }

    private static int color(TextureAtlasSprite sprite, float u, float v, int tint) {
        int width = sprite.contents().width(), height = sprite.contents().height();
        int abgr = sprite.getPixelRGBA(0, Mth.clamp((int) (u * width), 0, width - 1),
                Mth.clamp((int) (v * height), 0, height - 1));
        int red = (abgr & 255) * ((tint >>> 16) & 255) / 255;
        int green = ((abgr >>> 8) & 255) * ((tint >>> 8) & 255) / 255;
        int blue = ((abgr >>> 16) & 255) * (tint & 255) / 255;
        return (abgr & 0xff000000) | (red << 16) | (green << 8) | blue;
    }
}
