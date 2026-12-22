package com.example.akaishi.forbidden.visual.api.client.art;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A multi-layer vector artwork in the UVA1 format: exact y-monotonic quadratic Bezier outlines packed into an RGBA8
 * data texture, indexed per layer by horizontal bands sorted by descending segment max-x.
 *
 * <p>Coordinates use standard SVG orientation (origin top-left, y growing downward) over {@code [0, viewWidth] x
 * [0, viewHeight]}. Data texture upload is deferred until first use on the render thread.
 */
public final class VectorArtAsset {
    /** Bytes before texel payload: magic, version, bands, layer count, texel count, width, height, viewW, viewH. */
    public static final int HEADER_BYTES = 28;
    private static final int SUPPORTED_VERSION = 1;
    /** Layer base texel index fits in 21 bits (UV2.x 15 bits + UV2.y 6 bits). */
    public static final int MAX_BASE = 1 << 21;

    public record Layer(String name, int base, int segments, int argb, float blur, float grain,
                        float minX, float minY, float maxX, float maxY) {
        public boolean visible() {
            return segments > 0 && maxX > minX && maxY > minY && ((argb >>> 24) & 0xFF) > 0;
        }
    }

    private final ResourceLocation id;
    private final float viewWidth;
    private final float viewHeight;
    private final int bands;
    private final float fixedOffset;
    private final float fixedScale;
    private final int texWidth;
    private final int texHeight;
    private final List<Layer> layers;
    private byte[] data;
    private DynamicTexture texture;

    private VectorArtAsset(ResourceLocation id, float viewWidth, float viewHeight, int bands,
                           float fixedOffset, float fixedScale, int texWidth, int texHeight,
                           List<Layer> layers, byte[] data) {
        this.id = id;
        this.viewWidth = viewWidth;
        this.viewHeight = viewHeight;
        this.bands = bands;
        this.fixedOffset = fixedOffset;
        this.fixedScale = fixedScale;
        this.texWidth = texWidth;
        this.texHeight = texHeight;
        this.layers = List.copyOf(layers);
        this.data = data;
    }

    /** Parses the UVA1 index JSON and binary data file; throws on malformed or mismatched data. */
    public static VectorArtAsset parse(ResourceLocation id, JsonObject index, byte[] data) {
        require(index.has("format") && "UVA1".equals(index.get("format").getAsString()), "index format");
        require(data.length >= HEADER_BYTES, "header");
        ByteBuffer header = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4];
        header.get(magic);
        require("UVA1".equals(new String(magic, StandardCharsets.US_ASCII)), "magic");
        int version = Short.toUnsignedInt(header.getShort());
        int bands = Short.toUnsignedInt(header.getShort());
        long layerCount = Integer.toUnsignedLong(header.getInt());
        long texels = Integer.toUnsignedLong(header.getInt());
        int width = Short.toUnsignedInt(header.getShort());
        int height = Short.toUnsignedInt(header.getShort());
        float viewWidth = header.getFloat();
        float viewHeight = header.getFloat();

        require(version == SUPPORTED_VERSION, "version " + version);
        require(bands > 0 && width > 0 && height > 0 && texels <= (long) width * height, "texture size");
        require(data.length >= HEADER_BYTES + 4L * width * height, "data length");
        require(Float.isFinite(viewWidth) && Float.isFinite(viewHeight) && viewWidth > 0 && viewHeight > 0, "viewBox");
        require(bands == index.get("bands").getAsInt()
                && width == index.get("texWidth").getAsInt()
                && height == index.get("texHeight").getAsInt(), "index does not match data header");

        JsonObject fixed = index.getAsJsonObject("fixed");
        float offset = fixed.get("offset").getAsFloat();
        float scale = fixed.get("scale").getAsFloat();
        require(Float.isFinite(offset) && Float.isFinite(scale) && scale > 0, "fixed-point parameters");

        JsonArray layerList = index.getAsJsonArray("layers");
        require(layerList.size() == layerCount, "layer count");
        List<Layer> layers = new ArrayList<>(layerList.size());
        for (JsonElement element : layerList) {
            JsonObject obj = element.getAsJsonObject();
            String name = obj.has("name") ? obj.get("name").getAsString() : "layer";
            int base = obj.get("base").getAsInt();
            int nseg = obj.get("nseg").getAsInt();
            require(base >= 0 && base < texels && base < MAX_BASE && nseg >= 0, "layer range");
            int argb = parseArgb(obj.get("color").getAsString());
            float blur = obj.has("blur") ? Math.max(0f, obj.get("blur").getAsFloat()) : 0f;
            float grain = obj.has("grain") ? Math.max(0f, Math.min(1f, obj.get("grain").getAsFloat())) : 0f;
            JsonArray bounds = obj.getAsJsonArray("bounds");
            require(bounds.size() == 4, "layer bounds");
            layers.add(new Layer(name, base, nseg, argb, blur, grain,
                    bounds.get(0).getAsFloat(), bounds.get(1).getAsFloat(),
                    bounds.get(2).getAsFloat(), bounds.get(3).getAsFloat()));
        }
        return new VectorArtAsset(id, viewWidth, viewHeight, bands, offset, scale, width, height, layers, data);
    }

    private static int parseArgb(String hex) {
        String s = hex.startsWith("#") ? hex.substring(1) : hex;
        if (s.length() == 6) {
            return 0xFF000000 | Integer.parseInt(s, 16);
        }
        if (s.length() == 8) {
            return (int) Long.parseLong(s, 16);
        }
        throw new IllegalArgumentException("Invalid UVA1 ARGB color: " + hex);
    }

    private static void require(boolean ok, String what) {
        if (!ok) {
            throw new IllegalArgumentException("Invalid UVA1 vector art: " + what);
        }
    }

    /** Uploads the RGBA8 data texture on first render-thread use; returns -1 if unavailable. */
    public int textureId() {
        RenderSystem.assertOnRenderThread();
        if (texture != null) {
            return texture.getId();
        }
        byte[] bytes = data;
        if (bytes == null) {
            return -1;
        }
        data = null;
        NativeImage image = null;
        try {
            image = new NativeImage(NativeImage.Format.RGBA, texWidth, texHeight, false);
            ByteBuffer texels = ByteBuffer.wrap(bytes, HEADER_BYTES, 4 * texWidth * texHeight)
                    .order(ByteOrder.LITTLE_ENDIAN);
            for (int y = 0; y < texHeight; y++) {
                for (int x = 0; x < texWidth; x++) {
                    image.setPixelRGBA(x, y, texels.getInt());
                }
            }
            texture = new DynamicTexture(image);
            image = null;
            return texture.getId();
        } catch (RuntimeException exception) {
            if (image != null) {
                image.close();
            }
            LogUtils.getLogger().warn("Vector art {} data texture unavailable", id, exception);
            return -1;
        }
    }

    /** Releases GPU texture and cached bytes on resource reload. Render thread only. */
    void close() {
        RenderSystem.assertOnRenderThread();
        data = null;
        if (texture != null) {
            texture.close();
            texture = null;
        }
    }

    public ResourceLocation id() {
        return id;
    }

    public float viewWidth() {
        return viewWidth;
    }

    public float viewHeight() {
        return viewHeight;
    }

    public float aspect() {
        return viewWidth / viewHeight;
    }

    public int bands() {
        return bands;
    }

    public float fixedOffset() {
        return fixedOffset;
    }

    public float fixedScale() {
        return fixedScale;
    }

    public List<Layer> layers() {
        return layers;
    }
}
