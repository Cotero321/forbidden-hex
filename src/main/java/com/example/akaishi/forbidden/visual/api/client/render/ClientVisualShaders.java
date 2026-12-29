package com.example.akaishi.forbidden.visual.api.client.render;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.visual.api.client.post.SceneOptics;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualClock;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import com.example.akaishi.forbidden.visual.internal.client.VisualPipelineShaders;
import com.example.akaishi.forbidden.visual.internal.client.PostCompositeDispatcher;
import com.example.akaishi.forbidden.visual.internal.client.RenderTrace;

import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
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

/**
 * Registers NEW_ENTITY visual programs and resets their scalar parameters at batch submission.
 *
 * <p>The library ships {@link #ENERGY} and {@link #SIGIL_WEAVE}. Other mods register their own programs with
 * {@link #register} during mod construction; program files live under the registering mod namespace.
 */
@Mod.EventBusSubscriber(modid = VisualLibrary.NAMESPACE, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientVisualShaders {
    public static final ResourceLocation ENERGY = new ResourceLocation(VisualLibrary.NAMESPACE, "energy");
    public static final ResourceLocation SIGIL_WEAVE = new ResourceLocation(VisualLibrary.NAMESPACE, "sigil_weave");
    public static final ResourceLocation ASTRAL_FLOW = VisualMaterial.ASTRAL_FLOW;
    private static final Map<ResourceLocation, Map<String, Float>> DEFINITIONS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, MaterialShader> LOADED = new LinkedHashMap<>();
    private static final Map<ResourceLocation, java.util.Set<String>> OPTIONAL = new LinkedHashMap<>();
    private static boolean registrationClosed;

    static {
        register(ENERGY, Map.of("FlowSpeed", 0f, "GlowStrength", 1f,
                "PulseStrength", 0f, "PulseSpeed", 1.5f, "EdgeSoftness", 0f, "AlphaCutoff", 0.003f,
                "forbidden_hex_FlowHighlight", 0f, "forbidden_hex_FlowHighlightScale", 4f,
                "forbidden_hex_FlowHighlightWidth", 0.08f,
                "forbidden_hex_EnergyTextureMix", 0f),
                java.util.Set.of("forbidden_hex_EnergyTextureMix"));
        register(SIGIL_WEAVE, Map.of("SigilScale", 4f, "FlowSpeed", .72f,
                "PulseStrength", .22f, "GlowStrength", 1f, "EdgeSoftness", .06f, "AlphaCutoff", .004f));
        register(ASTRAL_FLOW, Map.ofEntries(
                Map.entry("Strength", 1f), Map.entry("Phase", -1f), Map.entry("FlowSpeed", .32f),
                Map.entry("Dissolve", 0f), Map.entry("Border", .065f), Map.entry("NoiseStrength", .6f),
                Map.entry("Polar", 1f), Map.entry("Fresnel", 0f), Map.entry("RampStrength", .85f),
                Map.entry("FrameRate", 10f), Map.entry("FlipStrength", .8f), Map.entry("Displace", 0f)));
    }

    private ClientVisualShaders() { }

    private static final class MaterialShader extends ShaderInstance {
        private VisualMaterial.Pipeline pipeline = VisualMaterial.Pipeline.SHADER_ALPHA;

        private final ResourceLocation program;
        private final Uniform afterComposite;
        private final Uniform softDistance;
        private final boolean hasSampler0;
        private final boolean softSampler;
        private final boolean energySamplers;
        private final boolean streamCompatible;
        private final int[] savedTextures;
        private Map<String, ResourceLocation> textures = Map.of();
        private boolean captured;
        private int savedUnit;

        private MaterialShader(ResourceProvider resources, ResourceLocation id) throws IOException {
            super(resources, id, DefaultVertexFormat.NEW_ENTITY);
            this.program = id;
            streamCompatible = id.equals(ENERGY) ? VisualPipelineShaders.streamLayout(this, true)
                    : id.equals(ASTRAL_FLOW) ? VisualPipelineShaders.flowLayout(this)
                    : id.equals(new ResourceLocation("forbidden_hex", "soul_thread"))
                            ? VisualPipelineShaders.soulLayout(this)
                            : VisualPipelineShaders.materialLayout(this);
            Uniform stage = getUniform("forbidden_hex_AfterComposite");
            afterComposite = stage != null && stage.getCount() == 1
                    && stage.getType() == Uniform.getTypeFromString("float") ? stage : null;
            Uniform control = getUniform("forbidden_hex_FadeDistance");
            softDistance = control != null && control.getCount() == 1
                    && control.getType() == Uniform.getTypeFromString("float") ? control : null;
            hasSampler0 = org.lwjgl.opengl.GL20.glGetUniformLocation(getId(), "Sampler0") >= 0;
            softSampler = softDistance != null && org.lwjgl.opengl.GL20.glGetUniformLocation(getId(), "Sampler1") >= 0;
            energySamplers = id.equals(ENERGY)
                    && org.lwjgl.opengl.GL20.glGetUniformLocation(getId(), "forbidden_hex_EnergyNoise") >= 0
                    && org.lwjgl.opengl.GL20.glGetUniformLocation(getId(), "forbidden_hex_EnergyRamp") >= 0
                    && org.lwjgl.opengl.GL20.glGetUniformLocation(getId(), "forbidden_hex_EnergyFlipbook") >= 0;
            savedTextures = new int[id.equals(ASTRAL_FLOW) ? 4 : energySamplers ? 3 : softSampler ? 1 : 0];
        }

        private void validateLayout(ResourceProvider resources) throws IOException {
            if (!program.equals(ASTRAL_FLOW)) return;
            // ShaderInstance assigns texture units in JSON order. Reject packs that would remap scene depth.
            String[] expected = {"Sampler0", "Sampler1", "forbidden_hex_Noise", "forbidden_hex_Ramp", "forbidden_hex_Flipbook"};
            try (var reader = resources.openAsReader(program.withPath("shaders/core/" + program.getPath() + ".json"))) {
                var slots = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("samplers");
                if (slots.size() != expected.length) throw new IllegalArgumentException("Invalid astral sampler count");
                for (int i = 0; i < expected.length; i++) {
                    String name = expected[i];
                    if (!name.equals(slots.get(i).getAsJsonObject().get("name").getAsString())
                            || org.lwjgl.opengl.GL20.glGetUniformLocation(getId(), name) < 0) {
                        throw new IllegalArgumentException("Invalid astral sampler " + name);
                    }
                }
            }
            if (!softSampler) throw new IllegalArgumentException("Missing astral depth control");
            for (String name : new String[] {"forbidden_hex_LightPosition", "forbidden_hex_LightColor"}) {
                var matrix = getUniform(name);
                if (matrix == null || matrix.getCount() != 16 || matrix.getType() != Uniform.getTypeFromString("matrix4x4")) {
                    throw new IllegalArgumentException("Missing astral light matrix " + name);
                }
            }
        }

        @Override
        public void apply() {
            if (savedTextures.length > 0 && !captured) {
                savedUnit = GlStateManager._getActiveTexture();
                for (int i = 0; i < savedTextures.length; i++) {
                    GlStateManager._activeTexture(GL13.GL_TEXTURE1 + i);
                    savedTextures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                }
                captured = true;
                GlStateManager._activeTexture(savedUnit);
            }
            try {
                if (program.equals(ASTRAL_FLOW)) {
                    var manager = Minecraft.getInstance().getTextureManager();
                    // Named samplers survive BufferUploader's Sampler0..11 assignments.
                    setSampler("forbidden_hex_Noise", manager.getTexture(textures.get("noise")));
                    setSampler("forbidden_hex_Ramp", manager.getTexture(textures.get("ramp")));
                    setSampler("forbidden_hex_Flipbook", manager.getTexture(textures.get("flipbook")));
                    GlStateManager._activeTexture(savedUnit);
                } else if (program.equals(ENERGY) && energySamplers) {
                    var manager = Minecraft.getInstance().getTextureManager();
                    if (!textures.isEmpty()) {
                        setSampler("forbidden_hex_EnergyNoise", manager.getTexture(textures.get("noise")));
                        setSampler("forbidden_hex_EnergyRamp", manager.getTexture(textures.get("ramp")));
                        setSampler("forbidden_hex_EnergyFlipbook", manager.getTexture(textures.get("flipbook")));
                    } else {
                        var white = manager.getTexture(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.WHITE);
                        setSampler("forbidden_hex_EnergyNoise", white);
                        setSampler("forbidden_hex_EnergyRamp", white);
                        setSampler("forbidden_hex_EnergyFlipbook", white);
                    }
                    GlStateManager._activeTexture(savedUnit);
                }
                super.apply();
                VisualRenderTypes.applyMaterialTransparency(pipeline);
                RenderTrace.bind(program);
            } catch (RuntimeException failure) {
                restoreSampler();
                throw failure;
            }
        }

        @Override
        public void clear() {
            try { super.clear(); }
            finally { restoreSampler(); }
        }

        private void restoreSampler() {
            if (!captured) return;
            for (int i = 0; i < savedTextures.length; i++) {
                GlStateManager._activeTexture(GL13.GL_TEXTURE1 + i);
                GlStateManager._bindTexture(savedTextures[i]);
            }
            GlStateManager._activeTexture(savedUnit);
            captured = false;
        }
    }

    /** Call during client initialization, before the first shader reload. */
    public static void register(ResourceLocation id, Map<String, Float> defaults) {
        register(id, defaults, java.util.Set.of());
    }

    /** Older shader packs can omit new controls while retaining the original required interface. */
    public static void register(ResourceLocation id, Map<String, Float> defaults, java.util.Set<String> optional) {
        if (!defaults.keySet().containsAll(optional)) throw new IllegalArgumentException("Unknown optional control");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(defaults, "defaults");
        if (registrationClosed) {
            throw new IllegalStateException("Visual shaders must be registered before the first shader reload");
        }
        if (defaults.size() > 32) {
            throw new IllegalArgumentException("A visual shader supports at most 32 scalar defaults");
        }
        defaults.forEach((name, value) -> VisualMaterial.validateUniform(id, name, value));
        if (DEFINITIONS.putIfAbsent(id, Map.copyOf(defaults)) != null) {
            throw new IllegalArgumentException("Duplicate visual shader: " + id);
        }
        OPTIONAL.put(id, java.util.Set.copyOf(optional));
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

    /** Also {@code true} inside a {@link PostCompositeLayer} call, unless vanilla rendering is forced. */
    public static boolean energyStreamAvailable() {
        return streamAvailable(ENERGY);
    }

    public static boolean streamAvailable(ResourceLocation id) {
        MaterialShader shader = LOADED.get(id);
        return shader != null && shader.streamCompatible && available(id);
    }

    public static boolean available(ResourceLocation id) {
        return VisualLibrary.settings().energyShaders() && LOADED.containsKey(id)
                && (ClientShaderCompatibility.allowsCustomPrograms() || PostCompositeDispatcher.customProgramsInScope());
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
                    shader.validateLayout(event.getResourceProvider());
                    for (String name : DEFINITIONS.get(id).keySet()) {
                        Uniform uniform = shader.getUniform(uniformName(id, name));
                        if (uniform == null && OPTIONAL.get(id).contains(name)) continue;
                        if (uniform == null || uniform.getCount() != 1 || uniform.getType() != Uniform.getTypeFromString("float")) {
                            throw new IllegalArgumentException("Missing or non-scalar float uniform: " + name);
                        }
                    }
                    event.registerShader(shader, loaded -> {
                        LOADED.put(id, shader);
                        LogUtils.getLogger().info("Loaded visual shader {}", id);
                    });
                } catch (IOException | RuntimeException exception) {
                    shader.close();
                    throw exception;
                }
            } catch (IOException | RuntimeException exception) {
                LogUtils.getLogger().warn("Visual shader {} unavailable; using vanilla emissive rendering", id, exception);
            }
        }
    }

    static Map<String, Float> controls(ResourceLocation id) {
        return DEFINITIONS.getOrDefault(id, Map.of());
    }

    public static int registeredCount() {
        return DEFINITIONS.size();
    }

    public static int loadedCount() {
        return LOADED.size();
    }

    public static boolean supportsSoftIntersection(ResourceLocation id) {
        var shader = LOADED.get(id);
        return shader != null && shader.softSampler;
    }

    public static boolean hasSampler0(ShaderInstance shader) {
        if (shader instanceof MaterialShader materialShader) {
            return materialShader.hasSampler0;
        }
        return shader != null && org.lwjgl.opengl.GL20.glGetUniformLocation(shader.getId(), "Sampler0") >= 0;
    }

    static boolean hasControl(ResourceLocation id, String name) {
        return LOADED.containsKey(id) && LOADED.get(id).getUniform(uniformName(id, name)) != null;
    }

    private static String uniformName(ResourceLocation id, String name) {
        return ASTRAL_FLOW.equals(id) ? "forbidden_hex_" + name : name;
    }

    public static String reason(VisualMaterial material) {
        if (material.pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA) return "emissive";
        if (VisualLibrary.settings().forceVanillaRendering()) return "forced";
        if (!VisualLibrary.settings().energyShaders()) return "disabled";
        if (!LOADED.containsKey(material.shader())) return "missing-program";
        if (!available(material.shader())) return "blocked-" + ClientShaderCompatibility.state();
        return "custom";
    }

    public static float scalarValue(VisualMaterial material, String name) {
        Map<String, Float> defaults = DEFINITIONS.getOrDefault(material.shader(), Map.of());
        float value = material.uniforms().getOrDefault(name, defaults.getOrDefault(name, 0f));
        if (name.equals("GlowStrength") || (material.shader().equals(ASTRAL_FLOW) && name.equals("Strength"))) {
            value *= (float) VisualLibrary.settings().glowStrength();
        } else if (name.equals("FlowSpeed")) {
            value *= (float) VisualLibrary.settings().flowSpeed();
        }
        return value;
    }

    /** Binds the material program with its scalar uniforms reset; vanilla emissive program when unavailable. */
    public static ShaderInstance bind(VisualMaterial material) {
        MaterialShader shader = LOADED.get(material.shader());
        if (shader == null || !available(material.shader())) {
            return GameRenderer.getRendertypeEntityTranslucentEmissiveShader();
        }
        shader.pipeline = material.pipeline();
        shader.textures = material.textures();
        if (material.shader().equals(ASTRAL_FLOW)) SceneOptics.applyLights(shader);
        // Shared shaders must receive complete defaults for every batch, not while vertices are queued.
        for (String name : DEFINITIONS.get(material.shader()).keySet()) {
            Uniform uniform = shader.getUniform(uniformName(material.shader(), name));
            if (uniform != null) {
                uniform.set(scalarValue(material, name));
            }
        }
        if (shader.afterComposite != null) {
            boolean world = Math.abs(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().m33()) < .5f;
            shader.afterComposite.set(world && PostComposite.inScope() ? 1f : 0f);
        }
        if (shader.softDistance != null) shader.softDistance.set(SoftIntersection.distance(material.shader()));
        Uniform time = shader.getUniform("VisualTime");
        if (time != null) {
            time.set(ClientVisualClock.worldSeconds());
        }
        return shader;
    }
}
