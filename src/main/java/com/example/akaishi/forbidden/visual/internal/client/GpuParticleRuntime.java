package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL40;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-only OpenGL 4.3 Compute + Indirect Draw GPU particle runtime with strict GL state isolation
 * and automatic CPU fallback.
 *
 * <p>Registered as a unified {@link VisualEffectRuntime} bloom contributor so GPU particles automatically
 * respect {@link PostComposite} shader-pack post-composite staging, receive 6-pass isolated bloom via
 * {@link VisualBloomProbe}, and share {@link FrameSnapshotPool} scene depth for soft intersection fading.</p>
 */
public final class GpuParticleRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation CONTRIBUTOR_ID = ResourceLocation.tryBuild("forbidden_hex", "gpu_particles");
    private static final double ANCHOR_REBASE_DISTANCE = 256.0;
    private static final int INDIRECT_COMMAND_INT_COUNT = 4;

    private static final class ActiveForceField {
        final GpuParticles.ForceField field;
        float remainingSec;

        ActiveForceField(GpuParticles.ForceField field) {
            this.field = field;
            this.remainingSec = field.durationSec();
        }
    }

    private static final List<GpuParticles.EmitRequest> QUEUED_EMITS = new ArrayList<>();
    private static final List<ActiveForceField> FORCE_FIELDS = new ArrayList<>();
    private static final GpuParticleLayout.CpuFallbackSim CPU_FALLBACK =
            new GpuParticleLayout.CpuFallbackSim(GpuParticleLayout.CPU_FALLBACK_CAPACITY);

    private static final ByteBuffer EMIT_STAGING = BufferUtils.createByteBuffer(
            GpuParticleLayout.MAX_EMIT_DESCS_PER_FRAME * GpuParticleLayout.EMIT_DESC_STRIDE);
    private static final long EMIT_STAGING_ADDR = MemoryUtil.memAddress(EMIT_STAGING);
    private static final ByteBuffer FORCE_STAGING = BufferUtils.createByteBuffer(
            GpuParticleLayout.MAX_FORCE_FIELDS * GpuParticleLayout.FORCE_FIELD_STRIDE);
    private static final long FORCE_STAGING_ADDR = MemoryUtil.memAddress(FORCE_STAGING);
    private static final ByteBuffer INDIRECT_RESET = BufferUtils.createByteBuffer(GpuParticleLayout.INDIRECT_COMMAND_BYTES);
    private static final FloatBuffer MAT_BUF_1 = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer MAT_BUF_2 = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer MAT_BUF_3 = BufferUtils.createFloatBuffer(16);

    static {
        INDIRECT_RESET.putInt(0, 4); // 4 vertices per GL_TRIANGLE_STRIP quad
        INDIRECT_RESET.putInt(4, 0); // instanceCount = 0 before sim compaction
        INDIRECT_RESET.putInt(8, 0); // first = 0
        INDIRECT_RESET.putInt(12, 0); // baseInstance = 0
    }

    private static boolean registered;
    private static boolean glProbed;
    private static boolean gl43Supported;
    private static boolean gpuInitialized;
    private static boolean faulted;
    private static String faultReason = "";
    private static int gpuCapacity = GpuParticles.DEFAULT_CAPACITY;
    private static int emitCursor;
    private static int seedCounter = 1;
    private static long activeGraceUntilNanos;
    private static long lastSimNanos;
    private static float simTimeSec;
    private static long lastSimulatedViewId = Long.MIN_VALUE;

    private static boolean anchorInitialized;
    private static double anchorX, anchorY, anchorZ;

    private static long totalEmitted;
    private static long totalDispatches;

    // GL handles (0 = unallocated)
    private static int emitProgram;
    private static int simProgram;
    private static int renderProgram;
    private static int emptyVao;
    private static int particleSsbo;
    private static int emitSsbo;
    private static int aliveSsbo;
    private static int indirectSsbo;
    private static int forceSsbo;

    // Cached uniform locations
    private static int uEmitDescCount = -1, uTotalEmitCount = -1, uBaseCursor = -1, uEmitMaxParticles = -1;
    private static int uSimMaxParticles = -1, uSimForceCount = -1, uSimDt = -1, uSimTime = -1;
    private static int uSimOriginDelta = -1, uSimAnchorWorld = -1;
    private static int uRenModelView = -1, uRenProj = -1, uRenCamRel = -1, uRenCamRight = -1, uRenCamUp = -1;
    private static int uRenGlowMult = -1, uRenDepthTex = -1, uRenInvProj = -1;
    private static int uRenSoftFade = -1, uRenFogStart = -1, uRenFogEnd = -1, uRenAfterComposite = -1;

    private GpuParticleRuntime() {
    }

    public static void register() {
        RenderSystem.assertOnRenderThreadOrInit();
        if (registered) return;
        registered = true;
        VisualEffectRuntime.registerBloomContributor(CONTRIBUTOR_ID, GpuParticleRuntime::hasWork, GpuParticleRuntime::renderPass);
    }

    public static boolean isGpuActive() {
        return gl43Supported && gpuInitialized && !faulted && canUseGpuPath();
    }

    public static void emit(GpuParticles.EmitRequest request) {
        if (!RenderSystem.isOnRenderThread()) return;
        if (QUEUED_EMITS.size() >= GpuParticleLayout.MAX_EMIT_DESCS_PER_FRAME) return;
        QUEUED_EMITS.add(request);
        long graceNanos = (long) (Math.max(1.0f, request.maxLifeSec() + 0.5f) * 1_000_000_000L);
        long until = System.nanoTime() + graceNanos;
        if (until > activeGraceUntilNanos) activeGraceUntilNanos = until;
    }

    public static void addForceField(GpuParticles.ForceField field) {
        if (!RenderSystem.isOnRenderThread()) return;
        if (FORCE_FIELDS.size() >= GpuParticleLayout.MAX_FORCE_FIELDS) {
            FORCE_FIELDS.remove(0);
        }
        FORCE_FIELDS.add(new ActiveForceField(field));
    }

    public static boolean hasWork() {
        if (!QUEUED_EMITS.isEmpty() || CPU_FALLBACK.liveCount() > 0) return true;
        return gpuInitialized && !faulted && System.nanoTime() < activeGraceUntilNanos;
    }

    public static void clearParticles() {
        QUEUED_EMITS.clear();
        FORCE_FIELDS.clear();
        CPU_FALLBACK.clear();
        activeGraceUntilNanos = 0L;
        anchorInitialized = false;
        lastSimNanos = 0L;
        lastSimulatedViewId = Long.MIN_VALUE;
        if (gpuInitialized && RenderSystem.isOnRenderThread()) {
            zeroParticlePool();
        }
    }

    public static void destroyGpu() {
        QUEUED_EMITS.clear();
        FORCE_FIELDS.clear();
        CPU_FALLBACK.clear();
        activeGraceUntilNanos = 0L;
        anchorInitialized = false;
        lastSimNanos = 0L;
        lastSimulatedViewId = Long.MIN_VALUE;
        if (!RenderSystem.isOnRenderThread()) return;
        deleteProgram(emitProgram);
        deleteProgram(simProgram);
        deleteProgram(renderProgram);
        emitProgram = simProgram = renderProgram = 0;
        if (emptyVao != 0) {
            GL30.glDeleteVertexArrays(emptyVao);
            emptyVao = 0;
        }
        deleteBuffer(particleSsbo);
        deleteBuffer(emitSsbo);
        deleteBuffer(aliveSsbo);
        deleteBuffer(indirectSsbo);
        deleteBuffer(forceSsbo);
        particleSsbo = emitSsbo = aliveSsbo = indirectSsbo = forceSsbo = 0;
        gpuInitialized = false;
    }

    public static GpuParticles.Stats stats() {
        String backend = faulted ? "FAULTED_CPU_FALLBACK"
                : !canUseGpuPath() ? "CPU_FALLBACK_CONFIG"
                : gpuInitialized ? "GL43_COMPUTE_INDIRECT"
                : glProbed && !gl43Supported ? "CPU_FALLBACK_NO_GL43"
                : "AWAITING_FIRST_EMIT";
        long vram = gpuInitialized
                ? (long) gpuCapacity * (GpuParticleLayout.PARTICLE_STRIDE + 4L)
                + (long) GpuParticleLayout.MAX_EMIT_DESCS_PER_FRAME * GpuParticleLayout.EMIT_DESC_STRIDE
                + (long) GpuParticleLayout.MAX_FORCE_FIELDS * GpuParticleLayout.FORCE_FIELD_STRIDE
                + GpuParticleLayout.INDIRECT_COMMAND_BYTES
                : 0L;
        return new GpuParticles.Stats(
                backend, gl43Supported, faulted, faultReason,
                gpuCapacity, QUEUED_EMITS.size(), FORCE_FIELDS.size(),
                totalEmitted, totalDispatches, CPU_FALLBACK.liveCount(), vram);
    }

    private static boolean canUseGpuPath() {
        var settings = VisualLibrary.settings();
        return settings.gpuParticles()
                && !settings.forceVanillaRendering()
                && settings.energyShaders()
                && (ClientShaderCompatibility.allowsCustomPrograms() || PostComposite.deferred());
    }

    private static void renderPass(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        VisualPipelineFrame frame = pass.frame();
        if (frame.level() != Minecraft.getInstance().level) return;

        long now = System.nanoTime();
        long viewId = PostCompositeDispatcher.currentViewId();
        boolean paused = Minecraft.getInstance().isPaused();
        float dt = 0f;
        boolean shouldStep = (viewId != lastSimulatedViewId);
        if (shouldStep) {
            lastSimulatedViewId = viewId;
            if (!paused && lastSimNanos != 0L) {
                dt = (float) ((now - lastSimNanos) * 1.0e-9d);
                if (!Float.isFinite(dt) || dt < 0f) dt = 0f;
                if (dt > 0.05f) dt = 0.05f;
                simTimeSec += dt;
            }
            lastSimNanos = now;
        }

        if (canUseGpuPath() && ensureGpuReady()) {
            try {
                runGpuPath(frame, dt, shouldStep);
                return;
            } catch (RuntimeException failure) {
                tripFault("gpu_runtime_error: " + failure.getMessage(), failure);
            }
        }

        runCpuFallbackPath(pass, frame, dt, shouldStep);
    }

    private static boolean ensureGpuReady() {
        if (faulted) return false;
        int desiredCap = Math.max(GpuParticles.MIN_CAPACITY,
                Math.min(GpuParticles.MAX_CAPACITY, VisualLibrary.settings().gpuParticleMaxCount()));
        if (gpuInitialized && desiredCap != gpuCapacity) {
            destroyGpu();
        }
        if (gpuInitialized) return true;
        if (!glProbed) {
            glProbed = true;
            var caps = GL.getCapabilities();
            gl43Supported = caps != null && caps.OpenGL43
                    || (caps != null && caps.GL_ARB_compute_shader
                    && caps.GL_ARB_shader_storage_buffer_object
                    && caps.GL_ARB_draw_indirect);
            if (!gl43Supported) {
                LOGGER.info("[ForbiddenHex] OpenGL 4.3 compute unavailable; GPU particle engine using CPU fallback");
                return false;
            }
        }
        if (!gl43Supported) return false;

        try {
            gpuCapacity = desiredCap;
            emitProgram = compileComputeProgram("gpu_particle_emit", GpuParticleShaders.EMIT_COMPUTE_GLSL);
            simProgram = compileComputeProgram("gpu_particle_sim", GpuParticleShaders.SIM_COMPUTE_GLSL);
            renderProgram = compileRenderProgram("gpu_particle_render",
                    GpuParticleShaders.RENDER_VERTEX_GLSL, GpuParticleShaders.RENDER_FRAGMENT_GLSL);

            uEmitDescCount = GL20.glGetUniformLocation(emitProgram, "forbidden_hex_EmitDescCount");
            uTotalEmitCount = GL20.glGetUniformLocation(emitProgram, "forbidden_hex_TotalEmitCount");
            uBaseCursor = GL20.glGetUniformLocation(emitProgram, "forbidden_hex_BaseCursor");
            uEmitMaxParticles = GL20.glGetUniformLocation(emitProgram, "forbidden_hex_MaxParticles");

            uSimMaxParticles = GL20.glGetUniformLocation(simProgram, "forbidden_hex_MaxParticles");
            uSimForceCount = GL20.glGetUniformLocation(simProgram, "forbidden_hex_ForceFieldCount");
            uSimDt = GL20.glGetUniformLocation(simProgram, "forbidden_hex_DeltaTime");
            uSimTime = GL20.glGetUniformLocation(simProgram, "forbidden_hex_Time");
            uSimOriginDelta = GL20.glGetUniformLocation(simProgram, "forbidden_hex_OriginDelta");
            uSimAnchorWorld = GL20.glGetUniformLocation(simProgram, "forbidden_hex_AnchorWorld");

            uRenModelView = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_ModelViewMat");
            uRenProj = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_ProjMat");
            uRenCamRel = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_CameraRelAnchor");
            uRenCamRight = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_CamRight");
            uRenCamUp = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_CamUp");
            uRenGlowMult = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_GlowMult");
            uRenDepthTex = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_DepthTex");
            uRenInvProj = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_InvProjMat");
            uRenSoftFade = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_SoftFadeWidth");
            uRenFogStart = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_FogStart");
            uRenFogEnd = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_FogEnd");
            uRenAfterComposite = GL20.glGetUniformLocation(renderProgram, "forbidden_hex_AfterComposite");

            int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            int prevSsbo = GL11.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
            try {
                emptyVao = GL30.glGenVertexArrays();
                particleSsbo = allocateZeroSsbo((long) gpuCapacity * GpuParticleLayout.PARTICLE_STRIDE);
                emitSsbo = allocateZeroSsbo((long) GpuParticleLayout.MAX_EMIT_DESCS_PER_FRAME * GpuParticleLayout.EMIT_DESC_STRIDE);
                aliveSsbo = allocateZeroSsbo((long) gpuCapacity * 4L);
                indirectSsbo = allocateZeroSsbo(GpuParticleLayout.INDIRECT_COMMAND_BYTES);
                forceSsbo = allocateZeroSsbo((long) GpuParticleLayout.MAX_FORCE_FIELDS * GpuParticleLayout.FORCE_FIELD_STRIDE);
            } finally {
                GL30.glBindVertexArray(prevVao);
                GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, prevSsbo);
            }

            gpuInitialized = true;
            emitCursor = 0;
            LOGGER.info("[ForbiddenHex] OpenGL 4.3 GPU Particle Engine initialized (capacity={}, vram={} KiB)",
                    gpuCapacity, stats().vramBytes() / 1024L);
            return true;
        } catch (RuntimeException failure) {
            destroyGpu();
            tripFault("gpu_init_failed: " + failure.getMessage(), failure);
            return false;
        }
    }

    private static void runGpuPath(VisualPipelineFrame frame, float dt, boolean shouldStep) {
        Vec3 camPos = frame.camera().getPosition();
        float originDeltaX = 0f, originDeltaY = 0f, originDeltaZ = 0f;
        if (!anchorInitialized) {
            anchorX = camPos.x;
            anchorY = camPos.y;
            anchorZ = camPos.z;
            anchorInitialized = true;
        } else if (shouldStep) {
            double dx = camPos.x - anchorX;
            double dy = camPos.y - anchorY;
            double dz = camPos.z - anchorZ;
            if (Math.abs(dx) > ANCHOR_REBASE_DISTANCE || Math.abs(dy) > ANCHOR_REBASE_DISTANCE || Math.abs(dz) > ANCHOR_REBASE_DISTANCE) {
                originDeltaX = (float) -dx;
                originDeltaY = (float) -dy;
                originDeltaZ = (float) -dz;
                anchorX = camPos.x;
                anchorY = camPos.y;
                anchorZ = camPos.z;
            }
        }

        // Save all OpenGL state touched by compute + indirect draw
        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevSsbo = GL11.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
        int prevIndirect = GL11.glGetInteger(GL40.GL_DRAW_INDIRECT_BUFFER_BINDING);
        int prevActiveTex = GlStateManager._getActiveTexture();
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int prevSrcRgb = GL11.glGetInteger(GL14_BLEND_SRC_RGB);
        int prevDstRgb = GL11.glGetInteger(GL14_BLEND_DST_RGB);
        int prevSrcAlpha = GL11.glGetInteger(GL14_BLEND_SRC_ALPHA);
        int prevDstAlpha = GL11.glGetInteger(GL14_BLEND_DST_ALPHA);

        // Acquire optional shared depth snapshot BEFORE binding custom shaders
        int depthTexId = acquireSharedDepthSnapshot();
        int prevTex1 = 0;

        try {
            BufferUploader.invalidate();

            if (shouldStep) {
                // 1) Emit pass (if queued emits exist)
                if (!QUEUED_EMITS.isEmpty()) {
                    int descCount = Math.min(QUEUED_EMITS.size(), GpuParticleLayout.MAX_EMIT_DESCS_PER_FRAME);
                    int prefix = 0;
                    for (int i = 0; i < descCount; i++) {
                        GpuParticles.EmitRequest req = QUEUED_EMITS.get(i);
                        int nextPrefix = prefix + req.count();
                        long addr = EMIT_STAGING_ADDR + (long) i * GpuParticleLayout.EMIT_DESC_STRIDE;
                        GpuParticleLayout.packEmitDesc112B(addr, req, anchorX, anchorY, anchorZ,
                                prefix, nextPrefix, seedCounter++);
                        prefix = nextPrefix;
                    }
                    QUEUED_EMITS.clear();

                    if (prefix > 0) {
                        EMIT_STAGING.position(0).limit(descCount * GpuParticleLayout.EMIT_DESC_STRIDE);
                        GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, emitSsbo);
                        GL15.glBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, EMIT_STAGING);

                        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, particleSsbo);
                        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, emitSsbo);

                        GL20.glUseProgram(emitProgram);
                        GL30.glUniform1ui(uEmitDescCount, descCount);
                        GL30.glUniform1ui(uTotalEmitCount, prefix);
                        GL30.glUniform1ui(uBaseCursor, emitCursor);
                        GL30.glUniform1ui(uEmitMaxParticles, gpuCapacity);

                        int groups = (prefix + GpuParticleShaders.EMIT_LOCAL_SIZE - 1) / GpuParticleShaders.EMIT_LOCAL_SIZE;
                        GL43.glDispatchCompute(groups, 1, 1);
                        GL42.glMemoryBarrier(GL43.GL_SHADER_STORAGE_BARRIER_BIT);

                        emitCursor = (emitCursor + prefix) % gpuCapacity;
                        totalEmitted += prefix;
                    }
                }

                // 2) Upload active force fields & advance their lifetimes
                int fieldCount = 0;
                for (int i = FORCE_FIELDS.size() - 1; i >= 0; i--) {
                    ActiveForceField af = FORCE_FIELDS.get(i);
                    if (fieldCount < GpuParticleLayout.MAX_FORCE_FIELDS) {
                        long addr = FORCE_STAGING_ADDR + (long) fieldCount * GpuParticleLayout.FORCE_FIELD_STRIDE;
                        GpuParticleLayout.packForceField32B(addr,
                                af.field.x(), af.field.y(), af.field.z(),
                                anchorX, anchorY, anchorZ,
                                af.field.radius(), af.field.radialStrength(),
                                af.field.swirlStrength(), af.field.upwardStrength());
                        fieldCount++;
                    }
                    af.remainingSec -= dt;
                    if (af.remainingSec <= 0f) {
                        FORCE_FIELDS.remove(i);
                    }
                }
                if (fieldCount > 0) {
                    FORCE_STAGING.position(0).limit(fieldCount * GpuParticleLayout.FORCE_FIELD_STRIDE);
                    GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, forceSsbo);
                    GL15.glBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, FORCE_STAGING);
                }

                // 3) Reset DrawArraysIndirectCommand.instanceCount = 0 and run Sim + Compaction pass
                INDIRECT_RESET.position(0).limit(GpuParticleLayout.INDIRECT_COMMAND_BYTES);
                GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, indirectSsbo);
                GL15.glBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, INDIRECT_RESET);

                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, particleSsbo);
                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 2, aliveSsbo);
                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 3, indirectSsbo);
                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 4, forceSsbo);

                GL20.glUseProgram(simProgram);
                GL30.glUniform1ui(uSimMaxParticles, gpuCapacity);
                GL30.glUniform1ui(uSimForceCount, fieldCount);
                GL20.glUniform1f(uSimDt, dt);
                GL20.glUniform1f(uSimTime, simTimeSec);
                GL20.glUniform3f(uSimOriginDelta, originDeltaX, originDeltaY, originDeltaZ);
                GL20.glUniform3f(uSimAnchorWorld, (float) anchorX, (float) anchorY, (float) anchorZ);

                int simGroups = (gpuCapacity + GpuParticleShaders.SIM_LOCAL_SIZE - 1) / GpuParticleShaders.SIM_LOCAL_SIZE;
                GL43.glDispatchCompute(simGroups, 1, 1);
                GL42.glMemoryBarrier(GL43.GL_SHADER_STORAGE_BARRIER_BIT | GL42.GL_COMMAND_BARRIER_BIT);
                totalDispatches++;
            }

            // 4) Indirect instanced draw pass (additive soft HDR particles, depth test ON, depth write OFF)
            GL30.glBindVertexArray(emptyVao);
            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, particleSsbo);
            GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 2, aliveSsbo);
            GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, indirectSsbo);

            GL20.glUseProgram(renderProgram);
            Matrix4f mv = frame.poseStack().last().pose();
            Matrix4f proj = frame.projection();
            mv.get(MAT_BUF_1);
            proj.get(MAT_BUF_2);
            GL20.glUniformMatrix4fv(uRenModelView, false, MAT_BUF_1);
            GL20.glUniformMatrix4fv(uRenProj, false, MAT_BUF_2);
            GL20.glUniform3f(uRenCamRel,
                    (float) (camPos.x - anchorX), (float) (camPos.y - anchorY), (float) (camPos.z - anchorZ));

            Vector3f right = new Vector3f(), up = new Vector3f();
            InstancedQuadStream.extractCameraBasis(frame.camera().rotation(), right, up);
            GL20.glUniform3f(uRenCamRight, right.x, right.y, right.z);
            GL20.glUniform3f(uRenCamUp, up.x, up.y, up.z);
            GL20.glUniform1f(uRenGlowMult, (float) VisualLibrary.settings().glowStrength());
            GL20.glUniform1f(uRenFogStart, RenderSystem.getShaderFogStart());
            GL20.glUniform1f(uRenFogEnd, RenderSystem.getShaderFogEnd());
            GL20.glUniform1f(uRenAfterComposite, PostComposite.inScope() ? 1.0f : 0.0f);

            if (depthTexId > 0 && proj.isFinite() && Math.abs(proj.determinant()) >= 1e-7f) {
                new Matrix4f(proj).invert().get(MAT_BUF_3);
                GL20.glUniformMatrix4fv(uRenInvProj, false, MAT_BUF_3);
                GL20.glUniform1f(uRenSoftFade, 0.35f);
                GL20.glUniform1i(uRenDepthTex, 1);
                GlStateManager._activeTexture(GL13.GL_TEXTURE1);
                prevTex1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                GlStateManager._bindTexture(depthTexId);
            } else {
                GL20.glUniform1f(uRenSoftFade, 0.0f);
            }

            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);

            GL40.glDrawArraysIndirect(GL11.GL_TRIANGLE_STRIP, 0L);
        } finally {
            if (depthTexId > 0) {
                GlStateManager._activeTexture(GL13.GL_TEXTURE1);
                GlStateManager._bindTexture(prevTex1);
            }
            GlStateManager._activeTexture(prevActiveTex);
            for (int slot = 0; slot <= 4; slot++) {
                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, slot, 0);
            }
            GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, prevIndirect);
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, prevSsbo);
            GL30.glBindVertexArray(prevVao);
            GL20.glUseProgram(prevProgram);
            if (prevBlend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.blendFuncSeparate(prevSrcRgb, prevDstRgb, prevSrcAlpha, prevDstAlpha);
            if (prevDepthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.depthMask(prevDepthMask);
            if (prevCull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            BufferUploader.invalidate();
        }
    }

    private static void runCpuFallbackPath(VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
                                           VisualPipelineFrame frame, float dt, boolean shouldStep) {
        if (shouldStep) {
            for (GpuParticles.EmitRequest req : QUEUED_EMITS) {
                int capped = Math.min(req.count(), 48);
                CPU_FALLBACK.emit(req, capped);
                totalEmitted += capped;
            }
            QUEUED_EMITS.clear();

            GpuParticles.ForceField[] active = new GpuParticles.ForceField[Math.min(FORCE_FIELDS.size(), GpuParticleLayout.MAX_FORCE_FIELDS)];
            int fCount = 0;
            for (int i = FORCE_FIELDS.size() - 1; i >= 0; i--) {
                ActiveForceField af = FORCE_FIELDS.get(i);
                if (fCount < active.length) active[fCount++] = af.field;
                af.remainingSec -= dt;
                if (af.remainingSec <= 0f) FORCE_FIELDS.remove(i);
            }
            CPU_FALLBACK.step(dt, simTimeSec, active, fCount);
        }

        if (CPU_FALLBACK.liveCount() <= 0) return;
        Vec3 camPos = frame.camera().getPosition();
        Vector3f right = new Vector3f(), up = new Vector3f();
        InstancedQuadStream.extractCameraBasis(frame.camera().rotation(), right, up);
        float[] corners = new float[12];
        Matrix4f pose = frame.poseStack().last().pose();

        GeometryPass.tryEffect(pass, VisualMaterials.GLOW, EnergyGeometry.WHITE, java.util.Map.of(), false, out -> {
            for (int i = 0; i < CPU_FALLBACK.capacity; i++) {
                float life = CPU_FALLBACK.maxLife[i];
                if (life <= 0f) continue;
                float t = Math.max(0f, Math.min(1f, CPU_FALLBACK.age[i] / life));
                float fadeIn = smoothstep(0f, 0.09f, t);
                float fadeOut = 1f - smoothstep(0.62f, 1f, t);
                float size = lerp(CPU_FALLBACK.startSize[i], CPU_FALLBACK.endSize[i], t);
                int c0 = CPU_FALLBACK.colorStart[i], c1 = CPU_FALLBACK.colorEnd[i];
                float r = lerp(((c0 >>> 16) & 255) / 255f, ((c1 >>> 16) & 255) / 255f, t);
                float g = lerp(((c0 >>> 8) & 255) / 255f, ((c1 >>> 8) & 255) / 255f, t);
                float b = lerp((c0 & 255) / 255f, (c1 & 255) / 255f, t);
                float a = lerp(((c0 >>> 24) & 255) / 255f, ((c1 >>> 24) & 255) / 255f, t) * fadeIn * fadeOut;
                if (a <= 0.004f || size <= 0.001f) continue;

                float rx = (float) (CPU_FALLBACK.px[i] - camPos.x);
                float ry = (float) (CPU_FALLBACK.py[i] - camPos.y);
                float rz = (float) (CPU_FALLBACK.pz[i] - camPos.z);
                InstancedQuadStream.expandBillboardCorners(right, up, rx, ry, rz, size, size, CPU_FALLBACK.roll[i], corners);
                out.vertex(pose, corners[0], corners[1], corners[2], 0f, 1f, r, g, b, a);
                out.vertex(pose, corners[3], corners[4], corners[5], 0f, 0f, r, g, b, a);
                out.vertex(pose, corners[6], corners[7], corners[8], 1f, 0f, r, g, b, a);
                out.vertex(pose, corners[9], corners[10], corners[11], 1f, 1f, r, g, b, a);
            }
        });
    }

    private static int acquireSharedDepthSnapshot() {
        return SoftIntersection.acquireSharedDepthTexture();
    }

    private static void zeroParticlePool() {
        if (particleSsbo == 0) return;
        int prevSsbo = GL11.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
        try {
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, particleSsbo);
            GL43.glClearBufferData(GL43.GL_SHADER_STORAGE_BUFFER, GL30.GL_R32UI, GL30.GL_RED_INTEGER, GL11.GL_UNSIGNED_INT, (ByteBuffer) null);
        } finally {
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, prevSsbo);
        }
    }

    private static int allocateZeroSsbo(long bytes) {
        int id = GL15.glGenBuffers();
        if (id == 0) throw new IllegalStateException("glGenBuffers failed for GPU particle SSBO");
        GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, id);
        GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, bytes, GL15.GL_DYNAMIC_DRAW);
        GL43.glClearBufferData(GL43.GL_SHADER_STORAGE_BUFFER, GL30.GL_R32UI, GL30.GL_RED_INTEGER, GL11.GL_UNSIGNED_INT, (ByteBuffer) null);
        return id;
    }

    private static int compileComputeProgram(String label, String src) {
        int shader = GL20.glCreateShader(GL43.GL_COMPUTE_SHADER);
        int program = 0;
        try {
            GL20.glShaderSource(shader, src);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException(label + " compile failed: " + GL20.glGetShaderInfoLog(shader));
            }
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, shader);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                throw new IllegalStateException(label + " link failed: " + GL20.glGetProgramInfoLog(program));
            }
            return program;
        } catch (RuntimeException failure) {
            deleteProgram(program);
            throw failure;
        } finally {
            GL20.glDeleteShader(shader);
        }
    }

    private static int compileRenderProgram(String label, String vertSrc, String fragSrc) {
        int vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        int fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        int program = 0;
        try {
            GL20.glShaderSource(vs, vertSrc);
            GL20.glCompileShader(vs);
            if (GL20.glGetShaderi(vs, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException(label + " vertex compile failed: " + GL20.glGetShaderInfoLog(vs));
            }
            GL20.glShaderSource(fs, fragSrc);
            GL20.glCompileShader(fs);
            if (GL20.glGetShaderi(fs, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException(label + " fragment compile failed: " + GL20.glGetShaderInfoLog(fs));
            }
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vs);
            GL20.glAttachShader(program, fs);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                throw new IllegalStateException(label + " link failed: " + GL20.glGetProgramInfoLog(program));
            }
            return program;
        } catch (RuntimeException failure) {
            deleteProgram(program);
            throw failure;
        } finally {
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
        }
    }

    private static void deleteProgram(int program) {
        if (program != 0) GL20.glDeleteProgram(program);
    }

    private static void deleteBuffer(int buffer) {
        if (buffer != 0) GL15.glDeleteBuffers(buffer);
    }

    private static void tripFault(String reason, RuntimeException failure) {
        if (!faulted) {
            faulted = true;
            faultReason = reason == null ? "unknown" : reason;
            LOGGER.warn("[ForbiddenHex] GPU particle backend faulted ({}); falling back to CPU particle pool", faultReason, failure);
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - e0) / Math.max(1e-5f, e1 - e0)));
        return t * t * (3f - 2f * t);
    }

    // GL 1.4 blend func state query constants
    private static final int GL14_BLEND_SRC_RGB = 0x80C9;
    private static final int GL14_BLEND_DST_RGB = 0x80C8;
    private static final int GL14_BLEND_SRC_ALPHA = 0x80CB;
    private static final int GL14_BLEND_DST_ALPHA = 0x80CA;
}
