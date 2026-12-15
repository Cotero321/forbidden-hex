package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.mojang.logging.LogUtils;
import com.example.akaishi.forbidden.visual.api.client.text.VectorText;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Index the resource pack's Unifont on reload, then trace horizontal contours only for requested glyphs. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
final class CodexSupplementalGlyphs extends SimplePreparableReloadListener<List<CodexSupplementalGlyphs.HexFile>> {
    private static final ResourceLocation UNIFONT = ResourceLocation.withDefaultNamespace("font/unifont.zip");
    private static final int MAX_HEX_BYTES = 16 * 1024 * 1024;
    private static final Glyph MISSING = new Glyph(0, new short[0]);
    private static List<HexFile> files = List.of();
    private static final Int2ObjectOpenHashMap<Glyph> cache = new Int2ObjectOpenHashMap<>();

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new CodexSupplementalGlyphs());
    }

    @Override
    protected List<HexFile> prepare(ResourceManager resources, ProfilerFiller profiler) {
        List<HexFile> result = new ArrayList<>();
        int remaining = MAX_HEX_BYTES;
        try (var zip = new ZipInputStream(resources.open(UNIFONT))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                if (entry.isDirectory() || !entry.getName().endsWith(".hex")) continue;
                byte[] hex = zip.readNBytes(remaining + 1);
                if (hex.length > remaining) throw new IOException("Unihex data exceeds " + MAX_HEX_BYTES + " bytes");
                remaining -= hex.length;
                result.add(HexFile.index(hex));
            }
        } catch (IOException error) {
            LogUtils.getLogger().warn("Could not load supplemental codex font {}", UNIFONT, error);
        }
        return result;
    }

    @Override
    protected void apply(List<HexFile> prepared, ResourceManager resources, ProfilerFiller profiler) {
        files = prepared;
        cache.clear();
    }

    static boolean draw(VectorText.Sink sink, Matrix4f pose, int codepoint, float x, float y,
                        float cell, float size, int argb) {
        Glyph glyph = cache.get(codepoint);
        if (glyph == null) {
            glyph = MISSING;
            for (int i = files.size() - 1; i >= 0 && glyph == MISSING; i--) {
                glyph = files.get(i).glyph(codepoint);
            }
            cache.put(codepoint, glyph);
        }
        if (glyph == MISSING) return false;
        float unit = Math.min(size / 16, cell / glyph.width);
        float left = x + (cell - glyph.width * unit) / 2;
        float top = y + (size - 16 * unit) / 2;
        for (short run : glyph.runs) {
            float rowY = top + (run >>> 10) * unit;
            int start = run >> 5 & 31;
            int end = (run & 31) + 1;
            sink.rect(pose, left + start * unit, rowY, left + end * unit, rowY + unit, argb);
        }
        return true;
    }

    private record Glyph(int width, short[] runs) {}

    /** The value indexes the ASCII payload in place. Two low bits encode widths of 8, 16, 24 or 32 pixels. */
    record HexFile(byte[] data, Int2IntOpenHashMap offsets) {
        static HexFile index(byte[] data) {
            var offsets = new Int2IntOpenHashMap();
            for (int start = 0; start < data.length;) {
                int stop = start;
                while (stop < data.length && data[stop] != '\n') stop++;
                int end = stop > start && data[stop - 1] == '\r' ? stop - 1 : stop;
                int colon = start;
                int codepoint = 0;
                while (colon < end && colon - start < 6 && HexFormat.isHexDigit(data[colon])) {
                    codepoint = codepoint * 16 + HexFormat.fromHexDigit(data[colon++]);
                }
                int digits = end - colon - 1;
                if (colon - start >= 4 && Character.isValidCodePoint(codepoint) && colon < end
                        && data[colon] == ':' && digits >= 32 && digits <= 128 && digits % 32 == 0) {
                    offsets.put(codepoint, (colon + 1) * 4 + digits / 32 - 1);
                }
                start = stop + 1;
            }
            return new HexFile(data, offsets);
        }

        Glyph glyph(int codepoint) {
            int entry = offsets.getOrDefault(codepoint, -1);
            if (entry < 0) return MISSING;
            int cursor = entry >>> 2;
            int width = ((entry & 3) + 1) * 8;
            var runs = new ShortArrayList();
            for (int row = 0; row < 16; row++) {
                int bits = 0;
                for (int nibble = 0; nibble < width / 4; nibble++) {
                    byte digit = data[cursor++];
                    if (!HexFormat.isHexDigit(digit)) return MISSING;
                    bits = bits << 4 | HexFormat.fromHexDigit(digit);
                }
                for (int column = 0; column < width;) {
                    if ((bits & 1 << (width - column - 1)) == 0) {
                        column++;
                        continue;
                    }
                    int start = column++;
                    while (column < width && (bits & 1 << (width - column - 1)) != 0) column++;
                    runs.add((short) (row << 10 | start << 5 | (column - 1)));
                }
            }
            return new Glyph(width, runs.toShortArray());
        }
    }
}
