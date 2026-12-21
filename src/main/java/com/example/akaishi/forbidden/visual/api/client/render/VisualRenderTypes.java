package com.example.akaishi.forbidden.visual.api.client.render;

import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import com.example.akaishi.forbidden.visual.internal.client.RenderTrace;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Material plus texture is the complete cache key; tint and opacity belong to vertices. */
public final class VisualRenderTypes extends RenderType {
    private record Key(VisualMaterial material, ResourceLocation texture, boolean viewOffset) { }

    private record VanillaKey(ResourceLocation texture, boolean additive, boolean smooth) { }

    private static final Map<Key, RenderType> CACHE = new HashMap<>();
    private static final Map<VanillaKey, RenderType> VANILLA_CACHE = new HashMap<>();
    private static final Map<RenderType, RenderType> COLOR_LAYERS = new java.util.IdentityHashMap<>();
    private static final TransparencyStateShard ADDITIVE = new TransparencyStateShard("forbidden_hex_additive", () -> {
        RenderSystem.enableBlend();
        // Keep emissive RGB additive while alpha remains a bounded coverage value for post-composite consumers.
        RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE,
                GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }, () -> {
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    });

    private VisualRenderTypes() {
        super("forbidden_hex_visual", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                256, false, true, () -> { }, () -> { });
    }

    public static RenderType material(ResourceLocation materialId, ResourceLocation texture) {
        return material(materialId, texture, false);
    }

    /** View-offset matches vanilla armor's layering; ordinary surfaces leave it false. */
    public static RenderType material(ResourceLocation materialId, ResourceLocation texture, boolean viewOffset) {
        return resolve(materialId, texture, viewOffset, Map.of());
    }

    /** Per-instance batch. Retain the returned type for endBatch, never cache an animated control tuple. */
    public static RenderType material(ResourceLocation materialId, ResourceLocation texture, Map<String, Float> overrides) {
        return resolve(materialId, texture, false, Objects.requireNonNull(overrides));
    }

    private static RenderType resolve(ResourceLocation materialId, ResourceLocation texture, boolean viewOffset,
                                      Map<String, Float> overrides) {
        Objects.requireNonNull(texture, "texture");
        VisualMaterial material = VisualMaterials.get(materialId);
        if (RenderTrace.active()) RenderTrace.material(materialId, material.shader(), ClientVisualShaders.reason(material));
        if (material.pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA || !ClientVisualShaders.available(material.shader())) {
            return RenderType.entityTranslucentEmissive(texture);
        }
        if (!overrides.isEmpty()) {
            // A pack can switch to a different program. Ignore an incompatible instance as a whole.
            if (ClientVisualShaders.controls(material.shader()).keySet().containsAll(overrides.keySet())) {
                return build(new Key(material.withUniforms(overrides), texture, viewOffset), "instance");
            }
        }
        return CACHE.computeIfAbsent(new Key(material, texture, viewOffset), key -> build(key, String.valueOf(CACHE.size())));
    }

    /** Per-layer state is bound when this batch is flushed. No global preview or material edits. */
    public static RenderType effect(ResourceLocation materialId, ResourceLocation texture,
                                    Map<String, Float> overrides, boolean smooth) {
        VisualMaterial base = VisualMaterials.get(materialId);
        if (base.pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA || !ClientVisualShaders.available(base.shader())) {
            return vanillaEffect(texture, base.pipeline() == VisualMaterial.Pipeline.ENERGY_ADDITIVE, smooth);
        }
        return build(new Key(effectMaterial(base, overrides), texture, false), "effect", smooth);
    }

