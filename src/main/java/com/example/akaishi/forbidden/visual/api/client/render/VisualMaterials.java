package com.example.akaishi.forbidden.visual.api.client.render;

import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.Map;
import java.util.Objects;

/** Resource-pack overrides live at assets/<namespace>/visual/materials/<id>.json. */
public final class VisualMaterials extends SimpleJsonResourceReloadListener {
    public static final ResourceLocation EMISSIVE = new ResourceLocation(VisualLibrary.NAMESPACE, "emissive");
    public static final ResourceLocation GLOW = new ResourceLocation(VisualLibrary.NAMESPACE, "glow");
    public static final ResourceLocation FLOW = new ResourceLocation(VisualLibrary.NAMESPACE, "flow");
    public static final ResourceLocation FLOW_ACCENT = new ResourceLocation(VisualLibrary.NAMESPACE, "flow_accent");
    public static final ResourceLocation PULSE_FRONT = new ResourceLocation(VisualLibrary.NAMESPACE, "pulse_front");
    public static final ResourceLocation SIGIL_WEAVE = new ResourceLocation(VisualLibrary.NAMESPACE, "sigil_weave");
    public static final ResourceLocation ASTRAL_FLOW = VisualMaterial.ASTRAL_FLOW;
    private static final java.util.Set<ResourceLocation> LEGACY_DEFAULTS = java.util.Set.of(
            EMISSIVE, GLOW, FLOW, FLOW_ACCENT, PULSE_FRONT, SIGIL_WEAVE);
    public static final VisualMaterials INSTANCE = new VisualMaterials();
    private static final Map<ResourceLocation, VisualMaterial> DEFAULTS = new LinkedHashMap<>();
    private static volatile Map<ResourceLocation, VisualMaterial> active;
    private static boolean registrationClosed;
    private static Map<ResourceLocation, String> sources = Map.of();
    private static List<String> errors = List.of();
    private static int generation;
    private static int rejected;
    private static ResourceLocation previewId;
    private static VisualMaterial preview;
    private static final java.util.Set<String> TUNABLE = java.util.Set.of(
            "forbidden_hex_Emission", "forbidden_hex_GoldSheen", "GlowStrength", "EdgeSoftness", "PulseStrength", "FlowSpeed", "PulseSpeed",
            "forbidden_hex_EnergyTextureMix");

