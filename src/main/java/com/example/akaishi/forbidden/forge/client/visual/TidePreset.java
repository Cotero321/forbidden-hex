package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.visual.api.timeline.FxCurve;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.LinkOption;
import java.util.List;

/** Development-only. Validate the complete edit before replacing the active document. */
record TidePreset(int layers, int tint, int size, int lift, int gain, int crest, int fall, int seed) {
    static final int ALL = 127;
    private static final int[] COLORS = {0x58e9ff, 0xff9776, 0xab95ff, 0x74ffb0};
    static final TidePreset DEFAULT = new TidePreset(ALL, 0, 100, 100, 100, 100, 35, 73);
    private static final List<String> FIELDS = List.of("schema", "layers", "tint", "size", "lift", "gain", "crest", "fall", "seed");

    TidePreset {
        if (layers < 0 || layers > ALL || tint < 0 || tint >= COLORS.length || size < 40 || size > 160 ||
                lift < 0 || lift > 200 || gain < 0 || gain > 150 || crest < 0 || crest > 150 ||
                fall < 0 || fall > 150 || seed < 0 || seed > 9999) throw new IllegalArgumentException("Invalid edit");
    }

    int color() { return COLORS[tint]; }
    float scale() { return size * .01f; }
    boolean visible(int layer) { return (layers & (1 << layer)) != 0; }
    TidePreset mask(int mask) { return new TidePreset(mask, tint, size, lift, gain, crest, fall, seed); }

    TidePreset edit(int row, int delta) {
        int[] data = {tint, size, lift, gain, crest, fall, seed};
        int[] limits = {3, 160, 200, 150, 150, 150, 9999};
        int value = data[row] + delta * (row == 0 || row == 6 ? 1 : 5);
        data[row] = row == 0 ? Math.floorMod(value, COLORS.length)
                : Math.min(limits[row], Math.max(row == 1 ? 40 : 0, value));
        return new TidePreset(layers, data[0], data[1], data[2], data[3], data[4], data[5], data[6]);
    }

    TidePreset curveKey(int key, int value) {
        return switch (key) {
            case 0 -> new TidePreset(layers, tint, size, lift, gain, value, fall, seed);
            case 1 -> new TidePreset(layers, tint, size, lift, gain, crest, value, seed);
            default -> throw new IllegalArgumentException("Unknown keyframe");
        };
    }

    int value(int row) {
        return switch (row) {
            case 0 -> tint;
            case 1 -> size;
            case 2 -> lift;
            case 3 -> gain;
            case 4 -> crest;
            case 5 -> fall;
            case 6 -> seed;
            default -> throw new IllegalArgumentException("Unknown parameter");
        };
    }

    TidePreset withValue(int row, int value) {
        return switch (row) {
            case 0 -> new TidePreset(layers, value, size, lift, gain, crest, fall, seed);
            case 1 -> new TidePreset(layers, tint, value, lift, gain, crest, fall, seed);
            case 2 -> new TidePreset(layers, tint, size, value, gain, crest, fall, seed);
            case 3 -> new TidePreset(layers, tint, size, lift, value, crest, fall, seed);
            case 4 -> new TidePreset(layers, tint, size, lift, gain, value, fall, seed);
            case 5 -> new TidePreset(layers, tint, size, lift, gain, crest, value, seed);
            case 6 -> new TidePreset(layers, tint, size, lift, gain, crest, fall, value);
            default -> throw new IllegalArgumentException("Unknown parameter");
        };
    }

    FxCurve energy() {
        return FxCurve.of(new FxCurve.Key(0, 0), new FxCurve.Key(17, .72f), new FxCurve.Key(22, .96f),
                new FxCurve.Key(29, .58f), new FxCurve.Key(41, .68f), new FxCurve.Key(43, crest * .01f),
                new FxCurve.Key(60, fall * .01f), new FxCurve.Key(100, 0));
    }

    private static Path path() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("fh-star-tide.json");
    }

    void save() throws IOException {
        JsonObject doc = new JsonObject();
        int[] values = {1, layers, tint, size, lift, gain, crest, fall, seed};
        for (int i = 0; i < values.length; i++) doc.addProperty(FIELDS.get(i), values[i]);
        Path file = path();
        Path temp = Files.createTempFile(file.getParent(), "tide-", ".tmp");
        try {
            Files.writeString(temp, doc + "\n");
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static TidePreset load() throws IOException {
        Path file = path();
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 4096)
            throw new IOException("Missing or oversized preset");
        String data = Files.readString(file);
        if (!data.matches("[a-z0-9\\s{},\":]+") || data.chars().filter(c -> c == '{').count() != 1)
            throw new IOException("Expected a flat numeric preset");
        JsonObject doc = JsonParser.parseString(data).getAsJsonObject();
        if (doc.size() != FIELDS.size() || data.chars().filter(c -> c == ':').count() != FIELDS.size())
            throw new IOException("Wrong fields");
        int[] v = new int[FIELDS.size()];
        for (int i = 0; i < v.length; i++) {
            var e = doc.get(FIELDS.get(i));
            if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber())
                throw new IOException("Expected an integer");
            v[i] = Integer.parseInt(e.getAsString());
        }
        if (v[0] != 1) throw new IOException("Unsupported version");
        return new TidePreset(v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8]);
    }
}
