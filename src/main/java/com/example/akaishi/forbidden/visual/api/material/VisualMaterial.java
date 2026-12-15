package com.example.akaishi.forbidden.visual.api.material;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Immutable material parameters; per-instance tint and opacity stay in vertex colors. */
public record VisualMaterial(Pipeline pipeline, ResourceLocation shader, Map<String, Float> uniforms,
                             int schema, Map<String, ResourceLocation> textures) {
    public static final ResourceLocation ENERGY = new ResourceLocation("forbidden_hex", "energy");
    public static final ResourceLocation ASTRAL_FLOW = new ResourceLocation("forbidden_hex", "astral_flow");
    private static final Pattern UNIFORM = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,63}");
    private static final Pattern TEXTURE = Pattern.compile("textures/(?:[a-z0-9_-]+/)*[a-z0-9_-]+[.]png");
    public static final Map<String, ResourceLocation> ENERGY_TEXTURES = Map.of(
            "noise", new ResourceLocation("forbidden_hex", "textures/visual/energy_noise.png"),
            "ramp", new ResourceLocation("forbidden_hex", "textures/visual/energy_ramp.png"),
            "flipbook", new ResourceLocation("forbidden_hex", "textures/visual/energy_flipbook.png"));
    public static final Map<String, ResourceLocation> ASTRAL_TEXTURES = Map.of(
            "noise", new ResourceLocation("forbidden_hex", "textures/visual/astral_noise.png"),
            "ramp", new ResourceLocation("forbidden_hex", "textures/visual/astral_ramp.png"),
            "flipbook", new ResourceLocation("forbidden_hex", "textures/visual/astral_flipbook.png"));

    /** Preserve the original scalar-only constructor and defaults. */
    public VisualMaterial(Pipeline pipeline, ResourceLocation shader, Map<String, Float> uniforms) {
        this(pipeline, shader, uniforms, 1, Map.of());
    }
    private static final Set<String> RESERVED = Set.of(
            "ModelViewMat", "ProjMat", "ColorModulator", "FogStart", "FogEnd", "FogShape",
            "GameTime", "VisualTime", "forbidden_hex_AfterComposite", "ScreenSize", "TextureMat", "LineWidth");

    private static final Set<String> ENERGY_UNIFORMS = Set.of(
            "FlowSpeed", "GlowStrength", "PulseStrength", "PulseSpeed", "EdgeSoftness", "AlphaCutoff",
            "forbidden_hex_FlowHighlight", "forbidden_hex_FlowHighlightScale",
            "forbidden_hex_FlowHighlightWidth", "forbidden_hex_EnergyTextureMix");

    public enum Pipeline {
        EMISSIVE_ALPHA,
        ENERGY_ADDITIVE,
        SHADER_ALPHA
    }

    public VisualMaterial {
        Objects.requireNonNull(pipeline, "pipeline");
        Objects.requireNonNull(shader, "shader");
        Objects.requireNonNull(uniforms, "uniforms");
        if (uniforms.size() > 32) {
            throw new IllegalArgumentException("A material supports at most 32 scalar uniforms");
        }
        uniforms.forEach((name, value) -> validateUniform(shader, name, value));
        uniforms = Map.copyOf(uniforms);
        textures = Map.copyOf(textures);
        if (schema != 1 && schema != 2) throw new IllegalArgumentException("Unsupported visual material schema");
        if (shader.equals(ASTRAL_FLOW) || (shader.equals(ENERGY) && !textures.isEmpty())) {
            Map<String, ResourceLocation> slots = shader.equals(ENERGY) ? ENERGY_TEXTURES : ASTRAL_TEXTURES;
            if (schema != 2 || pipeline == Pipeline.EMISSIVE_ALPHA || !textures.keySet().equals(slots.keySet())) {
                throw new IllegalArgumentException(shader.getPath() + " requires schema 2, a custom pipeline and noise/ramp/flipbook");
            }
            for (ResourceLocation texture : textures.values()) {
                validateTexture(texture);
            }
        } else if (!textures.isEmpty()) {
            throw new IllegalArgumentException("Program has no auxiliary texture slots: " + shader);
        }
    }

    public VisualMaterial withUniforms(Map<String, Float> overrides) {
        if (overrides.isEmpty()) return this;
        var values = new LinkedHashMap<>(uniforms);
        values.putAll(overrides);
        return new VisualMaterial(pipeline, shader, values, schema, textures);
    }

    public static VisualMaterial parse(JsonObject json) {
        int version = 1;
        if (json.has("schema")) {
            JsonElement schema = json.get("schema");
            if (!schema.isJsonPrimitive() || !schema.getAsJsonPrimitive().isNumber()
                    || !("1".equals(schema.getAsString()) || "2".equals(schema.getAsString()))) {
                throw new IllegalArgumentException("Unsupported visual material schema");
            }
            version = schema.getAsInt();
        }
        Pipeline pipeline = Pipeline.valueOf(string(json, "pipeline", "energy_additive").toUpperCase(Locale.ROOT));
        String shaderId = string(json, "shader", "forbidden_hex:energy");
        ResourceLocation shader = new ResourceLocation(switch (shaderId) {
            case "umbralib:energy" -> "forbidden_hex:energy";
            case "umbralib:sigil_weave" -> "forbidden_hex:sigil_weave";
            default -> shaderId;
        });
        Map<String, Float> uniforms = new LinkedHashMap<>();
        if (json.has("uniforms")) {
            for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("uniforms").entrySet()) {
                JsonElement value = entry.getValue();
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                    throw new IllegalArgumentException("Uniform " + entry.getKey() + " must be numeric");
                }
                String key = entry.getKey();
                switch (key) {
                    case "umbralib_FlowHighlight", "umbralib_FlowHighlightScale", "umbralib_FlowHighlightWidth" ->
                            uniforms.putIfAbsent("forbidden_hex_" + key.substring("umbralib_".length()), value.getAsFloat());
                    default -> uniforms.put(key, value.getAsFloat());
                }
            }
        }
        Map<String, ResourceLocation> textures = new LinkedHashMap<>();
        if (json.has("textures")) {
            if (version != 2 || !json.get("textures").isJsonObject()) {
                throw new IllegalArgumentException("textures requires schema 2 and an object");
            }
            JsonObject slots = json.getAsJsonObject("textures");
            Map<String, ResourceLocation> definitions = shader.equals(ENERGY) ? ENERGY_TEXTURES : ASTRAL_TEXTURES;
            for (String key : slots.keySet()) {
                if (!definitions.containsKey(key)) throw new IllegalArgumentException("Unknown texture slot " + key);
                textures.put(key, new ResourceLocation(string(slots, key, "")));
            }
        }
        return new VisualMaterial(pipeline, shader, uniforms, version, textures);
    }

    public static void validateUniform(String name, Float value) {
        validateUniform(null, name, value);
    }

    public static void validateUniform(ResourceLocation shader, String name, Float value) {
        if (name == null || !UNIFORM.matcher(name).matches() || RESERVED.contains(name)) {
            throw new IllegalArgumentException("Invalid or reserved material uniform: " + name);
        }
        if (value == null || !Float.isFinite(value) || Math.abs(value) > 64f) {
            throw new IllegalArgumentException("Uniform " + name + " must be finite and within [-64, 64]");
        }
        var bounds = bounds(shader, name);
        if (value < bounds.min() || value > bounds.max()) {
            throw new IllegalArgumentException("Uniform " + name + " must be within [" + bounds.min() + ", " + bounds.max() + "]");
        }
    }

    public record Bounds(float min, float max) { }

    public static Bounds bounds(ResourceLocation shader, String name) {
        if (!ASTRAL_FLOW.equals(shader)) return bounds(name);
        switch (name) {
            case "Phase": return new Bounds(-1f, 64f);
            case "Strength": return new Bounds(0f, 4f);
            case "Dissolve", "Fresnel", "Polar", "FlipStrength", "RampStrength", "NoiseStrength":
                return new Bounds(0f, 1f);
            case "Border": return new Bounds(.005f, .25f);
            case "Displace": return new Bounds(-.25f, .25f);
            case "FrameRate": return new Bounds(0f, 32f);
            default: return bounds(name);
        }
    }

    public static Bounds bounds(String name) {
        if (name.equals("forbidden_hex_Emission")) return new Bounds(.25f, 2f);
        if (name.equals("forbidden_hex_GoldSheen")) return new Bounds(-1f, 1f);
        if (!ENERGY_UNIFORMS.contains(name)) return new Bounds(-64f, 64f);
        float min = switch (name) {
            case "FlowSpeed" -> -4f;
            case "forbidden_hex_FlowHighlightScale" -> 1f;
            default -> 0f;
        };
        float max = switch (name) {
            case "FlowSpeed", "GlowStrength" -> 4f;
            case "PulseStrength", "EdgeSoftness" -> 1f;
            case "PulseSpeed" -> 16f;
            case "AlphaCutoff" -> 0.5f;
            case "forbidden_hex_FlowHighlight" -> 2f;
            case "forbidden_hex_FlowHighlightScale" -> 32f;
            case "forbidden_hex_FlowHighlightWidth" -> 0.45f;
            case "forbidden_hex_EnergyTextureMix" -> 1f;
            default -> 64f;
        };
        return new Bounds(min, max);
    }

    private static void validateTexture(ResourceLocation texture) {
        String path = texture.getPath();
        if (!texture.getNamespace().equals("forbidden_hex") || path.length() > 192
                || !TEXTURE.matcher(path).matches()) {
            throw new IllegalArgumentException("Invalid material texture: " + texture);
        }
    }

    private static String string(JsonObject json, String name, String fallback) {
        if (!json.has(name)) {
            return fallback;
        }
        JsonElement element = json.get(name);
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(name + " must be a string");
        }
        return element.getAsString();
    }
}
