package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.visual.VisualMaterial;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Registers NEW_ENTITY visual programs and resets their scalar parameters at batch submission. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientVisualShaders {
    public static final ResourceLocation ENERGY = new ResourceLocation(AkaishiMod.MOD_ID, "energy");
    public static final ResourceLocation HEALING_VEIN = new ResourceLocation(AkaishiMod.MOD_ID, "healing_vein");
    public static final ResourceLocation STASIS_GOLD = new ResourceLocation(AkaishiMod.MOD_ID, "stasis_gold");
    public static final ResourceLocation ROYAL_FRACTURE = new ResourceLocation(AkaishiMod.MOD_ID, "royal_fracture");
    public static final ResourceLocation ROYAL_REGALIA = new ResourceLocation(AkaishiMod.MOD_ID, "royal_regalia");
    public static final ResourceLocation EIKALANDU_EDGE = new ResourceLocation(AkaishiMod.MOD_ID, "eikalandu_edge");
    public static final ResourceLocation ROYAL_BLADE = new ResourceLocation(AkaishiMod.MOD_ID, "royal_blade");
    public static final ResourceLocation FLAME_BREATH = new ResourceLocation(AkaishiMod.MOD_ID, "flame_breath");
    public static final ResourceLocation DRAGON_BREATH = new ResourceLocation(AkaishiMod.MOD_ID, "dragon_breath");
    public static final ResourceLocation SIGIL_WEAVE = new ResourceLocation(AkaishiMod.MOD_ID, "sigil_weave");
    private static final Map<ResourceLocation, Map<String, Float>> DEFINITIONS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, MaterialShader> LOADED = new LinkedHashMap<>();
    private static boolean registrationClosed;

    static {
        register(ENERGY, Map.of("FlowSpeed", 0f, "GlowStrength", 1f,
                "PulseStrength", 0f, "PulseSpeed", 1.5f, "EdgeSoftness", 0f, "AlphaCutoff", 0.003f,
                "forbidden_hex_FlowHighlight", 0f, "forbidden_hex_FlowHighlightScale", 4f,
                "forbidden_hex_FlowHighlightWidth", 0.08f));
        register(HEALING_VEIN, Map.of());
        register(STASIS_GOLD, Map.of("FlowSpeed", .68f, "GlowStrength", .88f));
        register(ROYAL_FRACTURE, Map.of("forbidden_hex_FissureDensity", 7f, "forbidden_hex_FissureScroll", .36f,
                "GlowStrength", .82f));
        register(ROYAL_REGALIA, Map.of("forbidden_hex_RegaliaFlow", .68f));
        register(EIKALANDU_EDGE, Map.of());
        register(ROYAL_BLADE, Map.of("forbidden_hex_BladeGrain", .44f, "forbidden_hex_BladeDrift", .72f));
        register(FLAME_BREATH, Map.of("forbidden_hex_FlameSoftness", .60f, "forbidden_hex_FlameExposure", .94f));
        register(DRAGON_BREATH, Map.of("forbidden_hex_DragonCloud", 0f));
        register(SIGIL_WEAVE, Map.of("SigilScale", 4f, "FlowSpeed", .72f,
                "PulseStrength", .22f, "GlowStrength", 1f, "EdgeSoftness", .06f, "AlphaCutoff", .004f));
    }

    private ClientVisualShaders() { }

    private static final class MaterialShader extends ShaderInstance {
        private VisualMaterial.Pipeline pipeline = VisualMaterial.Pipeline.SHADER_ALPHA;

        private MaterialShader(ResourceProvider resources, ResourceLocation id) throws IOException {
            super(resources, id, DefaultVertexFormat.NEW_ENTITY);
        }

        @Override
        public void apply() {
            super.apply();
            VisualRenderTypes.applyMaterialTransparency(pipeline);
        }
    }

    /** Call during client initialization, before the first shader reload. */
    public static void register(ResourceLocation id, Map<String, Float> defaults) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(defaults, "defaults");
        if (registrationClosed) {
            throw new IllegalStateException("Visual shaders must be registered before the first shader reload");
        }
        if (defaults.size() > 32) {
            throw new IllegalArgumentException("A visual shader supports at most 32 scalar defaults");
        }
        defaults.forEach(VisualMaterial::validateUniform);
        if (DEFINITIONS.putIfAbsent(id, Map.copyOf(defaults)) != null) {
            throw new IllegalArgumentException("Duplicate visual shader: " + id);
        }
    }

    public static boolean registered(ResourceLocation id) {
        return DEFINITIONS.containsKey(id);
    }

    public static void validate(VisualMaterial material) {
        Map<String, Float> defaults = DEFINITIONS.get(material.shader());
        if (defaults == null || !defaults.keySet().containsAll(material.uniforms().keySet())) {
            throw new IllegalArgumentException("Unknown shader or scalar uniform in material: " + material.shader());
        }
    }

    public static boolean available(ResourceLocation id) {
        return ForbiddenVisualConfig.ENERGY_SHADERS.get() && LOADED.containsKey(id)
                && ClientShaderCompatibility.allowsCustomPrograms();
    }

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) {
        registrationClosed = true;
        LOADED.clear();
        VisualRenderTypes.clearCache();
        for (ResourceLocation id : DEFINITIONS.keySet()) {
            try {
                MaterialShader shader = new MaterialShader(event.getResourceProvider(), id);
                try {
                    for (String name : DEFINITIONS.get(id).keySet()) {
                        Uniform uniform = shader.getUniform(name);
                        if (uniform == null || uniform.getCount() != 1 || uniform.getType() != Uniform.getTypeFromString("float")) {
                            throw new IllegalArgumentException("Missing or non-scalar float uniform: " + name);
                        }
                    }
                    event.registerShader(shader, loaded -> {
                        LOADED.put(id, shader);
                        LogUtils.getLogger().info("Loaded visual shader {}", id);
                    });
                } catch (RuntimeException exception) {
                    shader.close();
                    throw exception;
                }
            } catch (IOException | RuntimeException exception) {
                LogUtils.getLogger().warn("Visual shader {} unavailable; using vanilla emissive rendering", id, exception);
            }
        }
    }

    public static float scalarValue(VisualMaterial material, String name) {
        Map<String, Float> defaults = DEFINITIONS.getOrDefault(material.shader(), Map.of());
        float value = material.uniforms().getOrDefault(name, defaults.getOrDefault(name, 0f));
        if (name.equals("GlowStrength")) {
            value *= ForbiddenVisualConfig.GLOW_STRENGTH.get().floatValue();
        } else if (name.equals("FlowSpeed")) {
            value *= ForbiddenVisualConfig.FLOW_SPEED.get().floatValue();
        }
        return value;
    }

    static ShaderInstance bind(VisualMaterial material) {
        MaterialShader shader = LOADED.get(material.shader());
        if (shader == null || !available(material.shader())) {
            return GameRenderer.getRendertypeEntityTranslucentEmissiveShader();
        }
        shader.pipeline = material.pipeline();
        // Shared shaders must receive complete defaults for every batch, not while vertices are queued.
        for (String name : DEFINITIONS.get(material.shader()).keySet()) {
            Uniform uniform = shader.getUniform(name);
            if (uniform != null) {
                uniform.set(scalarValue(material, name));
            }
        }
        Uniform time = shader.getUniform("VisualTime");
        if (time != null) {
            time.set(ClientVisualClock.worldSeconds());
        }
        return shader;
    }
}
