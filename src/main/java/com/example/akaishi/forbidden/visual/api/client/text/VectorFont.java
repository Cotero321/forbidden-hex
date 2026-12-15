package com.example.akaishi.forbidden.visual.api.client.text;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * One vector font in the UVG1 format: exact quadratic outlines packed into an RGBA8 data texture, plus per-glyph
 * metrics.
 *
 * <p>Font units grow upward; the em box is {@link #em()} units wide, the line top is at {@link #ascent()} and the line
 * bottom at {@code -descent()}. Outlines are y-monotonic quadratic segments indexed by {@link #bands()} horizontal bands
 * over {@code [bandY0, bandY1)}, and are filled with the nonzero rule, so overlapping strokes union. The data texture
 * is uploaded on the render thread the first time it is needed; until then the font only holds the packed bytes.
 */
public final class VectorFont {
    /** Bytes before the texel data: magic, version, bands, glyph count, texel count, width, height, band range. */
    public static final int HEADER_BYTES = 28;
    /** Advance in em for code points the font lacks. */
    public static final float MISSING_ADVANCE = 0.5f;
    /** Version 1: references in packing order. Version 2: each band's references sorted by segment max x, descending. */
    private static final int MIN_VERSION = 1;
    private static final int MAX_VERSION = 2;
    /** Glyph base texels must fit 22 bits; the vertex format keeps the upper bits for blur level and flags. */
    public static final int MAX_BASE = 1 << 22;

    /**
     * Glyph metrics in font units. {@code base} is the glyph's first data texel; {@code strokeStarts} holds the index
     * of the first segment of each stroke in writing order (one entry when the font has merged outlines only).
     */
    public record Glyph(int codepoint, int base, int segments, float advance, float minX, float minY, float maxX,
                        float maxY, int[] strokeStarts) {
        public boolean visible() {
            return segments > 0 && maxX > minX && maxY > minY;
        }
    }

    private final ResourceLocation id;
    private final int bands;
    private final float bandY0;
    private final float bandY1;
    private final float em;
    private final float ascent;
    private final float descent;
    private final float fixedOffset;
    private final float fixedScale;
    private final int texWidth;
    private final int texHeight;
    private final Int2ObjectMap<Glyph> glyphs;
    private final boolean sortedBands;
    private byte[] data;
    private DynamicTexture texture;

    private VectorFont(ResourceLocation id, int bands, float bandY0, float bandY1, float em, float ascent,
                       float descent, float fixedOffset, float fixedScale, int texWidth, int texHeight,
                       Int2ObjectMap<Glyph> glyphs, boolean sortedBands, byte[] data) {
        this.id = id;
        this.sortedBands = sortedBands;
        this.bands = bands;
        this.bandY0 = bandY0;
        this.bandY1 = bandY1;
        this.em = em;
        this.ascent = ascent;
        this.descent = descent;
        this.fixedOffset = fixedOffset;
        this.fixedScale = fixedScale;
        this.texWidth = texWidth;
        this.texHeight = texHeight;
        this.glyphs = glyphs;
        this.data = data;
    }

    /** Parses the index JSON and the binary data file; throws when either is malformed or they disagree. */
    public static VectorFont parse(ResourceLocation id, JsonObject index, byte[] data) {
        require(index.has("format") && "UVG1".equals(index.get("format").getAsString()), "index format");
        require(data.length >= HEADER_BYTES, "header");
        ByteBuffer header = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4];
        header.get(magic);
        require("UVG1".equals(new String(magic, StandardCharsets.US_ASCII)), "magic");
        int version = Short.toUnsignedInt(header.getShort());
        int bands = Short.toUnsignedInt(header.getShort());
        long count = Integer.toUnsignedLong(header.getInt());
        long texels = Integer.toUnsignedLong(header.getInt());
        int width = Short.toUnsignedInt(header.getShort());
        int height = Short.toUnsignedInt(header.getShort());
        float y0 = header.getFloat();
        float y1 = header.getFloat();
        require(version >= MIN_VERSION && version <= MAX_VERSION, "version " + version);
        require(bands > 0 && width > 0 && height > 0 && texels <= (long) width * height, "texture size");
        require(data.length >= HEADER_BYTES + 4L * width * height, "data length");
        require(y1 > y0, "band range");
        require(bands == index.get("bands").getAsInt() && width == index.get("texWidth").getAsInt()
                && height == index.get("texHeight").getAsInt(), "index does not match data header");
        JsonObject fixed = index.getAsJsonObject("fixed");
        float offset = fixed.get("offset").getAsFloat();
        float scale = fixed.get("scale").getAsFloat();
        float em = index.get("em").getAsFloat();
        float ascent = index.get("ascent").getAsFloat();
        float descent = index.get("descent").getAsFloat();
        require(scale > 0 && em > 0 && ascent > 0 && descent >= 0, "metrics");
        JsonArray list = index.getAsJsonArray("glyphs");
        require(list.size() == count, "glyph count");
        Int2ObjectMap<Glyph> glyphs = new Int2ObjectOpenHashMap<>(list.size());
        for (JsonElement element : list) {
            JsonObject g = element.getAsJsonObject();
            int cp = g.get("cp").getAsInt();
            int base = g.get("base").getAsInt();
            int segments = g.get("nseg").getAsInt();
            require(base >= 0 && base < texels && base < MAX_BASE && segments >= 0, "glyph range");
            JsonArray bounds = g.getAsJsonArray("bounds");
            JsonArray strokes = g.has("strokeStarts") ? g.getAsJsonArray("strokeStarts") : null;
            int[] starts = strokes == null ? new int[] {0} : new int[strokes.size()];
            for (int i = 0; strokes != null && i < starts.length; i++) {
                starts[i] = strokes.get(i).getAsInt();
            }
            glyphs.put(cp, new Glyph(cp, base, segments, g.get("advance").getAsFloat(), bounds.get(0).getAsFloat(),
                    bounds.get(1).getAsFloat(), bounds.get(2).getAsFloat(), bounds.get(3).getAsFloat(), starts));
        }
        return new VectorFont(id, bands, y0, y1, em, ascent, descent, offset, scale, width, height, glyphs,
                version >= 2, data);
    }

    private static void require(boolean ok, String what) {
        if (!ok) {
            throw new IllegalArgumentException("Invalid UVG1 font: " + what);
        }
    }

    /**
     * Data texture id, uploaded on first use (nearest filtering, no mipmaps); -1 when the upload failed or the font was
     * closed. Render thread only.
     */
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
            LogUtils.getLogger().warn("Vector font {} data texture unavailable; callers use vanilla text", id, exception);
            return -1;
        }
    }

    /** Releases the data texture and packed bytes. Render thread only. */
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

    public int bands() {
        return bands;
    }

    public float bandY0() {
        return bandY0;
    }

    public float bandY1() {
        return bandY1;
    }

    /** True when each band's references are sorted by segment max x, descending (format version 2). */
    public boolean sortedBands() {
        return sortedBands;
    }

    /** Font units per em. */
    public float em() {
        return em;
    }

    /** Line top above the font origin, in font units. */
    public float ascent() {
        return ascent;
    }

    /** Line bottom below the font origin, in font units. */
    public float descent() {
        return descent;
    }

    /** Fixed-point decode: {@code value = stored / fixedScale - fixedOffset}. */
    public float fixedOffset() {
        return fixedOffset;
    }

    public float fixedScale() {
        return fixedScale;
    }

    /** Glyph for a code point, or null when the font lacks it. */
    public Glyph glyph(int codepoint) {
        return glyphs.get(codepoint);
    }

    public boolean has(int codepoint) {
        return glyphs.containsKey(codepoint);
    }

    /** Advance in em; {@link #MISSING_ADVANCE} for absent code points. */
    public float advance(int codepoint) {
        Glyph glyph = glyphs.get(codepoint);
        return glyph == null ? MISSING_ADVANCE : glyph.advance() / em;
    }

    /** Width of a string at {@code size} units per em. */
    public float width(String text, float size) {
        return (float) text.codePoints().mapToDouble(this::advance).sum() * size;
    }

    /**
     * True when every code point has a glyph and uses the default font style; text styled with another font (rune or
     * alt fonts) is not this font's to draw, so callers keep their vanilla path for it.
     */
    public boolean covers(FormattedCharSequence text) {
        boolean[] ok = {true};
        text.accept((index, style, cp) -> {
            ok[0] = glyphs.containsKey(cp) && Style.DEFAULT_FONT.equals(style.getFont());
            return ok[0];
        });
        return ok[0];
    }

    public int glyphCount() {
        return glyphs.size();
    }
}
