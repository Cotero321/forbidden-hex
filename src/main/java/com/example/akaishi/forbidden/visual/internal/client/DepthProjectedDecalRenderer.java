package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

import java.nio.FloatBuffer;

/**
 * Depth-reconstructed world-space projected decal renderer for terrain-conforming ground circles,
 * scorch rings, and planar runes.
 *
 * <p>Reuses {@link FrameSnapshotPool}'s shared scene depth snapshot to project radial procedural rings
 * onto arbitrary stairs, slopes, and uneven blocks without floating or z-fighting. Automatically falls
 * back to planar quads in {@link VisualEffectRuntime} when custom programs or depth snapshots are unavailable.</p>
 */
public final class DepthProjectedDecalRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final String DECAL_VERTEX_GLSL = """
            #version 150 core

            in vec3 Position;

            uniform mat4 forbidden_hex_ModelViewMat;
            uniform mat4 forbidden_hex_ProjMat;

            void main() {
                gl_Position = forbidden_hex_ProjMat * forbidden_hex_ModelViewMat * vec4(Position, 1.0);
            }
            """;

    static final String DECAL_FRAGMENT_GLSL = """
            #version 150 core

            uniform sampler2D forbidden_hex_DepthTex;
            uniform mat4 forbidden_hex_InvViewProjToDecal;
            uniform vec4 forbidden_hex_Color;
            uniform vec4 forbidden_hex_Accent;
            uniform float forbidden_hex_Time;
            uniform float forbidden_hex_Dissolve;
            uniform float forbidden_hex_NoiseStrength;
            uniform float forbidden_hex_GlowStrength;
            uniform float forbidden_hex_AfterComposite;

            out vec4 fragColor;

            float forbidden_hex_hash21(vec2 p) {
                p = fract(p * vec2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return fract(p.x * p.y);
            }

            float forbidden_hex_valueNoise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                f = f * f * (3.0 - 2.0 * f);
                float a = forbidden_hex_hash21(i);
                float b = forbidden_hex_hash21(i + vec2(1.0, 0.0));
                float c = forbidden_hex_hash21(i + vec2(0.0, 1.0));
                float d = forbidden_hex_hash21(i + vec2(1.0, 1.0));
                return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
            }

            void main() {
                ivec2 texSize = textureSize(forbidden_hex_DepthTex, 0);
                if (texSize.x <= 1 || texSize.y <= 1) discard;
                ivec2 coord = clamp(ivec2(gl_FragCoord.xy), ivec2(0), texSize - ivec2(1));
                float depth = texelFetch(forbidden_hex_DepthTex, coord, 0).r;
                if (!(depth >= 0.0 && depth < 0.99999)) discard;

                vec2 ndcXY = (gl_FragCoord.xy / vec2(texSize)) * 2.0 - 1.0;
                vec4 localPos = forbidden_hex_InvViewProjToDecal * vec4(ndcXY, depth * 2.0 - 1.0, 1.0);
                if (abs(localPos.w) < 1e-5) discard;
                vec3 p = localPos.xyz / localPos.w;
                if (abs(p.x) > 1.0 || abs(p.y) > 1.0 || abs(p.z) > 1.0) discard;

                float r = length(p.xz);
                if (r > 1.0) discard;

                float ang = atan(p.z, p.x);
                float n = forbidden_hex_valueNoise(p.xz * 4.5 + vec2(forbidden_hex_Time * 0.35, -forbidden_hex_Time * 0.25));
                float ringOuter = smoothstep(0.98, 0.88, r) * smoothstep(0.70, 0.84, r);
                float ringInner = smoothstep(0.56, 0.48, r) * smoothstep(0.36, 0.46, r);
                float runes = 0.5 + 0.5 * sin(ang * 12.0 + forbidden_hex_Time * 1.6);
                float radialMask = clamp(ringOuter * (0.72 + 0.28 * runes) + ringInner * 0.78 + (1.0 - r) * 0.32, 0.0, 1.0);
                float verticalFade = smoothstep(1.0, 0.45, abs(p.y));

                float erosion = clamp((1.0 - r) * 0.62 + mix(0.5, n, forbidden_hex_NoiseStrength) * 0.38, 0.0, 1.0);
                float edge = erosion - mix(-0.1, 1.1, forbidden_hex_Dissolve);
                float cov = smoothstep(-0.04, 0.04, edge);
                float rim = (1.0 - smoothstep(0.0, 0.12, edge)) * smoothstep(0.0, 0.1, forbidden_hex_Dissolve);

                float alpha = forbidden_hex_Color.a * radialMask * verticalFade * cov;
                if (alpha <= 0.004) discard;

                float stageScale = forbidden_hex_AfterComposite > 0.5 ? 0.85 : 1.0;
                vec3 rgb = mix(forbidden_hex_Color.rgb, forbidden_hex_Accent.rgb, clamp(ringOuter + rim * 0.85, 0.0, 1.0));
                rgb *= (0.9 + 0.45 * forbidden_hex_GlowStrength) * stageScale;
                fragColor = vec4(rgb, alpha);
            }
            """;

    private static final float[] UNIT_CUBE_VERTS = {
            // 12 triangles (36 vertices) of [-1, 1]^3
            -1,-1,-1,  -1,-1, 1,  -1, 1, 1,   -1,-1,-1,  -1, 1, 1,  -1, 1,-1,
             1,-1, 1,   1,-1,-1,   1, 1,-1,    1,-1, 1,   1, 1,-1,   1, 1, 1,
            -1,-1,-1,   1,-1,-1,   1,-1, 1,   -1,-1,-1,   1,-1, 1,  -1,-1, 1,
            -1, 1, 1,   1, 1, 1,   1, 1,-1,   -1, 1, 1,   1, 1,-1,  -1, 1,-1,
            -1,-1, 1,   1,-1, 1,   1, 1, 1,   -1,-1, 1,   1, 1, 1,  -1, 1, 1,
             1,-1,-1,  -1,-1,-1,  -1, 1,-1,    1,-1,-1,  -1, 1,-1,   1, 1,-1
    };

    private static final FloatBuffer MAT_BUF_1 = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer MAT_BUF_2 = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer MAT_BUF_3 = BufferUtils.createFloatBuffer(16);

    private static int program;
    private static int vao;
    private static int vbo;
    private static boolean initialized;
    private static boolean faulted;
    private static int uMv = -1, uProj = -1, uDepth = -1, uInvVpToDecal = -1;
    private static int uColor = -1, uAccent = -1, uTime = -1, uDissolve = -1, uNoise = -1, uGlow = -1, uAfter = -1;

    private DepthProjectedDecalRenderer() {
    }

    public static boolean isAvailable() {
        var settings = VisualLibrary.settings();
        return !faulted
                && settings.postEffects()
                && settings.postStrength() > 0.0
                && settings.energyShaders()
                && !settings.forceVanillaRendering()
                && (ClientShaderCompatibility.allowsCustomPrograms() || PostComposite.deferred());
    }

    /**
     * Attempts to draw a depth-projected decal volume. Returns {@code true} if drawn via depth projection,
     * or {@code false} if the caller should fall back to a flat planar ring/quad.
     */
    public static boolean draw(VisualPipelineFrame frame, Matrix4f decalModelView,
                               float radius, float depthHalfHeight,
                               int colorRgb, int accentRgb, float alpha,
                               float timeSec, float dissolve, float noiseStrength, float glowStrength) {
        if (!isAvailable() || alpha <= 0.004f || radius <= 0.02f || depthHalfHeight <= 0.02f) return false;
        int depthTexId = SoftIntersection.acquireSharedDepthTexture();
        if (depthTexId <= 0) return false;

        if (!ensureInitialized()) return false;

        Matrix4f boxMv = new Matrix4f(decalModelView).scale(radius, depthHalfHeight, radius);
        Matrix4f proj = frame.projection();
        Matrix4f mvp = new Matrix4f(proj).mul(boxMv);
        if (!mvp.isFinite() || Math.abs(mvp.determinant()) < 1e-7f) return false;
        Matrix4f invMvp = new Matrix4f(mvp).invert();

        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevActiveTex = GlStateManager._getActiveTexture();
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevTex1 = 0;

        try {
            BufferUploader.invalidate();
            GL20.glUseProgram(program);
            boxMv.get(MAT_BUF_1);
            proj.get(MAT_BUF_2);
            invMvp.get(MAT_BUF_3);
            GL20.glUniformMatrix4fv(uMv, false, MAT_BUF_1);
            GL20.glUniformMatrix4fv(uProj, false, MAT_BUF_2);
            GL20.glUniformMatrix4fv(uInvVpToDecal, false, MAT_BUF_3);
            GL20.glUniform4f(uColor,
                    ((colorRgb >>> 16) & 255) / 255f, ((colorRgb >>> 8) & 255) / 255f, (colorRgb & 255) / 255f, alpha);
            GL20.glUniform4f(uAccent,
                    ((accentRgb >>> 16) & 255) / 255f, ((accentRgb >>> 8) & 255) / 255f, (accentRgb & 255) / 255f, 1f);
            GL20.glUniform1f(uTime, timeSec);
            GL20.glUniform1f(uDissolve, dissolve);
            GL20.glUniform1f(uNoise, noiseStrength);
            GL20.glUniform1f(uGlow, glowStrength * (float) VisualLibrary.settings().glowStrength());
            GL20.glUniform1f(uAfter, PostComposite.inScope() ? 1f : 0f);
            GL20.glUniform1i(uDepth, 1);

            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            prevTex1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GlStateManager._bindTexture(depthTexId);

            // Render back faces with depth test disabled so the decal remains visible even when the camera is inside the box.
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_FRONT);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();

            GL30.glBindVertexArray(vao);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 36);
            return true;
        } catch (RuntimeException failure) {
            faulted = true;
            LOGGER.warn("[ForbiddenHex] Depth-projected decal renderer faulted; falling back to planar decals", failure);
            return false;
        } finally {
            GL11.glCullFace(GL11.GL_BACK);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(prevTex1);
            GlStateManager._activeTexture(prevActiveTex);
            GL30.glBindVertexArray(prevVao);
            GL20.glUseProgram(prevProgram);
            if (prevBlend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (prevDepthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.depthMask(prevDepthMask);
            if (prevCull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            BufferUploader.invalidate();
        }
    }

    public static void destroyGpu() {
        if (!RenderSystem.isOnRenderThread()) return;
        if (program != 0) {
            GL20.glDeleteProgram(program);
            program = 0;
        }
        if (vao != 0) {
            GL30.glDeleteVertexArrays(vao);
            vao = 0;
        }
        if (vbo != 0) {
            GL15.glDeleteBuffers(vbo);
            vbo = 0;
        }
        initialized = false;
    }

    private static boolean ensureInitialized() {
        if (faulted) return false;
        if (initialized) return true;
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevVbo = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int vs = 0, fs = 0;
        try {
            vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
            GL20.glShaderSource(vs, DECAL_VERTEX_GLSL);
            GL20.glCompileShader(vs);
            if (GL20.glGetShaderi(vs, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException("decal vertex compile failed: " + GL20.glGetShaderInfoLog(vs));
            }
            fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
            GL20.glShaderSource(fs, DECAL_FRAGMENT_GLSL);
            GL20.glCompileShader(fs);
            if (GL20.glGetShaderi(fs, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException("decal fragment compile failed: " + GL20.glGetShaderInfoLog(fs));
            }
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vs);
            GL20.glAttachShader(program, fs);
            GL20.glBindAttribLocation(program, 0, "Position");
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                throw new IllegalStateException("decal link failed: " + GL20.glGetProgramInfoLog(program));
            }

            uMv = GL20.glGetUniformLocation(program, "forbidden_hex_ModelViewMat");
            uProj = GL20.glGetUniformLocation(program, "forbidden_hex_ProjMat");
            uDepth = GL20.glGetUniformLocation(program, "forbidden_hex_DepthTex");
            uInvVpToDecal = GL20.glGetUniformLocation(program, "forbidden_hex_InvViewProjToDecal");
            uColor = GL20.glGetUniformLocation(program, "forbidden_hex_Color");
            uAccent = GL20.glGetUniformLocation(program, "forbidden_hex_Accent");
            uTime = GL20.glGetUniformLocation(program, "forbidden_hex_Time");
            uDissolve = GL20.glGetUniformLocation(program, "forbidden_hex_Dissolve");
            uNoise = GL20.glGetUniformLocation(program, "forbidden_hex_NoiseStrength");
            uGlow = GL20.glGetUniformLocation(program, "forbidden_hex_GlowStrength");
            uAfter = GL20.glGetUniformLocation(program, "forbidden_hex_AfterComposite");

            vao = GL30.glGenVertexArrays();
            vbo = GL15.glGenBuffers();
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            FloatBuffer verts = BufferUtils.createFloatBuffer(UNIT_CUBE_VERTS.length);
            verts.put(UNIT_CUBE_VERTS).flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, verts, GL15.GL_STATIC_DRAW);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 12, 0L);
            GL20.glEnableVertexAttribArray(0);
            initialized = true;
            return true;
        } catch (RuntimeException failure) {
            destroyGpu();
            faulted = true;
            LOGGER.warn("[ForbiddenHex] Depth-projected decal init failed; using planar fallback", failure);
            return false;
        } finally {
            if (vs != 0) GL20.glDeleteShader(vs);
            if (fs != 0) GL20.glDeleteShader(fs);
            GL30.glBindVertexArray(prevVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevVbo);
        }
    }
}
