package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.visual.VisualMaterial;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Resource-pack overrides live at assets/<namespace>/visual/materials/<id>.json. */
public final class VisualMaterials extends SimpleJsonResourceReloadListener {
    public static final ResourceLocation EMISSIVE = new ResourceLocation(AkaishiMod.MOD_ID, "emissive");
    public static final ResourceLocation GLOW = new ResourceLocation(AkaishiMod.MOD_ID, "glow");
    public static final ResourceLocation FLOW = new ResourceLocation(AkaishiMod.MOD_ID, "flow");
    public static final ResourceLocation FLOW_ACCENT = new ResourceLocation(AkaishiMod.MOD_ID, "flow_accent");
    public static final ResourceLocation HEALING_VEIN = new ResourceLocation(AkaishiMod.MOD_ID, "healing_vein");
    public static final ResourceLocation STASIS_GOLD = new ResourceLocation(AkaishiMod.MOD_ID, "stasis_gold");
    public static final ResourceLocation PULSE_FRONT = new ResourceLocation(AkaishiMod.MOD_ID, "pulse_front");
    public static final ResourceLocation ROYAL_FRACTURE = new ResourceLocation(AkaishiMod.MOD_ID, "agaitolos_royal_fracture");
    public static final ResourceLocation ROYAL_REGALIA = new ResourceLocation(AkaishiMod.MOD_ID, "agaitolos_royal_regalia");
    public static final ResourceLocation EIKALANDU_EDGE = new ResourceLocation(AkaishiMod.MOD_ID, "eikalandu_edge");
    public static final ResourceLocation ROYAL_BLADE = new ResourceLocation(AkaishiMod.MOD_ID, "agaitolos_royal_blade");
    public static final ResourceLocation FLAME_BREATH = new ResourceLocation(AkaishiMod.MOD_ID, "flame_breath");
    public static final ResourceLocation DRAGON_SHELL = new ResourceLocation(AkaishiMod.MOD_ID, "dragon_shell");
    public static final ResourceLocation DRAGON_BANK = new ResourceLocation(AkaishiMod.MOD_ID, "dragon_bank");
    public static final ResourceLocation DRAGON_MIST = new ResourceLocation(AkaishiMod.MOD_ID, "dragon_mist");
    public static final ResourceLocation SIGIL_WEAVE = new ResourceLocation(AkaishiMod.MOD_ID, "sigil_weave");
    public static final VisualMaterials INSTANCE = new VisualMaterials();
    private static final Map<ResourceLocation, VisualMaterial> DEFAULTS = new LinkedHashMap<>();
    private static volatile Map<ResourceLocation, VisualMaterial> active;
    private static boolean registrationClosed;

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
        register(HEALING_VEIN, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.HEALING_VEIN, Map.of()));
        register(STASIS_GOLD, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.STASIS_GOLD, Map.of()));
        register(ROYAL_FRACTURE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ClientVisualShaders.ROYAL_FRACTURE, Map.of()));
        register(ROYAL_REGALIA, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.ROYAL_REGALIA, Map.of()));
        register(EIKALANDU_EDGE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ClientVisualShaders.EIKALANDU_EDGE, Map.of()));
        register(ROYAL_BLADE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.ROYAL_BLADE, Map.of()));
        register(FLAME_BREATH, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.FLAME_BREATH, Map.of()));
        register(DRAGON_SHELL, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.DRAGON_BREATH, Map.of()));
        register(DRAGON_BANK, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.DRAGON_BREATH, Map.of("forbidden_hex_DragonCloud", .5f)));
        register(DRAGON_MIST, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.DRAGON_BREATH, Map.of("forbidden_hex_DragonCloud", 1f)));
        register(SIGIL_WEAVE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ClientVisualShaders.SIGIL_WEAVE, Map.of()));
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
        return active.getOrDefault(id, DEFAULTS.get(EMISSIVE));
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> resources, ResourceManager manager, ProfilerFiller profiler) {
        registrationClosed = true;
        Map<ResourceLocation, VisualMaterial> next = new LinkedHashMap<>(DEFAULTS);
        resources.forEach((id, json) -> {
            try {
                VisualMaterial material = VisualMaterial.parse(json.getAsJsonObject());
                if (material.pipeline() != VisualMaterial.Pipeline.EMISSIVE_ALPHA) {
                    ClientVisualShaders.validate(material);
                }
                next.put(id, material);
            } catch (RuntimeException exception) {
                LogUtils.getLogger().warn("Ignoring invalid visual material {}; retaining its default", id, exception);
            }
        });
        active = Map.copyOf(next);
        VisualRenderTypes.clearCache();
        LogUtils.getLogger().info("Loaded {} visual materials", active.size());
    }
}
