package com.example.akaishi.forbidden.visual.api.effect;

import com.example.akaishi.forbidden.visual.api.emission.EmissionSchedule;
import com.google.gson.JsonArray;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validated, resource-pack authored visual effect. This document describes presentation only. It cannot
 * execute code, alter gameplay, register renderers, select arbitrary shader programs, or retain world objects.
 */
public final class VisualEffectAsset {
    public static final String SCHEMA = "forbidden_hex.visual_effect";
    public static final int VERSION = 1;
    public static final int MAX_DURATION_TICKS = 1200;
    public static final int MAX_LAYERS = 24;
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]{1,40}");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final Pattern PNG_DATA = Pattern.compile("data:image/png;base64,[A-Za-z0-9+/]+={0,2}");
    private static final List<String> ROOT_FIELDS = List.of(
            "schema", "version", "id", "name", "duration_ticks", "seed", "brief", "beats", "layers");
    private static final List<String> COMMON_FIELDS = List.of(
            "id", "name", "kind", "visible", "start_tick", "duration_ticks", "color", "accent", "glow", "keys");

    public enum Kind { PROJECTILE, BEAM, RING, BURST, EMITTER, SHEET, FLOW, MESH, DECAL }

    public record Beat(int tick, String label, String note) { }

    public record Key(float at, float scale, float alpha, Vec3 offset, float spin, String ease) { }

    public static final class Layer {
        private final String id;
        private final String name;
        private final Kind kind;
        private final boolean visible;
        private final int startTick;
        private final int durationTicks;
        private final int color;
        private final int accent;
        private final float glow;
        private final List<Key> keys;
        private final JsonObject values;
        private final Map<String, Float> energy;
        private final int[] frameEnds;
        private final int[] frameCells;
        private final long[] birthOffsets;
        private ResourceLocation texture;
        private int imageWidth;
        private int imageHeight;

        private Layer(String id, String name, Kind kind, boolean visible, int startTick, int durationTicks,
                      int color, int accent, float glow, List<Key> keys, JsonObject values, int seed) {
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.visible = visible;
            this.startTick = startTick;
            this.durationTicks = durationTicks;
            this.color = color;
            this.accent = accent;
            this.glow = glow;
            this.keys = List.copyOf(keys);
            this.values = values.deepCopy();
            Map<String, Float> overrides = new LinkedHashMap<>();
            if (values.has("energy") && !values.get("energy").isJsonNull()) {
                values.getAsJsonObject("energy").entrySet().forEach(e -> overrides.put(e.getKey(), e.getValue().getAsFloat()));
            }
            energy = Map.copyOf(overrides);
            JsonArray timing = kind == Kind.SHEET ? values.getAsJsonArray("timing") : new JsonArray();
            frameEnds = new int[timing.size()];
            frameCells = new int[timing.size()];
            int elapsed = 0;
            for (int i = 0; i < timing.size(); i++) {
                var pair = timing.get(i).getAsJsonArray();
                frameCells[i] = pair.get(0).getAsInt();
                frameEnds[i] = elapsed += pair.get(1).getAsInt();
            }
            birthOffsets = kind == Kind.EMITTER ? compileBirths(this, seed) : null;
        }

        public String id() { return id; }
        public String name() { return name; }
        public Kind kind() { return kind; }
        public boolean visible() { return visible; }
        public int startTick() { return startTick; }
        public int durationTicks() { return durationTicks; }
        public int endTick() { return startTick + durationTicks; }
        public int color() { return color; }
        public int accent() { return accent; }
        public float glow() { return glow; }
        public List<Key> keys() { return keys; }
        public JsonObject values() { return values.deepCopy(); }
        public ResourceLocation texture() { return texture; }
        public int imageWidth() { return imageWidth; }
        public int imageHeight() { return imageHeight; }

        public float number(String field) { return values.get(field).getAsFloat(); }
        public int integer(String field) { return values.get(field).getAsInt(); }
        public boolean flag(String field) { return values.get(field).getAsBoolean(); }
        public String text(String field) { return values.get(field).getAsString(); }
        public Vec3 vector(String field) {
            return vector3(values.get(field), field, field.equals("rotation") ? 360f : 64f);
        }
        public Map<String, Float> energy() { return energy; }
        public int lifetime() { return Math.min(durationTicks, integer("lifetime")); }
        public int emissionTicks() { return birthOffsets.length - 1; }
        public long birthOffset(int tick) { return birthOffsets[tick]; }

        /** The atlas clock is shared only within this scene. A negative cell means playback ended. */
        public int frameCell(float localTick, float sceneTick) {
            double age = text("clock").equals("atlas") ? sceneTick : localTick;
            if (!(age >= 0) || !Double.isFinite(age)) return -1;
            boolean loop = flag("repeat");
            if (frameEnds.length == 0) {
                int frame = (int) Math.floor(age * number("fps") / 20d + 1e-9);
                int count = integer("frames");
                if (loop) return frame % count;
                return frame >= count && flag("stop") ? -1 : Math.min(frame, count - 1);
            }
            int length = frameEnds[frameEnds.length - 1];
            double ms = age * 50d;
            if (loop) ms %= length;
            else if (ms >= length && flag("stop")) return -1;
            int low = 0, high = frameEnds.length - 1;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (ms >= frameEnds[mid]) low = mid + 1;
                else high = mid;
            }
            return frameCells[low];
        }

        /** Evaluate the editor's normalized per-layer keys without advancing any state. */
        public Sample sample(float localTick) {
            if (keys.isEmpty()) return Sample.IDENTITY;
            float f = clamp(localTick / durationTicks, 0f, 1f);
            Key first = keys.get(0);
            if (f <= first.at()) return new Sample(first.scale(), first.alpha(), first.offset(), first.spin());
            for (int i = 1; i < keys.size(); i++) {
                Key a = keys.get(i - 1), b = keys.get(i);
                if (f > b.at()) continue;
                if (f == b.at()) return new Sample(b.scale(), b.alpha(), b.offset(), b.spin());
                float x = (f - a.at()) / (b.at() - a.at());
                float t = switch (a.ease()) {
                    case "out" -> 1f - (1f - x) * (1f - x);
                    case "smooth" -> x * x * (3f - 2f * x);
                    case "hold" -> 0f;
                    default -> x;
                };
                return new Sample(lerp(a.scale(), b.scale(), t), lerp(a.alpha(), b.alpha(), t),
                        a.offset().lerp(b.offset(), t), lerp(a.spin(), b.spin(), t));
            }
            Key last = keys.get(keys.size() - 1);
            return new Sample(last.scale(), last.alpha(), last.offset(), last.spin());
        }

        /** Bind a decoded image once during a client resource reload, then discard its Base64 copy. */
        public void bindTexture(ResourceLocation id, int width, int height) {
            this.texture = id;
            this.imageWidth = width;
            this.imageHeight = height;
            values.addProperty("image", "");
        }
    }

    public record Sample(float scale, float alpha, Vec3 offset, float spin) {
        private static final Sample IDENTITY = new Sample(1f, 1f, Vec3.ZERO, 0f);
    }

    private final ResourceLocation id;
    private final String name;
    private final String brief;
    private final int durationTicks;
    private final int seed;
    private final List<Beat> beats;
    private final List<Layer> layers;
    private final long scheduleWork;

    private VisualEffectAsset(ResourceLocation id, String name, String brief, int durationTicks, int seed,
                              List<Beat> beats, List<Layer> layers, long scheduleWork) {
        this.id = id;
        this.name = name;
        this.brief = brief;
        this.durationTicks = durationTicks;
        this.seed = seed;
        this.beats = List.copyOf(beats);
        this.layers = List.copyOf(layers);
        this.scheduleWork = scheduleWork;
    }

    public ResourceLocation id() { return id; }
    public String name() { return name; }
    public String brief() { return brief; }
    public int durationTicks() { return durationTicks; }
    public int seed() { return seed; }
    public List<Beat> beats() { return beats; }
    public List<Layer> layers() { return layers; }
    public long scheduleWork() { return scheduleWork; }

    public static VisualEffectAsset parse(ResourceLocation resourceId, JsonObject document) {
        fields(document, ROOT_FIELDS, "effect asset");
        if (!SCHEMA.equals(string(document, "schema"))) throw invalid("Wrong effect schema");
        if (integer(document, "version", 1, VERSION) != VERSION) throw invalid("Unsupported effect version");
        ResourceLocation declared = ResourceLocation.tryParse(string(document, "id"));
        if (!resourceId.equals(declared)) throw invalid("Asset id must match its resource path " + resourceId);
        String name = visibleText(string(document, "name"), 80, "name");
        String brief = string(document, "brief");
        if (brief.length() > 2000) throw invalid("brief exceeds 2000 characters");
        int duration = integer(document, "duration_ticks", 1, MAX_DURATION_TICKS);
        int seed = integer(document, "seed", 0, 999999);
        List<Beat> beats = parseBeats(document.get("beats"), duration);
        JsonArray rawLayers = array(document, "layers");
        if (rawLayers.isEmpty() || rawLayers.size() > MAX_LAYERS) throw invalid("Expected 1.." + MAX_LAYERS + " layers");
        List<Layer> layers = new ArrayList<>(rawLayers.size());
        Set<String> ids = new HashSet<>();
        long scheduleWork = 0;
        for (JsonElement element : rawLayers) {
            if (!element.isJsonObject()) throw invalid("Each layer must be an object");
            JsonObject raw = element.getAsJsonObject();
            if ("emitter".equalsIgnoreCase(string(raw, "kind")) && raw.has("emission")
                    && raw.get("emission").isJsonObject()) {
                JsonObject plan = raw.getAsJsonObject("emission");
                scheduleWork += (long) integer(plan, "emitters", 1, 64) * (1 + array(plan, "bursts").size())
                        * integer(raw, "duration_ticks", 1, duration);
                if (scheduleWork > 100_000) throw invalid("Emitter schedule work exceeds per-asset limit");
            }
            Layer layer = parseLayer(raw, duration, seed);
            if (!ids.add(layer.id())) throw invalid("Duplicate layer id " + layer.id());
            layers.add(layer);
        }
        for (Layer layer : layers) {
            if (layer.values.has("follow")) {
                String follow = layer.text("follow");
                if (!follow.isEmpty()) {
                    Layer parent = layers.stream().filter(candidate -> candidate.id().equals(follow)).findFirst().orElse(null);
                    if (parent == null || (parent.kind() != Kind.PROJECTILE && parent.kind() != Kind.BEAM))
                        throw invalid("Invalid follow reference on " + layer.id());
                    if (parent == layer) throw invalid("A layer cannot follow itself");
                }
            }
            if (layer.kind() == Kind.EMITTER && !layer.text("sprite").isEmpty()) {
                Layer sprite = layers.stream().filter(candidate -> candidate.id().equals(layer.text("sprite"))).findFirst().orElse(null);
                if (sprite == null || sprite.kind() != Kind.SHEET) throw invalid("Invalid sprite reference on " + layer.id());
            }
        }
        return new VisualEffectAsset(resourceId, name, brief, duration, seed, beats, layers, scheduleWork);
    }

    private static Layer parseLayer(JsonObject raw, int sceneDuration, int seed) {
        String id = string(raw, "id");
        if (!ID.matcher(id).matches()) throw invalid("Invalid layer id " + id);
        String name = visibleText(string(raw, "name"), 80, "layer name");
        Kind kind;
        try { kind = Kind.valueOf(string(raw, "kind").toUpperCase(java.util.Locale.ROOT)); }
        catch (RuntimeException exception) { throw invalid("Unsupported layer kind"); }
        List<String> specific = switch (kind) {
            case PROJECTILE -> List.of("from", "to", "radius", "tail_ticks", "lift");
            case BEAM -> List.of("from", "to", "width", "fixed", "energy");
            case RING -> List.of("position", "follow", "radius", "width", "rotation", "segments", "fixed", "energy");
            case BURST -> List.of("position", "follow", "count", "reach", "width");
            case EMITTER -> List.of("position", "follow", "rate", "lifetime", "velocity", "spread", "gravity", "swirl",
                    "radius", "sprite", "stretch", "emission", "shape", "extent", "cone", "drag", "end_size", "fade", "tint_end");
            case SHEET -> List.of("position", "follow", "width", "columns", "rows", "frames", "fps", "repeat", "blend",
                    "opacity", "image", "source", "timing", "facing", "rotation", "sampling", "pivot_x", "pivot_y", "clock", "stop");
            case FLOW -> List.of("position", "follow", "radius", "rotation", "facing", "flow_speed", "dissolve_at", "noise");
            case MESH -> List.of("position", "follow", "primitive", "radius", "height", "thickness",
                    "segments", "rings", "arc", "rotation", "flow_speed", "dissolve_at", "noise", "fresnel");
            case DECAL -> List.of("position", "follow", "radius", "depth", "rotation", "flow_speed", "dissolve_at", "noise");
        };
        List<String> allowed = new ArrayList<>(COMMON_FIELDS);
        allowed.addAll(specific);
        fields(raw, allowed, "layer " + id);
        boolean visible = bool(raw, "visible");
        int start = integer(raw, "start_tick", 0, sceneDuration - 1);
        int duration = integer(raw, "duration_ticks", 1, sceneDuration - start);
        int color = rgb(string(raw, "color"));
        int accent = rgb(string(raw, "accent"));
        float glow = number(raw, "glow", 0f, 1f);
        List<Key> keys = parseKeys(raw.get("keys"));
        JsonObject values = raw.deepCopy();
        switch (kind) {
            case PROJECTILE -> {
                vector3(values.get("from"), "from", 64); vector3(values.get("to"), "to", 64);
                number(values, "radius", .03f, 1.2f); number(values, "tail_ticks", 0f, 30f); number(values, "lift", -16f, 16f);
            }
            case BEAM -> {
                vector3(values.get("from"), "from", 64); vector3(values.get("to"), "to", 64);
                number(values, "width", .005f, .5f); bool(values, "fixed"); parseEnergy(values.get("energy"));
            }
            case RING -> {
                vector3(values.get("position"), "position", 64); string(values, "follow");
                number(values, "radius", .08f, 16f); number(values, "width", .005f, .5f);
                vector3(values.get("rotation"), "rotation", 360); integer(values, "segments", 24, 160);
                bool(values, "fixed"); parseEnergy(values.get("energy"));
            }
            case BURST -> {
                vector3(values.get("position"), "position", 64); string(values, "follow");
                // The runtime's bounded draw loop is 48 rays. Reject excess at load time
                // instead of accepting data that would silently render only part of the effect.
                integer(values, "count", 1, 48); number(values, "reach", .1f, 8f); number(values, "width", .005f, .25f);
            }
            case EMITTER -> validateEmitter(values);
            case SHEET -> validateSheet(values);
            case FLOW -> {
                vector3(values.get("position"), "position", 64); string(values, "follow");
                number(values, "radius", .08f, 16f); vector3(values.get("rotation"), "rotation", 360);
                oneOf(string(values, "facing"), "camera", "world");
                number(values, "flow_speed", -2f, 2f); number(values, "dissolve_at", 0f, 1f); number(values, "noise", 0f, 1f);
            }
            case MESH -> {
                vector3(values.get("position"), "position", 64); string(values, "follow");
                oneOf(string(values, "primitive"), "cylinder", "cone", "hemisphere", "torus", "arc_blade");
                number(values, "radius", .05f, 24f); number(values, "height", .05f, 32f);
                number(values, "thickness", .02f, 8f);
                integer(values, "segments", 6, 64); integer(values, "rings", 1, 24);
                number(values, "arc", 15f, 360f); vector3(values.get("rotation"), "rotation", 360);
                number(values, "flow_speed", -4f, 4f); number(values, "dissolve_at", 0f, 1f);
                number(values, "noise", 0f, 1f); number(values, "fresnel", 0f, 2f);
            }
            case DECAL -> {
                vector3(values.get("position"), "position", 64); string(values, "follow");
                number(values, "radius", .1f, 24f); number(values, "depth", .2f, 16f);
                vector3(values.get("rotation"), "rotation", 360);
                number(values, "flow_speed", -4f, 4f); number(values, "dissolve_at", 0f, 1f);
                number(values, "noise", 0f, 1f);
            }
        }
        return new Layer(id, name, kind, visible, start, duration, color, accent, glow, keys, values, seed);
    }

    private static void validateEmitter(JsonObject values) {
        vector3(values.get("position"), "position", 64); string(values, "follow");
        number(values, "rate", 0f, 8f); integer(values, "lifetime", 1, 80);
        vector3(values.get("velocity"), "velocity", 2); number(values, "spread", 0f, 1f);
        number(values, "gravity", -.1f, .1f); number(values, "swirl", -45f, 45f);
        number(values, "radius", .005f, 1f); string(values, "sprite");
        number(values, "stretch", 0f, 4f); number(values, "extent", 0f, 16f); number(values, "cone", 0f, 180f);
        number(values, "drag", 0f, 1f); number(values, "end_size", 0f, 4f);
        number(values, "fade", 0f, 1f); number(values, "tint_end", 0f, 1f);
        oneOf(string(values, "shape"), "point", "cone", "disc", "ring", "volume", "shell");
        if ("cone".equals(string(values, "shape")) && vector3(values.get("velocity"), "velocity", 2).lengthSqr() < 1.0e-8)
            throw invalid("Cone emitter requires a nonzero velocity axis");
        JsonElement plan = values.get("emission");
        if (plan != null && !plan.isJsonNull()) parseEmission(plan);
        else if (plan == null) throw invalid("Emitter is missing emission settings");
    }

    private static void parseEmission(JsonElement element) {
        if (!element.isJsonObject()) throw invalid("emission must be an object or null");
        JsonObject plan = element.getAsJsonObject();
        fields(plan, List.of("emission_mode", "initial_remainder", "seed", "emitters", "bursts", "quota_per_tick"), "emission");
        oneOf(string(plan, "emission_mode"), "exact", "stochastic");
        number(plan, "initial_remainder", 0f, .99999994f);
        JsonElement seed = plan.get("seed");
        if (!seed.isJsonNull()) integer(plan, "seed", 0, Integer.MAX_VALUE);
        integer(plan, "emitters", 1, 64);
        JsonElement quota = plan.get("quota_per_tick");
        if (!quota.isJsonNull()) number(plan, "quota_per_tick", 0f, 1.0e9f);
        if ("stochastic".equals(string(plan, "emission_mode")) && number(plan, "initial_remainder", 0f, 1f) != 0f)
            throw invalid("Stochastic emission does not accept an initial remainder");
        JsonArray bursts = array(plan, "bursts");
        if (bursts.size() > 64) throw invalid("At most 64 burst definitions per emitter");
        for (JsonElement burstElement : bursts) {
            if (!burstElement.isJsonObject()) throw invalid("Burst definition must be an object");
            JsonObject burst = burstElement.getAsJsonObject();
            Set<String> allowed = Set.of("tick", "count", "interval_ticks", "cycles", "probability");
            if (!allowed.containsAll(burst.keySet()) || !burst.has("tick") || !burst.has("count"))
                throw invalid("Invalid burst fields");
            integer(burst, "tick", 0, 1199); integer(burst, "count", 0, 1_000_000);
            if (burst.has("interval_ticks")) integer(burst, "interval_ticks", 1, 2048);
            if (burst.has("cycles")) integer(burst, "cycles", 0, 2048);
            if (burst.has("probability")) number(burst, "probability", 0f, 1f);
        }
    }

    // Compile demand once per asset. No particle objects, world access or quota charges at reload.
    private static long[] compileBirths(Layer layer, int seed) {
        int ticks = layer.durationTicks() - layer.lifetime() + 1;
        JsonElement raw = layer.values.get("emission");
        BigDecimal rate = decimal(layer.values.get("rate"));
        String remainder = "0";
        int streams = 1;
        var mode = EmissionSchedule.Mode.EXACT;
        List<EmissionSchedule.Burst> bursts = new ArrayList<>();
        if (raw.isJsonNull()) {
            rate = rate.setScale(4, RoundingMode.HALF_UP);
            if (rate.compareTo(BigDecimal.ONE) < 0) remainder = "0.9999";
        } else {
            JsonObject plan = raw.getAsJsonObject();
            if (!plan.get("seed").isJsonNull()) seed = plan.get("seed").getAsInt();
            streams = plan.get("emitters").getAsInt();
            remainder = decimal(plan.get("initial_remainder")).toPlainString();
            if ("stochastic".equals(string(plan, "emission_mode"))) mode = EmissionSchedule.Mode.STOCHASTIC;
            for (var entry : plan.getAsJsonArray("bursts")) {
                JsonObject b = entry.getAsJsonObject();
                bursts.add(new EmissionSchedule.Burst(b.get("tick").getAsInt(), b.get("count").getAsInt(),
                        b.has("interval_ticks") ? b.get("interval_ticks").getAsInt() : 1,
                        b.has("cycles") ? b.get("cycles").getAsInt() : 1,
                        b.has("probability") ? b.get("probability").getAsDouble() : 1d));
            }
        }
        long[] prefix = new long[ticks + 1];
        for (int index = 0; index < streams; index++) {
            var schedule = EmissionSchedule.Emitter.create(mode, rate.toPlainString(), remainder, seed, index, bursts);
            for (int tick = 0; tick < ticks; tick++) prefix[tick + 1] += schedule.next();
        }
        for (int tick = 0; tick < ticks; tick++) prefix[tick + 1] += prefix[tick];
        return prefix;
    }

    private static BigDecimal decimal(JsonElement element) {
        String value = element.getAsString();
        if (value.length() > 48) throw invalid("Emission decimal is too long");
        BigDecimal number = new BigDecimal(value).stripTrailingZeros();
        if (number.scale() < -12 || number.scale() > 12) throw invalid("Invalid emission precision");
        return number;
    }

    private static void validateSheet(JsonObject values) {
        vector3(values.get("position"), "position", 64); string(values, "follow");
        number(values, "width", .05f, 32f); integer(values, "columns", 1, 64); integer(values, "rows", 1, 64);
        int frames = integer(values, "frames", 1, 4096);
        if (frames > integer(values, "columns", 1, 64) * integer(values, "rows", 1, 64)) throw invalid("Frame count exceeds atlas cells");
        number(values, "fps", 1f, 120f); bool(values, "repeat"); oneOf(string(values, "blend"), "normal", "add", "mask");
        number(values, "opacity", 0f, 1f); boundedText(string(values, "source"), 256, "source");
        JsonArray timing = array(values, "timing");
        if (timing.size() > 4096) throw invalid("Frame timing exceeds 4096 entries");
        for (JsonElement item : timing) {
            if (!item.isJsonArray() || item.getAsJsonArray().size() != 2) throw invalid("Frame timing must be [index, milliseconds]");
            JsonArray pair = item.getAsJsonArray();
            integer(pair.get(0), 0, frames - 1, "frame index"); integer(pair.get(1), 1, 60000, "frame duration");
        }
        oneOf(string(values, "facing"), "camera", "world"); vector3(values.get("rotation"), "rotation", 360);
        oneOf(string(values, "sampling"), "pixel", "smooth");
        number(values, "pivot_x", -4f, 4f); number(values, "pivot_y", -4f, 4f);
        oneOf(string(values, "clock"), "atlas", "instance"); bool(values, "stop");
        String image = string(values, "image");
        if (image.startsWith("data:")) {
            if (!PNG_DATA.matcher(image).matches()) throw invalid("sheet image must be a Base64 PNG data URI");
            String encoded = image.substring("data:image/png;base64,".length());
            if (encoded.length() > 2_800_000) throw invalid("Embedded PNG exceeds 2 MiB");
        } else {
            ResourceLocation texture = ResourceLocation.tryParse(image);
            if (texture == null || !texture.getPath().startsWith("textures/") || !texture.getPath().endsWith(".png"))
                throw invalid("sheet image must be an embedded PNG or textures/<path>.png resource");
        }
    }

    private static void parseEnergy(JsonElement element) {
        if (element == null || element.isJsonNull()) return;
        if (!element.isJsonObject()) throw invalid("energy settings must be an object or null");
        JsonObject energy = element.getAsJsonObject();
        List<String> fields = List.of("FlowSpeed", "PulseStrength", "PulseSpeed", "EdgeSoftness",
                "forbidden_hex_FlowHighlight", "forbidden_hex_FlowHighlightScale",
                "forbidden_hex_FlowHighlightWidth", "forbidden_hex_EnergyTextureMix");
        fields(energy, fields, "energy settings");
        number(energy, "FlowSpeed", -4f, 4f); number(energy, "PulseStrength", 0f, 1f);
        number(energy, "PulseSpeed", 0f, 16f); number(energy, "EdgeSoftness", 0f, 1f);
        number(energy, "forbidden_hex_FlowHighlight", 0f, 2f);
        number(energy, "forbidden_hex_FlowHighlightScale", 1f, 32f);
        number(energy, "forbidden_hex_FlowHighlightWidth", 0f, .45f);
        number(energy, "forbidden_hex_EnergyTextureMix", 0f, 1f);
    }

    private static List<Beat> parseBeats(JsonElement element, int duration) {
        if (element == null || !element.isJsonArray()) throw invalid("beats must be an array");
        JsonArray array = element.getAsJsonArray();
        if (array.size() > 32) throw invalid("At most 32 storyboard beats");
        List<Beat> beats = new ArrayList<>(array.size());
        int last = -1;
        for (JsonElement item : array) {
            if (!item.isJsonObject()) throw invalid("Storyboard beat must be an object");
            JsonObject beat = item.getAsJsonObject();
            fields(beat, List.of("tick", "label", "note"), "storyboard beat");
            int tick = integer(beat, "tick", 0, duration - 1);
            if (tick <= last) throw invalid("Storyboard beats must be strictly ordered");
            last = tick;
            beats.add(new Beat(tick, visibleText(string(beat, "label"), 80, "beat label"),
                    boundedText(string(beat, "note"), 360, "beat note")));
        }
        return beats;
    }

    private static List<Key> parseKeys(JsonElement element) {
        if (element == null || !element.isJsonArray()) throw invalid("keys must be an array");
        JsonArray array = element.getAsJsonArray();
        if (array.size() > 128) throw invalid("At most 128 keys per layer");
        List<Key> keys = new ArrayList<>(array.size());
        float last = -1f;
        for (JsonElement item : array) {
            if (!item.isJsonObject()) throw invalid("Key must be an object");
            JsonObject key = item.getAsJsonObject();
            fields(key, List.of("at", "scale", "alpha", "offset", "spin", "ease"), "animation key");
            float at = number(key, "at", 0f, 1f);
            if (at <= last) throw invalid("Keys must be strictly ordered");
            last = at;
            float scale = number(key, "scale", 0f, 12f), alpha = number(key, "alpha", 0f, 1f);
            Vec3 offset = vector3(key.get("offset"), "offset", 64);
            float spin = number(key, "spin", -3600f, 3600f);
            String ease = string(key, "ease");
            oneOf(ease, "linear", "smooth", "out", "hold");
            keys.add(new Key(at, scale, alpha, offset, spin, ease));
        }
        return keys;
    }

    private static void fields(JsonObject object, List<String> expected, String what) {
        if (object == null || object.size() != expected.size() || !object.keySet().containsAll(expected))
            throw invalid("Missing or unknown fields in " + what);
    }

    private static JsonArray array(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonArray()) throw invalid(key + " must be an array");
        return element.getAsJsonArray();
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString())
            throw invalid(key + " must be a string");
        return element.getAsString();
    }

    private static boolean bool(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean())
            throw invalid(key + " must be boolean");
        return element.getAsBoolean();
    }

    private static int integer(JsonObject object, String key, int min, int max) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
            throw invalid(key + " must be an integer");
        double value = element.getAsDouble();
        if (!Double.isFinite(value) || value != Math.rint(value) || value < min || value > max)
            throw invalid(key + " out of range");
        return (int) value;
    }

    private static int integer(JsonElement element, int min, int max, String key) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
            throw invalid(key + " must be an integer");
        double value = element.getAsDouble();
        if (!Double.isFinite(value) || value != Math.rint(value) || value < min || value > max)
            throw invalid(key + " out of range");
        return (int) value;
    }

    private static float number(JsonObject object, String key, float min, float max) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
            throw invalid(key + " must be numeric");
        float value = element.getAsFloat();
        if (!Float.isFinite(value) || value < min || value > max) throw invalid(key + " out of range");
        return value;
    }

    private static Vec3 vector3(JsonElement element, String key, float limit) {
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() != 3)
            throw invalid(key + " must contain three numbers");
        JsonArray array = element.getAsJsonArray();
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) {
            if (!array.get(i).isJsonPrimitive() || !array.get(i).getAsJsonPrimitive().isNumber()) throw invalid(key + " must contain numbers");
            v[i] = array.get(i).getAsDouble();
            if (!Double.isFinite(v[i]) || Math.abs(v[i]) > limit) throw invalid(key + " out of range");
        }
        return new Vec3(v[0], v[1], v[2]);
    }

    private static String visibleText(String text, int max, String field) {
        if (text.isBlank() || text.length() > max || text.chars().anyMatch(Character::isISOControl))
            throw invalid("Invalid " + field);
        return text;
    }

    private static String boundedText(String text, int max, String field) {
        if (text.length() > max || text.chars().anyMatch(Character::isISOControl) && text.indexOf('\n') < 0)
            throw invalid("Invalid " + field);
        return text;
    }

    private static int rgb(String value) {
        if (!COLOR.matcher(value).matches()) throw invalid("Colors must use #RRGGBB");
        return Integer.parseInt(value.substring(1), 16);
    }

    private static void oneOf(String value, String... choices) {
        for (String choice : choices) if (choice.equals(value)) return;
        throw invalid("Unsupported value " + value);
    }

    private static float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static IllegalArgumentException invalid(String message) { return new IllegalArgumentException(message); }
}
