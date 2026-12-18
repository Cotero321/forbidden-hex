package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;
import org.lwjgl.opengl.GL20;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.slf4j.Logger;

import java.io.IOException;

/** Shader programs owned by the graph backend rather than by a material RenderType. */
public final class VisualPipelineShaders {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static ShaderInstance geometry;

    private VisualPipelineShaders() { }

    /** Command preflight runs outside the world callback, including on active packs. */
    public static boolean canPreview() {
        return geometry != null && !VisualLibrary.settings().forceVanillaRendering()
                && ClientShaderCompatibility.state() != ShaderCompatibility.State.UNKNOWN;
    }

    public static void geometry(ShaderInstance shader) { geometry = shader; }

    public static ShaderInstance geometry() {
        return geometry != null && (ClientShaderCompatibility.allowsCustomPrograms()
                || PostCompositeDispatcher.customProgramsInScope()) ? geometry : null;
    }

    /** Validate once per program load. Packs may redefine even the built-in energy shader. */
    public static boolean streamLayout(ShaderInstance shader, boolean textured) {
        return streamLayout(shader, textured, false);
    }

    public static boolean flowLayout(ShaderInstance shader) {
        return streamLayout(shader, true, true);
    }

    public static boolean soulLayout(ShaderInstance shader) {
        return commonTexturedLayout(shader, false) && GL20.glGetUniformLocation(shader.getId(), "forbidden_hex_SoulMode") >= 0
                && GL20.glGetUniformLocation(shader.getId(), "forbidden_hex_FadeDistance") >= 0
                && GL20.glGetUniformLocation(shader.getId(), "Sampler1") >= 0;
    }

    /** Layout accepted by the pipeline-owned material stream for registered mod shaders. */
    public static boolean materialLayout(ShaderInstance shader) {
        int program = shader.getId();
        int attributes = GL20.glGetProgrami(program, GL20.GL_ACTIVE_ATTRIBUTES);
        int normal = GL20.glGetAttribLocation(program, "Normal");
        return GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != 0
                && attributes == (normal < 0 ? 3 : 4)
                && GL20.glGetAttribLocation(program, "Position") == 0
                && GL20.glGetAttribLocation(program, "Color") == 1
                && GL20.glGetAttribLocation(program, "UV0") == 2
                && GL20.glGetAttribLocation(program, "UV1") < 0
                && GL20.glGetAttribLocation(program, "UV2") < 0
                && (normal < 0 || normal == 5)
                && shader.PROJECTION_MATRIX != null && shader.MODEL_VIEW_MATRIX != null
                && shader.COLOR_MODULATOR != null && shader.FOG_START != null && shader.FOG_END != null
                && shader.FOG_SHAPE != null
                && GL20.glGetUniformLocation(program, "FogShape") >= 0
                && GL20.glGetUniformLocation(program, "FogStart") >= 0
                && GL20.glGetUniformLocation(program, "FogEnd") >= 0
                && GL20.glGetUniformLocation(program, "ColorModulator") >= 0;
    }

    private static boolean streamLayout(ShaderInstance shader, boolean textured, boolean flow) {
        int program = shader.getId();
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0
                || GL20.glGetProgrami(program, GL20.GL_ACTIVE_ATTRIBUTES) != (flow ? 4 : textured ? 3 : 2)
                || GL20.glGetAttribLocation(program, "Position") != 0
                || GL20.glGetAttribLocation(program, "Color") != 1
                || shader.PROJECTION_MATRIX == null) return false;
        if (!textured) return true;
        return commonTexturedLayout(shader, flow) && (flow
                ? GL20.glGetAttribLocation(program, "Normal") == 5
                        && GL20.glGetUniformLocation(program, "forbidden_hex_Phase") >= 0
                : GL20.glGetUniformLocation(program, "GlowStrength") >= 0
                        && GL20.glGetUniformLocation(program, "AlphaCutoff") >= 0);
    }

    private static boolean commonTexturedLayout(ShaderInstance shader, boolean flow) {
        int program = shader.getId();
        return GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != 0
                && GL20.glGetProgrami(program, GL20.GL_ACTIVE_ATTRIBUTES) == (flow ? 4 : 3)
                && GL20.glGetAttribLocation(program, "Position") == 0
                && GL20.glGetAttribLocation(program, "Color") == 1
                && GL20.glGetAttribLocation(program, "UV0") == 2
                && (!flow || GL20.glGetAttribLocation(program, "Normal") == 5)
                && GL20.glGetUniformLocation(program, "Sampler0") >= 0
                && shader.PROJECTION_MATRIX != null && shader.MODEL_VIEW_MATRIX != null
                && shader.COLOR_MODULATOR != null && shader.FOG_START != null && shader.FOG_END != null
                && shader.FOG_SHAPE != null
                && GL20.glGetUniformLocation(program, "FogShape") >= 0
                && GL20.glGetUniformLocation(program, "FogStart") >= 0
                && GL20.glGetUniformLocation(program, "FogEnd") >= 0
                && GL20.glGetUniformLocation(program, "ColorModulator") >= 0;
    }

    public static void register(RegisterShadersEvent event) {
        geometry = null;
        try {
            ShaderInstance shader = new ShaderInstance(event.getResourceProvider(),
                    VisualLibrary.id("pipeline_geometry"), DefaultVertexFormat.POSITION_COLOR);
            if (!streamLayout(shader, false)) {
                shader.close();
                throw new IllegalStateException("Incompatible pipeline geometry layout");
            }
            event.registerShader(shader, loaded -> geometry = loaded);
        } catch (IOException | RuntimeException | LinkageError failure) {
            LOGGER.warn("Forbidden Hex pipeline geometry shader is unavailable", failure);
        }
    }
}
