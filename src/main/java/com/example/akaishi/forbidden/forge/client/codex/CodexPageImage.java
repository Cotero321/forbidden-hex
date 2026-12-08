package com.example.akaishi.forbidden.forge.client.codex;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;

/** A pack illustration on the held page. Only immutable vector runs survive resource loading. */
final class CodexPageImage {
    private static final int MAX_FILE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_SOURCE_EDGE = 4096;
    private static final int MAX_SOURCE_PIXELS = 4 * 1024 * 1024;
    private static final int SAMPLE_EDGE = 64;
    private static final int MAX_RUNS = 1024;

    private final float aspect;
    private final int columns;
    private final int rows;
    private final List<CodexPageIcons.Run> runs;

    private CodexPageImage(float aspect, int columns, int rows, List<CodexPageIcons.Run> runs) {
        this.aspect = aspect;
        this.columns = columns;
        this.rows = rows;
        this.runs = runs;
    }

    static CodexPageImage load(ResourceManager resources, ResourceLocation location) throws IOException {
        byte[] png;
        try (var input = resources.open(location)) {
            png = input.readNBytes(MAX_FILE_BYTES + 1);
        }
        if (png.length > MAX_FILE_BYTES) throw new IOException("Oversized codex image: " + location);
        // Check IHDR before asking the native decoder to allocate the full RGBA buffer.
        var header = ByteBuffer.wrap(png);
        if (png.length < 33 || header.getLong() != 0x89504E470D0A1A0AL
                || header.getInt() != 13 || header.getInt() != 0x49484452) {
            throw new IOException("Invalid codex PNG header: " + location);
        }
        int width = header.getInt();
        int height = header.getInt();
        if (width < 1 || height < 1 || width > MAX_SOURCE_EDGE || height > MAX_SOURCE_EDGE
                || (long) width * height > MAX_SOURCE_PIXELS) {
            throw new IOException("Unsupported codex PNG dimensions " + width + "x" + height + ": " + location);
        }
        try (var image = NativeImage.read(NativeImage.Format.RGBA, new ByteArrayInputStream(png))) {
            var detail = sample(image, SAMPLE_EDGE);
            return detail.runs.size() <= MAX_RUNS ? detail : sample(image, SAMPLE_EDGE / 2);
        }
    }

    private static CodexPageImage sample(NativeImage image, int edge) {
        int width = image.getWidth();
        int height = image.getHeight();
        float ratio = Math.min(1f, (float) edge / Math.max(width, height));
        int columns = Math.max(1, Math.round(width * ratio));
        int rows = Math.max(1, Math.round(height * ratio));
        int[] pixels = new int[columns * rows];
        for (int y = 0; y < rows; y++) {
            int top = y * height / rows;
            int bottom = (y + 1) * height / rows;
            for (int x = 0; x < columns; x++) {
                pixels[y * columns + x] = averageColor(image, x * width / columns, top,
                        (x + 1) * width / columns, bottom);
            }
        }
        return new CodexPageImage((float) width / height, columns, rows, CodexPageIcons.colorRuns(pixels, columns, rows));
    }

    /** Preserve transparent edges without leaking the RGB of fully transparent source pixels into the page. */
    private static int averageColor(NativeImage image, int left, int top, int right, int bottom) {
        long alpha = 0, red = 0, green = 0, blue = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int pixel = image.getPixelRGBA(x, y);
                int a = pixel >>> 24;
                alpha += a;
                red += (pixel & 255) * a;
                green += (pixel >>> 8 & 255) * a;
                blue += (pixel >>> 16 & 255) * a;
            }
        }
        if (alpha == 0) return 0;
        int count = (right - left) * (bottom - top);
        int a = (int) ((alpha + count / 2) / count);
        int r = (int) ((red + alpha / 2) / alpha);
        int g = (int) ((green + alpha / 2) / alpha);
        int b = (int) ((blue + alpha / 2) / alpha);
        return a << 24 | r << 16 | g << 8 | b;
    }

    void draw(CodexHeldPages.Page page, float x, float y, float width, float height) {
        float drawWidth = Math.min(width, height * aspect);
        float drawHeight = drawWidth / aspect;
        float left = x + (width - drawWidth) / 2;
        float top = y + (height - drawHeight) / 2;
        float dx = drawWidth / columns;
        float dy = drawHeight / rows;
        for (var run : runs) {
            page.box(left + run.x() * dx, top + run.y() * dy,
                    left + run.end() * dx, top + (run.y() + 1) * dy, run.color());
        }
    }
}