    /** Cached vanilla emissive layer that preserves scene depth and respects additive/alpha blending. */
    public static RenderType vanillaEffect(ResourceLocation texture, boolean additive, boolean smooth) {
        Objects.requireNonNull(texture, "texture");
        return VANILLA_CACHE.computeIfAbsent(new VanillaKey(texture, additive, smooth), key -> {
            String name = "forbidden_hex_vanilla_effect_" + (key.additive() ? "add_" : "alpha_") + VANILLA_CACHE.size();
            return create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                    1024, false, !key.additive(), CompositeState.builder()
                            .setShaderState(new ShaderStateShard(GameRenderer::getRendertypeEntityTranslucentEmissiveShader))
                            .setTextureState(new TextureStateShard(key.texture(), key.smooth(), false))
                            .setTransparencyState(key.additive() ? ADDITIVE : TRANSLUCENT_TRANSPARENCY)
                            .setCullState(NO_CULL)
                            .setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setOverlayState(OVERLAY)
                            .setWriteMaskState(COLOR_WRITE)
                            .setOutputState(MAIN_TARGET)
                            .createCompositeState(false));
        });
    }

    /** Resolve overrides and auxiliary images identically for graph and RenderType draws. */
    public static VisualMaterial effectMaterial(VisualMaterial base, Map<String, Float> overrides) {
        if (ClientVisualShaders.controls(base.shader()).keySet().containsAll(overrides.keySet())) {
            base = base.withUniforms(overrides);
        }
        if (base.shader().equals(VisualMaterial.ENERGY) && base.textures().isEmpty()
                && base.uniforms().getOrDefault("forbidden_hex_EnergyTextureMix", 0f) > 0f) {
            base = new VisualMaterial(base.pipeline(), base.shader(), base.uniforms(), 2, VisualMaterial.ENERGY_TEXTURES);
        }
        return base;
    }

    private static RenderType build(Key key, String suffix) {
        return build(key, suffix, false);
    }

    private static RenderType build(Key key, String suffix, boolean smooth) {
        return create("forbidden_hex_visual_" + suffix, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                1024, false, true, CompositeState.builder()
                        .setShaderState(new ShaderStateShard(() -> ClientVisualShaders.bind(key.material())))
                        .setTextureState(new TextureStateShard(key.texture(), smooth, false))
                        .setTransparencyState(transparency(key.material().pipeline()))
                        .setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setLayeringState(key.viewOffset() ? VIEW_OFFSET_Z_LAYERING : NO_LAYERING)
                        .setWriteMaskState(COLOR_WRITE)
                        .setOutputState(MAIN_TARGET)
                        .createCompositeState(false));
    }

    private static TransparencyStateShard transparency(VisualMaterial.Pipeline pipeline) {
        return pipeline == VisualMaterial.Pipeline.ENERGY_ADDITIVE ? ADDITIVE : TRANSLUCENT_TRANSPARENCY;
    }

    static void applyMaterialTransparency(VisualMaterial.Pipeline pipeline) {
        transparency(pipeline).setupRenderState();
    }

    /** For fixed entity layers targeting the main framebuffer. Preserve the shader, test scene depth, never write it. */
    public static RenderType compositedEntity(RenderType layer) {
        return PostComposite.inScope() ? COLOR_LAYERS.computeIfAbsent(layer, ColorLayer::new) : layer;
    }

    private static final class ColorLayer extends RenderType {
        private ColorLayer(RenderType layer) {
            this(layer, null, false);
        }

        private ColorLayer(RenderType layer, ResourceLocation texture, boolean smooth) {
            super("forbidden_hex_composited_entity", layer.format(), layer.mode(), layer.bufferSize(), false,
                    layer.mode() == VertexFormat.Mode.QUADS, () -> {
                        layer.setupRenderState();
                        if (smooth) new TextureStateShard(texture, true, false).setupRenderState();
                        COLOR_WRITE.setupRenderState();
                    }, () -> {
                        COLOR_WRITE.clearRenderState();
                        layer.clearRenderState();
                    });
        }
    }

    static void clearCache() {
        COLOR_LAYERS.clear();
        VANILLA_CACHE.clear();
        CACHE.clear();
    }
}
