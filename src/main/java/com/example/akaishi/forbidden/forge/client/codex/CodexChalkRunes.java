package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.table.ReworkGlyphs;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
final class CodexChalkRunes {
    private record Rune(int width, int height, List<CodexPageIcons.Run> runs) {}
    private static final List<Integer> CODEPOINTS = ReworkGlyphs.all().values().stream().sorted().toList();
    private static Map<Integer, Rune> runes = Map.of();

    private CodexChalkRunes() {}

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) CodexChalkRunes::reload);
    }

    private static void reload(ResourceManager resources) {
        Map<Integer, Rune> loaded = new HashMap<>();
        var font = ReworkGlyphs.FONT;
        var definition = new ResourceLocation(font.getNamespace(), "font/" + font.getPath() + ".json");
        try (var reader = resources.openAsReader(definition)) {
            var providers = GsonHelper.getAsJsonArray(JsonParser.parseReader(reader).getAsJsonObject(), "providers");
            for (var value : providers) {
                var provider = value.getAsJsonObject();
                if (!GsonHelper.getAsString(provider, "type").equals("bitmap")) continue;
                var file = new ResourceLocation(GsonHelper.getAsString(provider, "file"));
                var texture = new ResourceLocation(file.getNamespace(), "textures/" + file.getPath());
                var rows = GsonHelper.getAsJsonArray(provider, "chars");
                if (rows.isEmpty()) throw new IOException("Empty rune font grid");
                int columns = rows.get(0).getAsString().codePointCount(0, rows.get(0).getAsString().length());
                try (var input = resources.open(texture); var image = NativeImage.read(input)) {
                    if (columns == 0 || image.getWidth() % columns != 0
                            || image.getHeight() % rows.size() != 0) throw new IOException("Invalid rune font grid");
                    int width = image.getWidth() / columns;
                    int height = image.getHeight() / rows.size();
                    for (int row = 0; row < rows.size(); row++) {
                        int[] codepoints = rows.get(row).getAsString().codePoints().toArray();
                        if (codepoints.length != columns) throw new IOException("Uneven rune font rows");
                        for (int column = 0; column < columns; column++) {
                            if (!ReworkGlyphs.all().containsValue(codepoints[column])) continue;
                            int[] pixels = new int[width * height];
                            for (int y = 0; y < height; y++) {
                                for (int x = 0; x < width; x++) {
                                    pixels[y * width + x] = image.getPixelRGBA(column * width + x, row * height + y)
                                            & 0xff000000 | 0x00ffffff;
                                }
                            }
                            loaded.put(codepoints[column], new Rune(width, height, CodexPageIcons.colorRuns(pixels, width, height)));
                        }
                    }
                }
            }
            runes = Map.copyOf(loaded);
        } catch (IOException | RuntimeException error) {
            runes = Map.of();
            LogUtils.getLogger().warn("Could not load codex chalk runes from {}", definition, error);
        }
    }

    static void draw(CodexHeldPages.Page page, int dx, int dz, float x, float y, float size, int color) {
        int codepoint = CODEPOINTS.get(Math.floorMod(dx * 17 + dz * 31, CODEPOINTS.size()));
        var rune = runes.get(codepoint);
        if (rune == null) return;
        float unit = size / Math.max(rune.width(), rune.height());
        float left = x - rune.width() * unit / 2;
        float top = y - rune.height() * unit / 2;
        for (var run : rune.runs()) {
            int alpha = (run.color() >>> 24) * (color >>> 24) / 255;
            page.box(left + run.x() * unit, top + run.y() * unit,
                    left + run.end() * unit, top + (run.y() + 1) * unit, alpha << 24 | color & 0x00ffffff);
        }
    }
}