    static {
        register(EMISSIVE, new VisualMaterial(VisualMaterial.Pipeline.EMISSIVE_ALPHA, ClientVisualShaders.ENERGY, Map.of()));
        register(GLOW, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE, ClientVisualShaders.ENERGY, Map.of()));
        register(FLOW, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE, ClientVisualShaders.ENERGY,
                Map.of("FlowSpeed", 0.85f, "PulseStrength", 0.44f, "EdgeSoftness", 0.4f)));
        register(FLOW_ACCENT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE, ClientVisualShaders.ENERGY,
                Map.of("FlowSpeed", 0.85f, "PulseStrength", 0.22f, "PulseSpeed", 1.5f,
                        "EdgeSoftness", 0.24f, "forbidden_hex_FlowHighlight", 0.55f,
                        "forbidden_hex_FlowHighlightScale", 5f, "forbidden_hex_FlowHighlightWidth", 0.08f)));
        register(PULSE_FRONT, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA, ClientVisualShaders.ENERGY,
                Map.of("EdgeSoftness", 0.45f)));
        register(SIGIL_WEAVE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ClientVisualShaders.SIGIL_WEAVE, Map.of()));
        register(ASTRAL_FLOW, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA, ClientVisualShaders.ASTRAL_FLOW,
                Map.of(), 2, VisualMaterial.ASTRAL_TEXTURES));
    }

    private VisualMaterials() {
        super(new Gson(), "visual/materials");
    }

    /** Register defaults during client initialization; resources may override the same ID. */
    public static void register(ResourceLocation id, VisualMaterial material) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(material, "material");
        if (registrationClosed) {
            throw new IllegalStateException("Visual materials must be registered before the first resource reload");
        }
        if (material.pipeline() != VisualMaterial.Pipeline.EMISSIVE_ALPHA) {
            ClientVisualShaders.validate(material);
        }
        if (DEFAULTS.putIfAbsent(id, material) != null) {
            throw new IllegalArgumentException("Duplicate visual material: " + id);
        }
        active = Map.copyOf(DEFAULTS);
        VisualRenderTypes.clearCache();
    }

    public static VisualMaterial get(ResourceLocation id) {
        if (preview != null && previewId.equals(id)) return preview;
        return active.getOrDefault(id, DEFAULTS.get(EMISSIVE));
    }

    public static String status() {
        return "materials=" + active.size() + " generation=" + generation + " rejected=" + rejected
                + (preview == null ? "" : " preview=" + previewId);
    }

    public static int generation() { return generation; }

    /** Client-thread only. One temporary scalar per preview, always based on the current resource snapshot. */
    public static String preview(ResourceLocation id, String name, float value) {
        if (net.minecraftforge.fml.loading.FMLEnvironment.production) throw new IllegalStateException("Development only");
        var base = active.get(id);
        if (base == null || !DEFAULTS.containsKey(id) || base.pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA) {
            throw new IllegalArgumentException("No configurable material " + id);
        }
        var controls = new java.util.TreeMap<>(ClientVisualShaders.controls(base.shader()));
        if (!base.shader().equals(ASTRAL_FLOW)) controls.keySet().retainAll(TUNABLE);
        controls.keySet().removeIf(key -> !ClientVisualShaders.hasControl(base.shader(), key));
        if (name != null) {
            if (!controls.containsKey(name)) throw new IllegalArgumentException("Available controls " + controls.keySet());
            var candidate = base.withUniforms(Map.of(name, value));
            ClientVisualShaders.validate(candidate);
            preview = candidate;
            previewId = id;
            VisualRenderTypes.clearCache();
        }
        controls.replaceAll((key, fallback) -> get(id).uniforms().getOrDefault(key, fallback));
        return id + " " + controls + (id.equals(previewId) ? " (preview)" : "");
    }

    public static List<String> errors() { return errors; }

    public static List<String> inspect(ResourceLocation id) {
        var material = get(id);
        var lines = new java.util.ArrayList<String>();
        lines.add(preview(id, null, 0));
        lines.add("source=" + sources.getOrDefault(id, "registered") + " generation=" + generation
                + " shader=" + material.shader() + " pipeline=" + material.pipeline() + " schema=" + material.schema());
        if (!material.textures().isEmpty()) lines.add("textures=" + material.textures());
        var defaults = DEFAULTS.get(id);
        var shaderDefaults = ClientVisualShaders.controls(material.shader());
        for (String name : new java.util.TreeSet<>(shaderDefaults.keySet())) {
            if ((!material.shader().equals(ASTRAL_FLOW) && !TUNABLE.contains(name))
                    || !ClientVisualShaders.hasControl(material.shader(), name)) continue;
            var bounds = VisualMaterial.bounds(material.shader(), name);
            var registered = defaults.uniforms().getOrDefault(name, ClientVisualShaders.controls(defaults.shader()).get(name));
            lines.add(name + " [" + bounds.min() + ", " + bounds.max() + "] default=" + registered
                    + " loaded=" + active.get(id).uniforms().getOrDefault(name, shaderDefaults.get(name))
                    + " effective=" + ClientVisualShaders.scalarValue(material, name));
        }
        return List.copyOf(lines);
    }

    /** Export only the validated preview. No caller-provided directory, filename, program or pack metadata. */
    public static Path exportPreview() throws IOException {
        if (net.minecraftforge.fml.loading.FMLEnvironment.production || preview == null) {
            throw new IllegalStateException("Set a development preview first");
        }
        if (!previewId.getNamespace().equals(VisualLibrary.NAMESPACE)
                || !previewId.getPath().matches("[a-z0-9_-]{1,128}")) {
            throw new IllegalStateException("Only local flat material IDs can be exported");
        }
        var json = new com.google.gson.JsonObject();
        json.addProperty("schema", preview.schema());
        if (!preview.textures().isEmpty()) {
            var textures = new com.google.gson.JsonObject();
            new java.util.TreeMap<>(preview.textures()).forEach((slot, id) -> textures.addProperty(slot, id.toString()));
            json.add("textures", textures);
        }
        json.addProperty("pipeline", preview.pipeline().name().toLowerCase(Locale.ROOT));
        json.addProperty("shader", preview.shader().toString());
        json.add("uniforms", new Gson().toJsonTree(new java.util.TreeMap<>(preview.uniforms())));
        String text = json.toString();
        var parsed = VisualMaterial.parse(com.google.gson.JsonParser.parseString(text).getAsJsonObject());
        ClientVisualShaders.validate(parsed);
        if (!parsed.equals(preview)) throw new IllegalStateException("Material did not round trip");
        Path directory = net.minecraft.client.Minecraft.getInstance().getResourcePackDirectory();
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, "fh-" + previewId.getPath() + "-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(temp))) {
                zip.putNextEntry(new ZipEntry("pack.mcmeta"));
                zip.write(("{\"pack\":{\"pack_format\":15,\"description\":\"Forbidden Hex · " +
                        previewId.getPath() + "\"}}").getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("assets/" + previewId.getNamespace()
                        + "/visual/materials/" + previewId.getPath() + ".json"));
                zip.write(text.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            return Files.move(temp, temp.resolveSibling(temp.getFileName().toString().replace(".tmp", ".zip")));
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static void clearPreview() {
        if (preview == null) return;
        preview = null;
        previewId = null;
        VisualRenderTypes.clearCache();
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> resources, ResourceManager manager, ProfilerFiller profiler) {
        registrationClosed = true;
        clearPreview();
        com.example.akaishi.forbidden.visual.internal.client.RenderTrace.reset();
        com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection.onReload();
        generation++;
        rejected = 0;
        var packs = new LinkedHashMap<ResourceLocation, String>();
        var problems = new java.util.ArrayList<String>();
        Map<ResourceLocation, VisualMaterial> next = new LinkedHashMap<>(DEFAULTS);
        resources.forEach((id, json) -> {
            try {
                VisualMaterial material = VisualMaterial.parse(json.getAsJsonObject());
                checkTextures(material, manager);
                if (material.pipeline() != VisualMaterial.Pipeline.EMISSIVE_ALPHA) {
                    ClientVisualShaders.validate(material);
                }
                String pack = manager.getResource(id.withPath("visual/materials/" + id.getPath() + ".json"))
                        .map(resource -> resource.sourcePackId()).orElse("unknown");
                // Read the six historical overrides without claiming arbitrary assets from other mods.
                if (id.getNamespace().equals("umbralib")) {
                    var local = VisualLibrary.id(id.getPath());
                    if (!LEGACY_DEFAULTS.contains(local) || resources.containsKey(local)) return;
                    next.put(local, material);
                    packs.put(local, pack + " (legacy " + id + ")");
                } else {
                    next.put(id, material);
                    packs.put(id, pack);
                }
            } catch (RuntimeException exception) {
                rejected++;
                if (problems.size() < 32) problems.add(id + " rejected: " + exception.getMessage());
                LogUtils.getLogger().warn("Ignoring invalid visual material {}; retaining its default", id, exception);
            }
        });
        // A stripped-down resource pack may omit the registered fallback's own textures.
        next.replaceAll((id, material) -> {
            try {
                checkTextures(material, manager);
                return material;
            } catch (IllegalArgumentException missing) {
                if (problems.size() < 32) problems.add(id + " emissive fallback: " + missing.getMessage());
                rejected++;
                return DEFAULTS.get(EMISSIVE);
            }
        });
        active = Map.copyOf(next);
        sources = Map.copyOf(packs);
        errors = List.copyOf(problems);
        VisualRenderTypes.clearCache();
        LogUtils.getLogger().info("Loaded {} visual materials", active.size());
    }

    private static void checkTextures(VisualMaterial material, ResourceManager manager) {
        for (ResourceLocation texture : material.textures().values()) {
            if (manager.getResource(texture).isEmpty()) throw new IllegalArgumentException("Missing texture " + texture);
        }
    }
}
